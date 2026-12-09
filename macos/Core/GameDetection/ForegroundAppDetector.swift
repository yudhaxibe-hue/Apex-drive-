import Foundation
#if canImport(AppKit)
import AppKit
#endif
#if canImport(CoreGraphics)
import CoreGraphics
#endif

public struct ForegroundAppInfo: Equatable, Sendable {
    public let displayName: String
    public let bundleIdentifier: String?
    public let processIdentifier: Int32

    public init(displayName: String, bundleIdentifier: String?, processIdentifier: Int32) {
        self.displayName = displayName
        self.bundleIdentifier = bundleIdentifier
        self.processIdentifier = processIdentifier
    }

    public static let none = ForegroundAppInfo(
        displayName: "No active application",
        bundleIdentifier: nil,
        processIdentifier: -1
    )
}

public protocol ForegroundAppProviding: AnyObject {
    var currentApp: ForegroundAppInfo { get }
    var onForegroundAppChanged: ((ForegroundAppInfo) -> Void)? { get set }
    func startObserving()
    func stopObserving()
}

public final class WorkspaceForegroundAppDetector: ForegroundAppProviding {
    public private(set) var currentApp: ForegroundAppInfo = .none
    public var onForegroundAppChanged: ((ForegroundAppInfo) -> Void)?

    #if canImport(AppKit)
    private var observerToken: NSObjectProtocol?
    private var pollTimer: Timer?
    #endif

    public init() {
        refreshNow()
    }

    public func startObserving() {
        refreshNow()
        #if canImport(AppKit)
        stopObserving()
        observerToken = NSWorkspace.shared.notificationCenter.addObserver(
            forName: NSWorkspace.didActivateApplicationNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.refreshNow()
        }
        pollTimer = Timer.scheduledTimer(withTimeInterval: 1.5, repeats: true) { [weak self] _ in
            self?.refreshNow()
        }
        #endif
    }

    public func stopObserving() {
        #if canImport(AppKit)
        if let token = observerToken {
            NSWorkspace.shared.notificationCenter.removeObserver(token)
            observerToken = nil
        }
        pollTimer?.invalidate()
        pollTimer = nil
        #endif
    }

    public func refreshNow() {
        #if canImport(AppKit)
        guard let app = NSWorkspace.shared.frontmostApplication else {
            updateIfChanged(.none)
            return
        }
        let rawName = app.localizedName ?? "Unknown App"
        let rawBundleId = app.bundleIdentifier
        let pid = app.processIdentifier
        let execName = app.executableURL?.deletingPathExtension().lastPathComponent
        let windowTitles = Self.frontmostWindowTitles(forPID: pid)
        let info = Self.resolveDetectedApp(
            displayName: rawName,
            bundleIdentifier: rawBundleId,
            processIdentifier: pid,
            windowTitles: windowTitles,
            executableName: execName
        )
        updateIfChanged(info)
        #endif
    }

    public static func resolveDetectedApp(
        displayName: String,
        bundleIdentifier: String?,
        processIdentifier: Int32,
        windowTitles: [String] = [],
        executableName: String? = nil
    ) -> ForegroundAppInfo {
        // Spec §7.4: Browsers stay unconfigured unless the user selects a manual override
        if let bid = bundleIdentifier, ProfileStore.knownBrowserBundleIdentifiers[bid] != nil {
            return ForegroundAppInfo(
                displayName: displayName,
                bundleIdentifier: bundleIdentifier,
                processIdentifier: processIdentifier
            )
        }

        let candidates = [displayName, bundleIdentifier ?? "", executableName ?? ""] + windowTitles
        if candidates.contains(where: { matchesGTAV($0) }) {
            let resolvedName = matchesGTAV(displayName) ? displayName : "Grand Theft Auto V (\(displayName))"
            return ForegroundAppInfo(
                displayName: resolvedName,
                bundleIdentifier: "com.rockstargames.gtav",
                processIdentifier: processIdentifier
            )
        }
        if candidates.contains(where: { matchesETS2($0) }) {
            let resolvedName = matchesETS2(displayName) ? displayName : "Euro Truck Simulator 2 (\(displayName))"
            return ForegroundAppInfo(
                displayName: resolvedName,
                bundleIdentifier: "com.scssoft.ets2",
                processIdentifier: processIdentifier
            )
        }

        return ForegroundAppInfo(
            displayName: displayName,
            bundleIdentifier: bundleIdentifier,
            processIdentifier: processIdentifier
        )
    }

    public static func matchesGTAV(_ text: String) -> Bool {
        let lower = text.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !lower.isEmpty else { return false }
        if lower.contains("vice city") || containsToken("gtavc", in: lower) {
            return false
        }
        let exactPhrases = [
            "grand theft auto v",
            "grand theft auto 5",
            "grandtheftautov",
            "gta v",
            "gta 5",
            "gta5",
            "playgtav",
            "com.rockstargames.gtav",
            "steam.app.271590"
        ]
        if exactPhrases.contains(where: { lower.contains($0) }) {
            return true
        }
        return containsToken("gtav", in: lower)
    }

    public static func matchesETS2(_ text: String) -> Bool {
        let lower = text.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !lower.isEmpty else { return false }
        let phrases = [
            "euro truck simulator 2",
            "eurotrucksimulator2",
            "com.scssoft.ets2",
            "steam.app.227300"
        ]
        if phrases.contains(where: { lower.contains($0) }) {
            return true
        }
        return containsToken("ets2", in: lower)
    }

    private static func containsToken(_ token: String, in lowercasedText: String) -> Bool {
        let separators = CharacterSet.alphanumerics.inverted
        let parts = lowercasedText.components(separatedBy: separators)
        return parts.contains(token)
    }

    #if canImport(AppKit) && canImport(CoreGraphics)
    private static func frontmostWindowTitles(forPID pid: Int32) -> [String] {
        guard let list = CGWindowListCopyWindowInfo([.optionOnScreenOnly, .excludeDesktopElements], kCGNullWindowID) as? [[String: Any]] else {
            return []
        }
        var titles: [String] = []
        for entry in list {
            let ownerPID = (entry[kCGWindowOwnerPID as String] as? NSNumber)?.int32Value ?? -1
            let layer = (entry[kCGWindowLayer as String] as? NSNumber)?.intValue ?? 0
            guard ownerPID == pid || layer == 0 else { continue }
            if let name = entry[kCGWindowName as String] as? String, !name.isEmpty {
                titles.append(name)
            }
            if ownerPID == pid, let owner = entry[kCGWindowOwnerName as String] as? String, !owner.isEmpty {
                titles.append(owner)
            }
            // Only inspect the frontmost layer-0 window if it isn't our own PID
            if ownerPID != pid && layer == 0 {
                break
            }
        }
        return titles
    }
    #else
    private static func frontmostWindowTitles(forPID pid: Int32) -> [String] { [] }
    #endif

    private func updateIfChanged(_ info: ForegroundAppInfo) {
        if info != currentApp {
            currentApp = info
            onForegroundAppChanged?(info)
        }
    }

    deinit {
        stopObserving()
    }
}

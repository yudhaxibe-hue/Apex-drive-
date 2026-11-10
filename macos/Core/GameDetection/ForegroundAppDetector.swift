import Foundation
#if canImport(AppKit)
import AppKit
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
        #endif
    }

    public func stopObserving() {
        #if canImport(AppKit)
        if let token = observerToken {
            NSWorkspace.shared.notificationCenter.removeObserver(token)
            observerToken = nil
        }
        #endif
    }

    public func refreshNow() {
        #if canImport(AppKit)
        guard let app = NSWorkspace.shared.frontmostApplication else {
            updateIfChanged(.none)
            return
        }
        let info = ForegroundAppInfo(
            displayName: app.localizedName ?? "Unknown App",
            bundleIdentifier: app.bundleIdentifier,
            processIdentifier: app.processIdentifier
        )
        updateIfChanged(info)
        #endif
    }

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

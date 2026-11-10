import Foundation

public enum RoutingStatus: Equatable, Sendable {
    case idle
    case unconfiguredApp(bundleId: String?)
    case pausedSelfFocused
    case emergencyDisabled
    case profileCorruptOrIncompatible(reason: String)
    case adapterUnavailable(String)
    case active(profileName: String, adapterName: String)

    public var label: String {
        switch self {
        case .idle:
            return "Idle (Waiting for Packets)"
        case .unconfiguredApp(let bundleId):
            return "Safe Unconfigured App (\(bundleId ?? "none")) — No Keys Sent"
        case .pausedSelfFocused:
            return "Paused (ApexDrive Focused) — Switch to Target App/Game"
        case .emergencyDisabled:
            return "EMERGENCY DISABLED — Output Blocked"
        case .profileCorruptOrIncompatible(let reason):
            return "FAIL-CLOSED Profile Error: \(reason)"
        case .adapterUnavailable(let reason):
            return "Adapter Unavailable: \(reason)"
        case .active(let profileName, let adapterName):
            return "Active: \(profileName) [\(adapterName)]"
        }
    }
}

public final class InputRouter: @unchecked Sendable {
    public let keyboardAdapter: KeyboardMouseAdapter
    public let virtualGamepadAdapter: VirtualGamepadAdapter
    public let profileStore: ProfileStore
    public let diagnostics: DiagnosticsRecorder
    public let selfBundleIdentifier: String?

    public var isEmergencyDisabled: Bool = false {
        didSet {
            if isEmergencyDisabled {
                releaseAll(reason: "Emergency Disable triggered")
            }
        }
    }

    /// Explicit user override when testing or using a manual profile on an unmatched browser/game
    public var manualProfileOverrideId: String?

    public private(set) var lastRoutingStatus: RoutingStatus = .idle

    public init(
        keyboardAdapter: KeyboardMouseAdapter = KeyboardMouseAdapter(),
        virtualGamepadAdapter: VirtualGamepadAdapter = VirtualGamepadAdapter(),
        profileStore: ProfileStore = ProfileStore(),
        diagnostics: DiagnosticsRecorder = DiagnosticsRecorder(),
        selfBundleIdentifier: String? = Bundle.main.bundleIdentifier
    ) {
        self.keyboardAdapter = keyboardAdapter
        self.virtualGamepadAdapter = virtualGamepadAdapter
        self.profileStore = profileStore
        self.diagnostics = diagnostics
        self.selfBundleIdentifier = selfBundleIdentifier
    }

    public func resolvedProfile(for app: ForegroundAppInfo) -> GameProfile? {
        if let overrideId = manualProfileOverrideId,
           let overrideProfile = profileStore.profile(withId: overrideId) {
            return overrideProfile
        }
        return profileStore.matchProfile(forBundleIdentifier: app.bundleIdentifier)
    }

    @discardableResult
    public func routePacket(_ packet: ControllerPacket, foregroundApp: ForegroundAppInfo) -> RoutingStatus {
        guard !isEmergencyDisabled else {
            keyboardAdapter.releaseAllInputs(reason: "Emergency Disable")
            virtualGamepadAdapter.releaseAllInputs(reason: "Emergency Disable")
            lastRoutingStatus = .emergencyDisabled
            return lastRoutingStatus
        }

        if let storeErr = profileStore.storeFailureReason {
            keyboardAdapter.releaseAllInputs(reason: "Profile store corrupt/incompatible")
            virtualGamepadAdapter.releaseAllInputs(reason: "Profile store corrupt/incompatible")
            lastRoutingStatus = .profileCorruptOrIncompatible(reason: storeErr)
            return lastRoutingStatus
        }

        // Prevent keystrokes from firing into ApexDrive's own settings/UI text boxes
        if let selfId = selfBundleIdentifier, foregroundApp.bundleIdentifier == selfId {
            keyboardAdapter.releaseAllInputs(reason: "ApexDrive window focused")
            lastRoutingStatus = .pausedSelfFocused
            return lastRoutingStatus
        }

        guard packet.isAppActive else {
            keyboardAdapter.releaseAllInputs(reason: "Mobile app inactive/paused")
            lastRoutingStatus = .idle
            return lastRoutingStatus
        }

        guard let profile = resolvedProfile(for: foregroundApp) else {
            keyboardAdapter.releaseAllInputs(reason: "Foreground app unconfigured")
            lastRoutingStatus = .unconfiguredApp(bundleId: foregroundApp.bundleIdentifier)
            return lastRoutingStatus
        }

        if let validationErr = ProfileStore.validate(profile) {
            keyboardAdapter.releaseAllInputs(reason: "Incompatible profile")
            let msg = validationErr.localizedDescription
            lastRoutingStatus = .profileCorruptOrIncompatible(reason: msg)
            return lastRoutingStatus
        }

        let selectedAdapter: InputAdapter
        switch profile.inputMode {
        case .keyboardMouse:
            selectedAdapter = keyboardAdapter
        case .virtualGamepad:
            if virtualGamepadAdapter.availability.isUsable {
                selectedAdapter = virtualGamepadAdapter
            } else {
                // Respect profile boundary: do not secretly claim virtualGamepad worked
                keyboardAdapter.releaseAllInputs(reason: "VirtualGamepad unavailable")
                let statusMsg = virtualGamepadAdapter.availability.statusDescription
                lastRoutingStatus = .adapterUnavailable(statusMsg)
                return lastRoutingStatus
            }
        }

        guard selectedAdapter.availability.isUsable else {
            keyboardAdapter.releaseAllInputs(reason: selectedAdapter.availability.statusDescription)
            lastRoutingStatus = .adapterUnavailable(selectedAdapter.availability.statusDescription)
            return lastRoutingStatus
        }

        selectedAdapter.apply(packet: packet, profile: profile)
        lastRoutingStatus = .active(profileName: profile.displayName, adapterName: selectedAdapter.displayName)
        return lastRoutingStatus
    }

    public func releaseAll(reason: String) {
        keyboardAdapter.releaseAllInputs(reason: reason)
        virtualGamepadAdapter.releaseAllInputs(reason: reason)
        diagnostics.record(category: "Safety", message: "All inputs neutralized: \(reason)")
    }
}

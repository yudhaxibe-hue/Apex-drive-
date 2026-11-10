import Foundation

/// Milestone 5 Adapter Boundary & Feasibility Gate.
/// Strictly enforces Project Spec Sections 5.5 & 9 (M5):
/// NEVER simulate a fake gamepad device prior to verified CoreHID/DriverKit
/// entitlements, provisioning, and real macOS game-controller recognition.
public final class VirtualGamepadAdapter: InputAdapter, @unchecked Sendable {
    public let displayName = "Virtual Gamepad (M5 Blocked)"
    public let kind: ProfileInputMode = .virtualGamepad
    public let supportsTrueAnalogSteering = true
    public let supportsTrueAnalogPedals = true
    public let limitationDisclosure = "BLOCKED (Milestone 5 Gate): macOS requires Apple's restricted entitlement 'com.apple.developer.hid.virtual.device' (paid Apple Developer Program + Apple approval + provisioning profile) or a signed DriverKit HID extension. Keyboard & Mouse remains the active fallback."

    private let probe: VirtualGamepadEnvironmentChecking
    private let queue = DispatchQueue(label: "com.apexdrive.virtualgamepad.adapter")
    private var cachedReport: VirtualGamepadFeasibilityReport

    public var latestReport: VirtualGamepadFeasibilityReport {
        queue.sync { cachedReport }
    }

    public var availability: AdapterAvailability {
        let report = latestReport
        // Per Spec 9 M5 Gate: Integrate only after a real virtual device is verified visible to
        // macOS test utilities AND a real game; otherwise remain BLOCKED and retain boundary.
        return .blocked(reason: report.blockerSummary)
    }

    public init(probe: VirtualGamepadEnvironmentChecking = SystemVirtualGamepadProbe()) {
        self.probe = probe
        self.cachedReport = probe.runProbe()
    }

    @discardableResult
    public func refreshFeasibilityProbe() -> VirtualGamepadFeasibilityReport {
        let updated = probe.runProbe()
        queue.sync {
            cachedReport = updated
        }
        return updated
    }

    public func apply(packet: ControllerPacket, profile: GameProfile) {
        // Intentional fail-closed no-op while M5 Gate is BLOCKED.
        // Never emit fake gamepad states.
    }

    public func releaseAllInputs(reason: String) {
        // Intentional no-op while M5 Gate is BLOCKED.
    }
}

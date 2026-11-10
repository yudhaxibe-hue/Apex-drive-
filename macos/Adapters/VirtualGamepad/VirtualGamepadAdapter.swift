import Foundation

/// Milestone 5 Adapter Boundary.
/// Strictly enforces Project Spec 5.5: NEVER simulate a fake gamepad device prior to
/// verified DriverKit / legitimate user-space HID feasibility and installation.
public final class VirtualGamepadAdapter: InputAdapter, @unchecked Sendable {
    public let displayName = "Virtual Gamepad (M5 Gate)"
    public let kind: ProfileInputMode = .virtualGamepad
    public let supportsTrueAnalogSteering = true
    public let supportsTrueAnalogPedals = true
    public let limitationDisclosure = "Pending Milestone 5 feasibility spike & signed system HID evaluation. Keyboard & Mouse remains the active fallback."

    public var availability: AdapterAvailability {
        .blocked(reason: "Not yet implemented (scheduled for Milestone 5 feasibility spike). Use Keyboard & Mouse adapter.")
    }

    public init() {}

    public func apply(packet: ControllerPacket, profile: GameProfile) {
        // Intentional no-op until M5 verifies real OS virtual controller creation.
    }

    public func releaseAllInputs(reason: String) {
        // Intentional no-op
    }
}

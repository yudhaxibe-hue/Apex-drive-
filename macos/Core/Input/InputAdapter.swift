import Foundation

public enum AdapterAvailability: Equatable, Sendable {
    case ready
    case permissionRequired(reason: String)
    case blocked(reason: String)

    public var isUsable: Bool {
        if case .ready = self { return true }
        return false
    }

    public var statusDescription: String {
        switch self {
        case .ready:
            return "Ready"
        case .permissionRequired(let reason):
            return "Permission Required: \(reason)"
        case .blocked(let reason):
            return "Unavailable: \(reason)"
        }
    }
}

public protocol InputAdapter: AnyObject {
    var displayName: String { get }
    var kind: ProfileInputMode { get }
    var supportsTrueAnalogSteering: Bool { get }
    var supportsTrueAnalogPedals: Bool { get }
    var limitationDisclosure: String { get }
    var availability: AdapterAvailability { get }

    func apply(packet: ControllerPacket, profile: GameProfile)
    func releaseAllInputs(reason: String)
}

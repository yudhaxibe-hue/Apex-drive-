import Foundation

public enum ProfileInputMode: String, Codable, Sendable, CaseIterable {
    case keyboardMouse
    case virtualGamepad
}

public enum CompatibilityStatus: String, Codable, Sendable, CaseIterable {
    case untested
    case inputVerified
    case gameVerified
    case limited
    case unsupported

    public var badgeTitle: String {
        switch self {
        case .untested: return "Untested"
        case .inputVerified: return "Input Verified"
        case .gameVerified: return "Game Verified"
        case .limited: return "Limited (Digital Keys)"
        case .unsupported: return "Unsupported"
        }
    }
}

public struct ProfileMatchCriteria: Codable, Sendable, Equatable {
    public var bundleIdentifier: String?
    public var browser: String?

    public init(bundleIdentifier: String? = nil, browser: String? = nil) {
        self.bundleIdentifier = bundleIdentifier
        self.browser = browser
    }
}

public struct KeyboardMappingConfig: Codable, Sendable, Equatable {
    public var steerLeftKey: String
    public var steerRightKey: String
    public var acceleratorKey: String
    public var brakeKey: String
    public var handbrakeKey: String
    public var turnLeftKey: String
    public var turnRightKey: String
    public var headlightsKey: String
    public var cameraKey: String
    public var hornKey: String
    public var gearUpKey: String
    public var gearDownKey: String
    public var steerThreshold: Double
    public var pedalThreshold: Double

    public init(
        steerLeftKey: String = "A",
        steerRightKey: String = "D",
        acceleratorKey: String = "W",
        brakeKey: String = "S",
        handbrakeKey: String = "Space",
        turnLeftKey: String = "[",
        turnRightKey: String = "]",
        headlightsKey: String = "L",
        cameraKey: String = "C",
        hornKey: String = "H",
        gearUpKey: String = "E",
        gearDownKey: String = "Q",
        steerThreshold: Double = 0.16,
        pedalThreshold: Double = 0.12
    ) {
        self.steerLeftKey = steerLeftKey
        self.steerRightKey = steerRightKey
        self.acceleratorKey = acceleratorKey
        self.brakeKey = brakeKey
        self.handbrakeKey = handbrakeKey
        self.turnLeftKey = turnLeftKey
        self.turnRightKey = turnRightKey
        self.headlightsKey = headlightsKey
        self.cameraKey = cameraKey
        self.hornKey = hornKey
        self.gearUpKey = gearUpKey
        self.gearDownKey = gearDownKey
        self.steerThreshold = steerThreshold
        self.pedalThreshold = pedalThreshold
    }
}

public struct ProfileSteeringConfig: Codable, Sendable, Equatable {
    public var deadZone: Double
    public var responseCurve: String
    public var maxAngleDegrees: Double
    public var invertSteering: Bool

    public init(
        deadZone: Double = 0.03,
        responseCurve: String = "linear",
        maxAngleDegrees: Double = 45.0,
        invertSteering: Bool = false
    ) {
        self.deadZone = deadZone
        self.responseCurve = responseCurve
        self.maxAngleDegrees = maxAngleDegrees
        self.invertSteering = invertSteering
    }
}

public struct ProfileEvidence: Codable, Sendable, Equatable {
    public var status: CompatibilityStatus
    public var notes: String

    public init(status: CompatibilityStatus, notes: String) {
        self.status = status
        self.notes = notes
    }
}

public struct GameProfile: Codable, Identifiable, Sendable, Equatable {
    public var schemaVersion: Int
    public var profileId: String
    public var displayName: String
    public var match: ProfileMatchCriteria
    public var inputMode: ProfileInputMode
    public var keyboardMapping: KeyboardMappingConfig
    public var steering: ProfileSteeringConfig
    public var evidence: ProfileEvidence
    public var showsSecondaryControlsOnPhone: Bool

    public var id: String { profileId }

    public init(
        schemaVersion: Int = 1,
        profileId: String = UUID().uuidString,
        displayName: String,
        match: ProfileMatchCriteria,
        inputMode: ProfileInputMode = .keyboardMouse,
        keyboardMapping: KeyboardMappingConfig = KeyboardMappingConfig(),
        steering: ProfileSteeringConfig = ProfileSteeringConfig(),
        evidence: ProfileEvidence,
        showsSecondaryControlsOnPhone: Bool = true
    ) {
        self.schemaVersion = schemaVersion
        self.profileId = profileId
        self.displayName = displayName
        self.match = match
        self.inputMode = inputMode
        self.keyboardMapping = keyboardMapping
        self.steering = steering
        self.evidence = evidence
        self.showsSecondaryControlsOnPhone = showsSecondaryControlsOnPhone
    }
}

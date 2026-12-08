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
    public var browserUrlHint: String?

    public init(bundleIdentifier: String? = nil, browser: String? = nil, browserUrlHint: String? = nil) {
        self.bundleIdentifier = bundleIdentifier
        self.browser = browser
        self.browserUrlHint = browserUrlHint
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
    public var dPadUpKey: String
    public var dPadDownKey: String
    public var dPadLeftKey: String
    public var dPadRightKey: String
    public var paddleMinusKey: String
    public var paddlePlusKey: String
    public var steerThreshold: Double
    public var pedalThreshold: Double
    public var enablePWM: Bool
    public var pwmCyclePeriodMs: Double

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
        dPadUpKey: String = "Up",
        dPadDownKey: String = "Down",
        dPadLeftKey: String = "Left",
        dPadRightKey: String = "Right",
        paddleMinusKey: String = "Q",
        paddlePlusKey: String = "E",
        steerThreshold: Double = 0.16,
        pedalThreshold: Double = 0.12,
        enablePWM: Bool = true,
        pwmCyclePeriodMs: Double = 40.0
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
        self.dPadUpKey = dPadUpKey
        self.dPadDownKey = dPadDownKey
        self.dPadLeftKey = dPadLeftKey
        self.dPadRightKey = dPadRightKey
        self.paddleMinusKey = paddleMinusKey
        self.paddlePlusKey = paddlePlusKey
        self.steerThreshold = steerThreshold
        self.pedalThreshold = pedalThreshold
        self.enablePWM = enablePWM
        self.pwmCyclePeriodMs = pwmCyclePeriodMs
    }

    // Backwards-compatible decoding for older M4 v1 profiles that omit D-Pad / paddle fields
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        steerLeftKey = try c.decodeIfPresent(String.self, forKey: .steerLeftKey) ?? "A"
        steerRightKey = try c.decodeIfPresent(String.self, forKey: .steerRightKey) ?? "D"
        acceleratorKey = try c.decodeIfPresent(String.self, forKey: .acceleratorKey) ?? "W"
        brakeKey = try c.decodeIfPresent(String.self, forKey: .brakeKey) ?? "S"
        handbrakeKey = try c.decodeIfPresent(String.self, forKey: .handbrakeKey) ?? "Space"
        turnLeftKey = try c.decodeIfPresent(String.self, forKey: .turnLeftKey) ?? "["
        turnRightKey = try c.decodeIfPresent(String.self, forKey: .turnRightKey) ?? "]"
        headlightsKey = try c.decodeIfPresent(String.self, forKey: .headlightsKey) ?? "L"
        cameraKey = try c.decodeIfPresent(String.self, forKey: .cameraKey) ?? "C"
        hornKey = try c.decodeIfPresent(String.self, forKey: .hornKey) ?? "H"
        gearUpKey = try c.decodeIfPresent(String.self, forKey: .gearUpKey) ?? "E"
        gearDownKey = try c.decodeIfPresent(String.self, forKey: .gearDownKey) ?? "Q"
        dPadUpKey = try c.decodeIfPresent(String.self, forKey: .dPadUpKey) ?? "Up"
        dPadDownKey = try c.decodeIfPresent(String.self, forKey: .dPadDownKey) ?? "Down"
        dPadLeftKey = try c.decodeIfPresent(String.self, forKey: .dPadLeftKey) ?? "Left"
        dPadRightKey = try c.decodeIfPresent(String.self, forKey: .dPadRightKey) ?? "Right"
        paddleMinusKey = try c.decodeIfPresent(String.self, forKey: .paddleMinusKey) ?? "Q"
        paddlePlusKey = try c.decodeIfPresent(String.self, forKey: .paddlePlusKey) ?? "E"
        steerThreshold = try c.decodeIfPresent(Double.self, forKey: .steerThreshold) ?? 0.16
        pedalThreshold = try c.decodeIfPresent(Double.self, forKey: .pedalThreshold) ?? 0.12
        enablePWM = try c.decodeIfPresent(Bool.self, forKey: .enablePWM) ?? true
        pwmCyclePeriodMs = try c.decodeIfPresent(Double.self, forKey: .pwmCyclePeriodMs) ?? 40.0
    }

    public var allConfiguredKeyNames: [String] {
        [
            steerLeftKey, steerRightKey, acceleratorKey, brakeKey, handbrakeKey,
            turnLeftKey, turnRightKey, headlightsKey, cameraKey, hornKey,
            gearUpKey, gearDownKey, dPadUpKey, dPadDownKey, dPadLeftKey, dPadRightKey,
            paddleMinusKey, paddlePlusKey
        ]
    }
}

public struct ProfileSteeringConfig: Codable, Sendable, Equatable {
    public var deadZone: Double
    public var responseCurve: String
    public var maxAngleDegrees: Double
    public var invertSteering: Bool

    public init(
        deadZone: Double = 0.044,
        responseCurve: String = "progressive",
        maxAngleDegrees: Double = 45.0,
        invertSteering: Bool = false
    ) {
        self.deadZone = deadZone
        self.responseCurve = responseCurve
        self.maxAngleDegrees = maxAngleDegrees
        self.invertSteering = invertSteering
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        deadZone = try c.decodeIfPresent(Double.self, forKey: .deadZone) ?? 0.044
        responseCurve = try c.decodeIfPresent(String.self, forKey: .responseCurve) ?? "progressive"
        maxAngleDegrees = try c.decodeIfPresent(Double.self, forKey: .maxAngleDegrees) ?? 45.0
        invertSteering = try c.decodeIfPresent(Bool.self, forKey: .invertSteering) ?? false
    }
}

public struct ProfileEvidence: Codable, Sendable, Equatable {
    public var status: CompatibilityStatus
    public var notes: String
    public var gameVersion: String?
    public var source: String?
    public var testedOnMacOS: String?
    public var lastTestedDate: String?
    public var steeringBehaviorNote: String?
    public var pedalBehaviorNote: String?
    public var knownLimitations: String?

    public init(
        status: CompatibilityStatus,
        notes: String,
        gameVersion: String? = nil,
        source: String? = nil,
        testedOnMacOS: String? = nil,
        lastTestedDate: String? = nil,
        steeringBehaviorNote: String? = nil,
        pedalBehaviorNote: String? = nil,
        knownLimitations: String? = nil
    ) {
        self.status = status
        self.notes = notes
        self.gameVersion = gameVersion
        self.source = source
        self.testedOnMacOS = testedOnMacOS
        self.lastTestedDate = lastTestedDate
        self.steeringBehaviorNote = steeringBehaviorNote
        self.pedalBehaviorNote = pedalBehaviorNote
        self.knownLimitations = knownLimitations
    }
}

public struct GameProfile: Codable, Identifiable, Sendable, Equatable {
    public static let currentSchemaVersion: Int = 1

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
        schemaVersion: Int = GameProfile.currentSchemaVersion,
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

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        schemaVersion = try c.decode(Int.self, forKey: .schemaVersion)
        profileId = try c.decode(String.self, forKey: .profileId)
        displayName = try c.decode(String.self, forKey: .displayName)
        match = try c.decode(ProfileMatchCriteria.self, forKey: .match)
        inputMode = try c.decode(ProfileInputMode.self, forKey: .inputMode)
        keyboardMapping = try c.decode(KeyboardMappingConfig.self, forKey: .keyboardMapping)
        steering = try c.decode(ProfileSteeringConfig.self, forKey: .steering)
        evidence = try c.decode(ProfileEvidence.self, forKey: .evidence)
        showsSecondaryControlsOnPhone = try c.decodeIfPresent(Bool.self, forKey: .showsSecondaryControlsOnPhone) ?? true
    }
}

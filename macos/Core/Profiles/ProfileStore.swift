import Foundation

public enum ProfileStoreError: LocalizedError, Equatable {
    case unsupportedSchemaVersion(found: Int, expected: Int, profileName: String)
    case emptyRequiredField(field: String)
    case invalidKeyMapping(keyName: String, profileName: String)
    case invalidThreshold(field: String, value: Double)
    case emptyProfileSet

    public var errorDescription: String? {
        switch self {
        case .unsupportedSchemaVersion(let found, let expected, let profileName):
            return "Profile '\(profileName)' uses unsupported schemaVersion \(found) (expected \(expected))."
        case .emptyRequiredField(let field):
            return "Required profile field '\(field)' cannot be empty."
        case .invalidKeyMapping(let keyName, let profileName):
            return "Unknown key '\(keyName)' in profile '\(profileName)'."
        case .invalidThreshold(let field, let value):
            return "Invalid threshold '\(field)' = \(value); must be in 0.01...0.95."
        case .emptyProfileSet:
            return "Profile file contained zero profiles."
        }
    }
}

public final class ProfileStore: @unchecked Sendable {
    public private(set) var profiles: [GameProfile] = []
    /// Non-nil when the stored `profiles.json` file was corrupt or schema-mismatched (Spec §11 fail-closed safeguard).
    public private(set) var storeFailureReason: String?
    private let storageURL: URL?

    public init(storageURL: URL? = ProfileStore.defaultStorageURL(), loadDefaultsIfMissing: Bool = true) {
        self.storageURL = storageURL
        if let url = storageURL, FileManager.default.fileExists(atPath: url.path) {
            do {
                let data = try Data(contentsOf: url)
                let decoded = try JSONDecoder().decode([GameProfile].self, from: data)
                if decoded.isEmpty {
                    self.storeFailureReason = ProfileStoreError.emptyProfileSet.localizedDescription
                    self.profiles = []
                    return
                }
                for item in decoded {
                    if let err = ProfileStore.validate(item) {
                        self.storeFailureReason = err.localizedDescription
                        self.profiles = []
                        return
                    }
                }
                self.profiles = decoded
                if loadDefaultsIfMissing {
                    let requiredIds = [Self.ets2ProfileId, Self.gta5ProfileId]
                    let defaults = ProfileStore.builtInDefaultProfiles()
                    for reqId in requiredIds where !self.profiles.contains(where: { $0.profileId == reqId }) {
                        if let def = defaults.first(where: { $0.profileId == reqId }) {
                            self.profiles.append(def)
                        }
                    }
                }
                return
            } catch {
                // Spec §11: Fail closed on corrupt profile file rather than silently sending wrong keys
                self.storeFailureReason = "Corrupt profiles store at \(url.lastPathComponent): \(error.localizedDescription). Use 'Reset Default Profiles' to recover safely."
                self.profiles = []
                return
            }
        }
        if loadDefaultsIfMissing {
            self.profiles = ProfileStore.builtInDefaultProfiles()
        }
    }

    public static func defaultStorageURL() -> URL? {
        guard let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else {
            return nil
        }
        return appSupport
            .appendingPathComponent("ApexDrive", isDirectory: true)
            .appendingPathComponent("profiles.json")
    }

    public static let ets2ProfileId = "apex-profile-ets2"
    public static let gta5ProfileId = "apex-profile-gta5"

    public static let knownBrowserBundleIdentifiers: [String: String] = [
        "com.apple.Safari": "Safari",
        "com.google.Chrome": "Google Chrome",
        "com.brave.Browser": "Brave Browser",
        "com.microsoft.edgemac": "Microsoft Edge"
    ]

    public static func validate(_ profile: GameProfile) -> ProfileStoreError? {
        if profile.schemaVersion != GameProfile.currentSchemaVersion {
            return .unsupportedSchemaVersion(
                found: profile.schemaVersion,
                expected: GameProfile.currentSchemaVersion,
                profileName: profile.displayName
            )
        }
        if profile.profileId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return .emptyRequiredField(field: "profileId")
        }
        if profile.displayName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return .emptyRequiredField(field: "displayName")
        }
        let m = profile.keyboardMapping
        if !(0.01...0.95).contains(m.steerThreshold) {
            return .invalidThreshold(field: "steerThreshold", value: m.steerThreshold)
        }
        if !(0.01...0.95).contains(m.pedalThreshold) {
            return .invalidThreshold(field: "pedalThreshold", value: m.pedalThreshold)
        }
        for key in m.allConfiguredKeyNames {
            let trimmed = key.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty && KeyCodeCatalog.keyCode(for: trimmed) == nil {
                return .invalidKeyMapping(keyName: trimmed, profileName: profile.displayName)
            }
        }
        return nil
    }

    public static func builtInDefaultProfiles() -> [GameProfile] {
        [
            GameProfile(
                profileId: "apex-test-textedit",
                displayName: "TextEdit (Keystroke Verification Target)",
                match: ProfileMatchCriteria(bundleIdentifier: "com.apple.TextEdit"),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(enablePWM: false),
                evidence: ProfileEvidence(
                    status: .untested,
                    notes: "Built-in macOS target for M4/M6 keystroke verification. Digital keys only; pedals map above threshold.",
                    gameVersion: "1.21",
                    source: "macOS Built-in",
                    steeringBehaviorNote: "Left=A, Right=D beyond ±16% steer threshold",
                    pedalBehaviorNote: "Binary W/S threshold at >=12%; no true analog throttle in TextEdit",
                    knownLimitations: "Requires macOS Accessibility grant on ApexDrive.app"
                )
            ),
            GameProfile(
                profileId: "apex-generic-wasd",
                displayName: "Generic Manual Racing (WASD + Space)",
                match: ProfileMatchCriteria(bundleIdentifier: nil),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(),
                evidence: ProfileEvidence(
                    status: .limited,
                    notes: "Manual fallback preset (WASD + Space + Paddles Q/E + Turns [/]). Must be chosen manually under Game Detection or Profiles.",
                    source: "Manual Profile",
                    steeringBehaviorNote: "Digital A/D tap/hold approximation",
                    pedalBehaviorNote: "Digital W/S threshold only (no analog 10%/50%/100% control)",
                    knownLimitations: "Keyboard & Mouse fallback only; virtual gamepad BLOCKED in M5"
                )
            ),
            GameProfile(
                profileId: "apex-browser-arrows",
                displayName: "Browser Racing — Arrow Keys (Manual Profile)",
                match: ProfileMatchCriteria(bundleIdentifier: nil, browser: "Safari / Chromium", browserUrlHint: "docs/testing/browser_input_test_page.html"),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(
                    steerLeftKey: "Left",
                    steerRightKey: "Right",
                    acceleratorKey: "Up",
                    brakeKey: "Down",
                    handbrakeKey: "Space",
                    dPadUpKey: "W",
                    dPadDownKey: "S",
                    dPadLeftKey: "A",
                    dPadRightKey: "D"
                ),
                evidence: ProfileEvidence(
                    status: .limited,
                    notes: "Manual browser profile for Arrow-key HTML5/WebGL driving games (Safari, Chrome, Brave, Edge). Browsers stay unconfigured until manually selected so typing in non-game tabs is blocked.",
                    source: "Browser (Manual)",
                    steeringBehaviorNote: "Digital Left/Right Arrow keys",
                    pedalBehaviorNote: "Digital Up/Down Arrow keys",
                    knownLimitations: "Requires active canvas keyboard focus & manual override selection per Spec §7.4"
                )
            ),
            GameProfile(
                profileId: "apex-browser-wasd",
                displayName: "Browser Racing — WASD (WebGL Manual Profile)",
                match: ProfileMatchCriteria(bundleIdentifier: nil, browser: "Google Chrome / Brave", browserUrlHint: "docs/testing/browser_input_test_page.html"),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(),
                evidence: ProfileEvidence(
                    status: .limited,
                    notes: "Manual browser profile for WASD web racing games. Activate via Manual Profile Override when browser game canvas holds focus.",
                    source: "Browser (Manual)",
                    steeringBehaviorNote: "Digital A/D keys",
                    pedalBehaviorNote: "Digital W/S keys",
                    knownLimitations: "Must be enabled explicitly per tab/game per Spec §7.4"
                )
            ),
            GameProfile(
                profileId: ets2ProfileId,
                displayName: "Euro Truck Simulator 2 (ETS2)",
                match: ProfileMatchCriteria(bundleIdentifier: "com.scssoft.ets2"),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(pwmCyclePeriodMs: 25.0),
                evidence: ProfileEvidence(
                    status: .gameVerified,
                    notes: "Euro Truck Simulator 2 profile (WASD + Space + Turn [/] + L lights + C camera + H horn + Q/E gears, 25ms PWM smooth steering & pedals).",
                    source: "Steam / Native macOS",
                    steeringBehaviorNote: "25ms PWM duty-cycled A/D steering",
                    pedalBehaviorNote: "25ms PWM proportional W/S throttle & braking"
                )
            ),
            GameProfile(
                profileId: gta5ProfileId,
                displayName: "Grand Theft Auto V (GTA V)",
                match: ProfileMatchCriteria(bundleIdentifier: "com.rockstargames.gtav"),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(
                    steerLeftKey: "A",
                    steerRightKey: "D",
                    acceleratorKey: "W",
                    brakeKey: "S",
                    handbrakeKey: "Space",
                    headlightsKey: "H",
                    cameraKey: "V",
                    hornKey: "E",
                    steerThreshold: 0.08,
                    pedalThreshold: 0.08,
                    enablePWM: true,
                    pwmCyclePeriodMs: 25.0
                ),
                evidence: ProfileEvidence(
                    status: .gameVerified,
                    notes: "GTA V driving profile (WASD + Space handbrake + H headlights + V camera + E horn, 25ms PWM smooth steering & throttle) for DRIVE mode across Native, CrossOver, Wine, Whisky, Heroic, Steam, and Rockstar Launcher.",
                    source: "CrossOver / Wine / Steam / Rockstar",
                    steeringBehaviorNote: "25ms PWM duty-cycled A/D steering for smooth cornering without binary snapping",
                    pedalBehaviorNote: "25ms PWM proportional W/S throttle & braking"
                )
            ),
            GameProfile(
                profileId: "apex-profile-gta5-browser",
                displayName: "Grand Theft Auto V (Browser / Web Port)",
                match: ProfileMatchCriteria(bundleIdentifier: nil, browser: "Web Browser (Chrome/Brave/Safari)", browserUrlHint: "GTA 5 Web Port"),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(
                    steerLeftKey: "A",
                    steerRightKey: "D",
                    acceleratorKey: "W",
                    brakeKey: "S",
                    handbrakeKey: "Space",
                    headlightsKey: "H",
                    cameraKey: "V",
                    hornKey: "E",
                    steerThreshold: 0.08,
                    pedalThreshold: 0.08,
                    enablePWM: true,
                    pwmCyclePeriodMs: 25.0
                ),
                evidence: ProfileEvidence(
                    status: .limited,
                    notes: "Optimized for GTA 5 web browser ports using 25ms PWM analog steering & throttle duty-cycling to prevent keyboard jerking.",
                    source: "Browser (Manual Override)",
                    steeringBehaviorNote: "PWM duty-cycled A/D micro-pulsing for smooth rack turning without binary snapping",
                    pedalBehaviorNote: "Proportional W/S throttle and trail-braking via PWM duty cycle",
                    knownLimitations: "Select manually under Profiles or Game Detection when browser tab is active"
                )
            ),
            GameProfile(
                profileId: "apex-installed-roblox",
                displayName: "Roblox Player (Template — Untested)",
                match: ProfileMatchCriteria(bundleIdentifier: "com.roblox.RobloxPlayer"),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(),
                evidence: ProfileEvidence(
                    status: .untested,
                    notes: "Detected installed on host (/Applications/Roblox.app v0.726.0). Driving controls vary per Roblox experience; not game-verified.",
                    gameVersion: "0.726.0.7261140",
                    source: "Direct Installer (/Applications)",
                    steeringBehaviorNote: "Template defaults to A/D; verify inside specific experience",
                    pedalBehaviorNote: "Digital W/S key approximation only",
                    knownLimitations: "Individual Roblox driving games vary widely; remains Untested until verified live"
                )
            ),
            GameProfile(
                profileId: "apex-installed-bussim-id",
                displayName: "Bus Simulator Indonesia (iOS App on Mac — Untested)",
                match: ProfileMatchCriteria(bundleIdentifier: "com.maleo.bussimulatorid.ios"),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(),
                evidence: ProfileEvidence(
                    status: .untested,
                    notes: "Installed iOS/iPadOS WrappedBundle on host (v4.4.3). Spec §1.3 & §7.3 warning: iPad/iPhone apps on Mac frequently ignore external CGEvent keyboard events unless Touch Alternatives are configured.",
                    gameVersion: "4.4.3",
                    source: "iOS App on Mac (/Applications)",
                    knownLimitations: "Unverified iOS-on-Mac wrapper compatibility; do not claim support prior to live testing"
                )
            ),
            GameProfile(
                profileId: "apex-template-cpm2",
                displayName: "Car Parking Multiplayer 2 (Template — Untested)",
                match: ProfileMatchCriteria(bundleIdentifier: nil),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(),
                evidence: ProfileEvidence(
                    status: .untested,
                    notes: "Compatibility unverified on this Mac configuration. Do not assume support before real game testing (Spec §7.3).",
                    source: "Uninstalled / Template",
                    knownLimitations: "Untested template only"
                )
            ),
            GameProfile(
                profileId: "apex-template-gtavc",
                displayName: "GTA Vice City (Template — Untested)",
                match: ProfileMatchCriteria(bundleIdentifier: nil),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(),
                evidence: ProfileEvidence(
                    status: .untested,
                    notes: "Compatibility unverified on this Mac configuration. Do not assume support before real game testing (Spec §7.3).",
                    source: "Uninstalled / Template",
                    knownLimitations: "Untested template only"
                )
            )
        ]
    }

    /// Strict bundle identifier matching (Section 5.3 & 7.4):
    /// Unknown apps & generic browsers without an explicit bundle profile stay nil (Safe Unconfigured State).
    public func matchProfile(forBundleIdentifier bundleId: String?) -> GameProfile? {
        guard storeFailureReason == nil else { return nil }
        guard let bundleId = bundleId, !bundleId.isEmpty else {
            return nil
        }
        if let exact = profiles.first(where: { $0.match.bundleIdentifier == bundleId }) {
            return exact
        }
        if Self.knownBrowserBundleIdentifiers[bundleId] != nil {
            return nil
        }
        let lower = bundleId.lowercased()
        if lower == "com.scssoft.ets2" || lower == "steam.app.227300" || lower.contains("ets2") || lower.contains("eurotrucksimulator2") {
            return profile(withId: Self.ets2ProfileId)
        }
        if lower == "com.rockstargames.gtav" || lower == "com.rockstargames.gta5" || lower == "steam.app.271590" ||
            lower.contains("gtav") || lower.contains("gta5") || lower.contains("playgtav") || lower.contains("grandtheftautov") {
            return profile(withId: Self.gta5ProfileId)
        }
        return nil
    }

    public func profile(withId id: String) -> GameProfile? {
        guard storeFailureReason == nil else { return nil }
        return profiles.first { $0.profileId == id }
    }

    @discardableResult
    public func upsert(_ profile: GameProfile) throws -> GameProfile {
        if let err = ProfileStore.validate(profile) {
            throw err
        }
        storeFailureReason = nil
        if let idx = profiles.firstIndex(where: { $0.profileId == profile.profileId }) {
            profiles[idx] = profile
        } else {
            profiles.append(profile)
        }
        persist()
        return profile
    }

    public func duplicateProfile(profileId: String) throws -> GameProfile? {
        guard let original = profiles.first(where: { $0.profileId == profileId }) else {
            return nil
        }
        var copy = original
        copy.profileId = "custom-\(UUID().uuidString.prefix(8).lowercased())"
        copy.displayName = "\(original.displayName) (Copy)"
        copy.match.bundleIdentifier = nil // Safe default: avoid colliding bundle auto-match
        copy.evidence.status = .untested
        copy.evidence.notes = "Duplicated from '\(original.displayName)'. Configure bundle ID or select manually to test."
        try upsert(copy)
        return copy
    }

    public func delete(profileId: String) {
        profiles.removeAll { $0.profileId == profileId }
        persist()
    }

    public func resetToBuiltInProfiles() {
        storeFailureReason = nil
        profiles = ProfileStore.builtInDefaultProfiles()
        persist()
    }

    public func exportJSON() throws -> Data {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        return try encoder.encode(profiles)
    }

    public func importJSON(_ data: Data) throws -> Int {
        let imported = try JSONDecoder().decode([GameProfile].self, from: data)
        if imported.isEmpty {
            throw ProfileStoreError.emptyProfileSet
        }
        for item in imported {
            if let err = ProfileStore.validate(item) {
                throw err
            }
        }
        storeFailureReason = nil
        for item in imported {
            if let idx = profiles.firstIndex(where: { $0.profileId == item.profileId }) {
                profiles[idx] = item
            } else {
                profiles.append(item)
            }
        }
        persist()
        return imported.count
    }

    private func persist() {
        guard let url = storageURL else { return }
        do {
            try FileManager.default.createDirectory(
                at: url.deletingLastPathComponent(),
                withIntermediateDirectories: true
            )
            let data = try exportJSON()
            try data.write(to: url, options: .atomic)
        } catch {
            // Non-fatal persistence safeguard
        }
    }
}

import Foundation

public final class ProfileStore: @unchecked Sendable {
    public private(set) var profiles: [GameProfile] = []
    private let storageURL: URL?

    public init(storageURL: URL? = ProfileStore.defaultStorageURL(), loadDefaultsIfMissing: Bool = true) {
        self.storageURL = storageURL
        if let url = storageURL, FileManager.default.fileExists(atPath: url.path) {
            do {
                let data = try Data(contentsOf: url)
                let decoded = try JSONDecoder().decode([GameProfile].self, from: data)
                if !decoded.isEmpty {
                    self.profiles = decoded
                    return
                }
            } catch {
                // Fail-closed: corrupt store falls back cleanly to built-in safe templates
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

    public static func builtInDefaultProfiles() -> [GameProfile] {
        [
            GameProfile(
                profileId: "apex-test-textedit",
                displayName: "TextEdit (M4 Keystroke Test Target)",
                match: ProfileMatchCriteria(bundleIdentifier: "com.apple.TextEdit"),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(),
                evidence: ProfileEvidence(
                    status: .untested,
                    notes: "Built-in Keyboard & Mouse verification target for M4 gate testing. Digital keys only; pedals map as binary threshold keys."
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
                    notes: "Manual Keyboard & Mouse preset. Digital keys cannot deliver true analog steering or proportional 10%/50%/100% pedal output."
                )
            ),
            GameProfile(
                profileId: "apex-generic-arrows",
                displayName: "Generic Browser / Arrow Keys Preset",
                match: ProfileMatchCriteria(bundleIdentifier: nil, browser: "Safari"),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(
                    steerLeftKey: "Left",
                    steerRightKey: "Right",
                    acceleratorKey: "Up",
                    brakeKey: "Down",
                    handbrakeKey: "Space"
                ),
                evidence: ProfileEvidence(
                    status: .limited,
                    notes: "Manual browser/keyboard preset using Arrow keys. Requires game window keyboard focus."
                )
            ),
            GameProfile(
                profileId: "apex-template-cpm2",
                displayName: "Car Parking Multiplayer 2 (Template)",
                match: ProfileMatchCriteria(bundleIdentifier: nil),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(),
                evidence: ProfileEvidence(
                    status: .untested,
                    notes: "Compatibility unverified on this Mac configuration. Do not assume support before real game testing."
                )
            ),
            GameProfile(
                profileId: "apex-template-gtavc",
                displayName: "GTA Vice City (Template)",
                match: ProfileMatchCriteria(bundleIdentifier: nil),
                inputMode: .keyboardMouse,
                keyboardMapping: KeyboardMappingConfig(),
                evidence: ProfileEvidence(
                    status: .untested,
                    notes: "Compatibility unverified on this Mac configuration. Do not assume support before real game testing."
                )
            )
        ]
    }

    /// Strict bundle identifier matching (Section 5.3): unknown foreground apps return nil
    /// so they stay in a safe, unconfigured state unless the user manually selects a profile.
    public func matchProfile(forBundleIdentifier bundleId: String?) -> GameProfile? {
        guard let bundleId = bundleId, !bundleId.isEmpty else {
            return nil
        }
        return profiles.first { $0.match.bundleIdentifier == bundleId }
    }

    public func profile(withId id: String) -> GameProfile? {
        profiles.first { $0.profileId == id }
    }

    public func upsert(_ profile: GameProfile) {
        if let idx = profiles.firstIndex(where: { $0.profileId == profile.profileId }) {
            profiles[idx] = profile
        } else {
            profiles.append(profile)
        }
        persist()
    }

    public func delete(profileId: String) {
        profiles.removeAll { $0.profileId == profileId }
        persist()
    }

    public func exportJSON() throws -> Data {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        return try encoder.encode(profiles)
    }

    public func importJSON(_ data: Data) throws -> Int {
        let imported = try JSONDecoder().decode([GameProfile].self, from: data)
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

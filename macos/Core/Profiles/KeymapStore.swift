import Foundation

public struct KeymapActionEntry: Codable, Identifiable, Equatable, Sendable {
    public var id: String
    public var group: String
    public var label: String
    public var key: String
    public var defaultKey: String
    public var mode: String

    public init(id: String, group: String, label: String, key: String, defaultKey: String, mode: String) {
        self.id = id
        self.group = group
        self.label = label
        self.key = key
        self.defaultKey = defaultKey
        self.mode = mode
    }
}

public final class KeymapStore: @unchecked Sendable {
    public static let defaultActions: [KeymapActionEntry] = [
        // Engine & Drivetrain (13)
        .init(id: "ignition_toggle", group: "engine", label: "Electrics / Ignition", key: "E", defaultKey: "E", mode: "tap"),
        .init(id: "engine_crank", group: "engine", label: "Engine Crank", key: "E", defaultKey: "E", mode: "long_press"),
        .init(id: "parking_brake", group: "engine", label: "Parking Brake", key: "Space", defaultKey: "Space", mode: "toggle"),
        .init(id: "engine_brake_toggle", group: "engine", label: "Engine Brake", key: "B", defaultKey: "B", mode: "toggle"),
        .init(id: "engine_brake_up", group: "engine", label: "Eng Brake +", key: "NumpadPlus", defaultKey: "NumpadPlus", mode: "tap"),
        .init(id: "engine_brake_down", group: "engine", label: "Eng Brake -", key: "NumpadMinus", defaultKey: "NumpadMinus", mode: "tap"),
        .init(id: "retarder_up", group: "engine", label: "Retarder +", key: ";", defaultKey: ";", mode: "tap"),
        .init(id: "retarder_down", group: "engine", label: "Retarder -", key: "'", defaultKey: "'", mode: "tap"),
        .init(id: "diff_lock", group: "engine", label: "Diff Lock", key: "V", defaultKey: "V", mode: "toggle"),
        .init(id: "truck_axle_lift", group: "engine", label: "Truck Axle", key: "U", defaultKey: "U", mode: "toggle"),
        .init(id: "trailer_axle_lift", group: "engine", label: "Trailer Axle", key: "Y", defaultKey: "Y", mode: "toggle"),
        .init(id: "gear_shift_up", group: "engine", label: "Shift Up", key: "LShift", defaultKey: "LShift", mode: "tap"),
        .init(id: "gear_shift_down", group: "engine", label: "Shift Down", key: "LCtrl", defaultKey: "LCtrl", mode: "tap"),

        // Lights & Signals (10)
        .init(id: "light_mode", group: "lights", label: "Light Mode", key: "L", defaultKey: "L", mode: "tap"),
        .init(id: "high_beam", group: "lights", label: "High Beam", key: "K", defaultKey: "K", mode: "toggle"),
        .init(id: "hazard", group: "lights", label: "Hazard", key: "F", defaultKey: "F", mode: "toggle"),
        .init(id: "beacon", group: "lights", label: "Beacon", key: "O", defaultKey: "O", mode: "toggle"),
        .init(id: "light_horn", group: "lights", label: "Light Horn", key: "J", defaultKey: "J", mode: "momentary"),
        .init(id: "air_horn", group: "lights", label: "Air Horn", key: "N", defaultKey: "N", mode: "momentary"),
        .init(id: "horn", group: "lights", label: "Horn", key: "H", defaultKey: "H", mode: "momentary"),
        .init(id: "wipers", group: "lights", label: "Wipers", key: "P", defaultKey: "P", mode: "tap"),
        .init(id: "blinker_left", group: "lights", label: "Left Blinker", key: "[", defaultKey: "[", mode: "toggle"),
        .init(id: "blinker_right", group: "lights", label: "Right Blinker", key: "]", defaultKey: "]", mode: "toggle"),

        // Cruise Control (5)
        .init(id: "cruise_toggle", group: "cruise", label: "Cruise", key: "C", defaultKey: "C", mode: "toggle"),
        .init(id: "cruise_speed_up", group: "cruise", label: "Cruise +", key: "PageUp", defaultKey: "PageUp", mode: "tap"),
        .init(id: "cruise_speed_down", group: "cruise", label: "Cruise -", key: "PageDown", defaultKey: "PageDown", mode: "tap"),
        .init(id: "cruise_resume", group: "cruise", label: "CC Resume", key: "Home", defaultKey: "Home", mode: "tap"),
        .init(id: "cruise_adaptive_dist", group: "cruise", label: "ACC Dist", key: "End", defaultKey: "End", mode: "tap"),

        // Cabin & Suspension (13)
        .init(id: "trailer_attach", group: "cabin", label: "Trailer Detach", key: "T", defaultKey: "T", mode: "confirm_required"),
        .init(id: "window_left_up", group: "cabin", label: "L Win Up", key: "Insert", defaultKey: "Insert", mode: "momentary"),
        .init(id: "window_left_down", group: "cabin", label: "L Win Dn", key: "Delete", defaultKey: "Delete", mode: "momentary"),
        .init(id: "window_right_up", group: "cabin", label: "R Win Up", key: "Numpad7", defaultKey: "Numpad7", mode: "momentary"),
        .init(id: "window_right_down", group: "cabin", label: "R Win Dn", key: "Numpad1", defaultKey: "Numpad1", mode: "momentary"),
        .init(id: "susp_front_up", group: "cabin", label: "Front Susp +", key: "Numpad8", defaultKey: "Numpad8", mode: "momentary"),
        .init(id: "susp_front_down", group: "cabin", label: "Front Susp -", key: "Numpad2", defaultKey: "Numpad2", mode: "momentary"),
        .init(id: "susp_rear_up", group: "cabin", label: "Rear Susp +", key: "Numpad9", defaultKey: "Numpad9", mode: "momentary"),
        .init(id: "susp_rear_down", group: "cabin", label: "Rear Susp -", key: "Numpad3", defaultKey: "Numpad3", mode: "momentary"),
        .init(id: "susp_reset", group: "cabin", label: "Susp Reset", key: "Numpad0", defaultKey: "Numpad0", mode: "tap"),
        .init(id: "dashboard_mode", group: "cabin", label: "Dash Mode", key: "I", defaultKey: "I", mode: "tap"),
        .init(id: "dashboard_map_zoom", group: "cabin", label: "Dash Zoom", key: "NumpadDot", defaultKey: "NumpadDot", mode: "tap"),
        .init(id: "interact", group: "cabin", label: "Interact / OK", key: "Enter", defaultKey: "Enter", mode: "tap"),

        // HUD & Advisor (10)
        .init(id: "mirrors_toggle", group: "hud", label: "Mirrors", key: "F2", defaultKey: "F2", mode: "tap"),
        .init(id: "advisor_mode", group: "hud", label: "Advisor", key: "F3", defaultKey: "F3", mode: "tap"),
        .init(id: "light_mirror_adjust", group: "hud", label: "Cab Adjust", key: "F4", defaultKey: "F4", mode: "tap"),
        .init(id: "advisor_nav", group: "hud", label: "RA Nav", key: "F5", defaultKey: "F5", mode: "tap"),
        .init(id: "advisor_job", group: "hud", label: "RA Job", key: "F6", defaultKey: "F6", mode: "tap"),
        .init(id: "advisor_diag", group: "hud", label: "RA Diag/Tow", key: "F7", defaultKey: "F7", mode: "tap"),
        .init(id: "advisor_info", group: "hud", label: "RA Info", key: "F8", defaultKey: "F8", mode: "tap"),
        .init(id: "world_map", group: "hud", label: "World Map", key: "M", defaultKey: "M", mode: "tap"),
        .init(id: "garage_manager", group: "hud", label: "Garage", key: "G", defaultKey: "G", mode: "tap"),
        .init(id: "radio", group: "hud", label: "Radio", key: "R", defaultKey: "R", mode: "tap"),

        // Cameras & Look (7)
        .init(id: "cam_interior", group: "cameras", label: "1 Interior", key: "1", defaultKey: "1", mode: "tap"),
        .init(id: "cam_chase", group: "cameras", label: "2 Chase", key: "2", defaultKey: "2", mode: "tap"),
        .init(id: "cam_top", group: "cameras", label: "3 Top", key: "3", defaultKey: "3", mode: "tap"),
        .init(id: "cam_wheel", group: "cameras", label: "7 Wheel", key: "7", defaultKey: "7", mode: "tap"),
        .init(id: "cam_exterior_cycle", group: "cameras", label: "Cam Cycle", key: "8", defaultKey: "8", mode: "tap"),
        .init(id: "look_left", group: "cameras", label: "Look Left", key: "Numpad4", defaultKey: "Numpad4", mode: "momentary"),
        .init(id: "look_right", group: "cameras", label: "Look Right", key: "Numpad6", defaultKey: "Numpad6", mode: "momentary")
    ]

    private let lock = NSLock()
    private let storageURL: URL?
    private var entries: [KeymapActionEntry]

    public var onChange: (() -> Void)?

    public init(storageURL: URL? = KeymapStore.defaultStorageURL()) {
        self.storageURL = storageURL
        self.entries = KeymapStore.defaultActions
        if let url = storageURL, FileManager.default.fileExists(atPath: url.path) {
            if let data = try? Data(contentsOf: url),
               let overrides = try? JSONDecoder().decode([String: String].self, from: data) {
                for idx in entries.indices {
                    if let customKey = overrides[entries[idx].id],
                       KeyCodeCatalog.keyCode(for: customKey) != nil {
                        entries[idx].key = customKey
                    }
                }
            }
        }
    }

    public static func defaultStorageURL() -> URL? {
        guard let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else {
            return nil
        }
        return appSupport
            .appendingPathComponent("ApexDrive", isDirectory: true)
            .appendingPathComponent("custom-keymap.json")
    }

    public func allEntries() -> [KeymapActionEntry] {
        lock.lock()
        defer { lock.unlock() }
        return entries
    }

    public func key(for actionId: String) -> String? {
        lock.lock()
        defer { lock.unlock() }
        return entries.first(where: { $0.id == actionId })?.key
    }

    public func exportMap() -> [String: String] {
        lock.lock()
        defer { lock.unlock() }
        var map: [String: String] = [:]
        for entry in entries {
            map[entry.id] = entry.key
        }
        return map
    }

    @discardableResult
    public func setKey(_ keyName: String, for actionId: String) -> Bool {
        let trimmed = keyName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard KeyCodeCatalog.keyCode(for: trimmed) != nil else { return false }
        var updated = false
        lock.lock()
        if let idx = entries.firstIndex(where: { $0.id == actionId }) {
            entries[idx].key = trimmed
            updated = true
        }
        lock.unlock()
        if updated {
            persist()
            onChange?()
        }
        return updated
    }

    @discardableResult
    public func applyMap(_ map: [String: String]) -> Int {
        var count = 0
        lock.lock()
        for (actionId, keyName) in map {
            let trimmed = keyName.trimmingCharacters(in: .whitespacesAndNewlines)
            guard KeyCodeCatalog.keyCode(for: trimmed) != nil,
                  let idx = entries.firstIndex(where: { $0.id == actionId }) else { continue }
            entries[idx].key = trimmed
            count += 1
        }
        lock.unlock()
        if count > 0 {
            persist()
            onChange?()
        }
        return count
    }

    public func resetToDefaults() {
        lock.lock()
        entries = KeymapStore.defaultActions
        lock.unlock()
        persist()
        onChange?()
    }

    private func persist() {
        guard let url = storageURL else { return }
        let map = exportMap()
        do {
            try FileManager.default.createDirectory(
                at: url.deletingLastPathComponent(),
                withIntermediateDirectories: true
            )
            let encoder = JSONEncoder()
            encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
            let data = try encoder.encode(map)
            try data.write(to: url, options: .atomic)
        } catch {
            // Non-fatal persistence safeguard
        }
    }
}

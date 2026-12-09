using System.Text.Json;
using System.Text.Json.Serialization;

namespace ApexDrive.Core.Keymap;

public sealed record KeyBindingEntry(
    [property: JsonPropertyName("group")] string Group,
    [property: JsonPropertyName("label")] string Label,
    [property: JsonPropertyName("etsActionName")] string EtsActionName,
    [property: JsonPropertyName("controlsSiiMix")] string ControlsSiiMix,
    [property: JsonPropertyName("key")] string Key,
    [property: JsonPropertyName("scanCode")] ushort ScanCode,
    [property: JsonPropertyName("extended")] bool Extended,
    [property: JsonPropertyName("modifiers")] string[] Modifiers,
    [property: JsonPropertyName("mode")] string Mode,
    [property: JsonPropertyName("holdMs")] int HoldMs = 50,
    [property: JsonPropertyName("telemetryField")] string? TelemetryField = null,
    [property: JsonPropertyName("defaultSource")] string DefaultSource = "default",
    [property: JsonPropertyName("verifyInGame")] bool VerifyInGame = true,
    [property: JsonPropertyName("notes")] string? Notes = null
);

public sealed class Ets2KeymapFile
{
    [JsonPropertyName("version")] public int Version { get; set; } = 1;
    [JsonPropertyName("game")] public string Game { get; set; } = "Euro Truck Simulator 2";
    [JsonPropertyName("processName")] public string ProcessName { get; set; } = "eurotrucks2";
    [JsonPropertyName("actions")] public Dictionary<string, KeyBindingEntry> Actions { get; set; } = new(StringComparer.Ordinal);
}

public sealed class Ets2Keymap
{
    public IReadOnlyDictionary<string, KeyBindingEntry> Actions => _actions;
    public string ProcessName { get; }
    private readonly Dictionary<string, KeyBindingEntry> _actions;
    private readonly Dictionary<string, KeyBindingEntry> _defaults;

    public Ets2Keymap(Ets2KeymapFile file)
    {
        ProcessName = string.IsNullOrWhiteSpace(file.ProcessName) ? "eurotrucks2" : file.ProcessName;
        _defaults = new Dictionary<string, KeyBindingEntry>(file.Actions, StringComparer.Ordinal);
        _actions = new Dictionary<string, KeyBindingEntry>(file.Actions, StringComparer.Ordinal);
    }

    public static string DefaultCustomKeymapPath => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
        "ApexDrive", "custom-keymap.json");

    public static Ets2Keymap LoadFromFile(string path)
    {
        string json = File.ReadAllText(path);
        var file = JsonSerializer.Deserialize<Ets2KeymapFile>(json)
            ?? throw new InvalidDataException("Empty ets2-keymap.json");
        return new Ets2Keymap(file);
    }

    public static Ets2Keymap LoadFromRepoOrDefault(string? explicitPath = null, string? customKeymapPath = null)
    {
        Ets2Keymap keymap;
        if (!string.IsNullOrWhiteSpace(explicitPath) && File.Exists(explicitPath))
        {
            keymap = LoadFromFile(explicitPath);
        }
        else
        {
            string[] candidates =
            [
                Path.Combine(AppContext.BaseDirectory, "ets2-keymap.json"),
                Path.Combine(AppContext.BaseDirectory, "shared", "ets2-keymap.json"),
                Path.GetFullPath(Path.Combine(AppContext.BaseDirectory, "..", "..", "..", "..", "..", "shared", "ets2-keymap.json"))
            ];

            Ets2Keymap? loaded = null;
            foreach (string c in candidates)
            {
                if (File.Exists(c))
                {
                    loaded = LoadFromFile(c);
                    break;
                }
            }
            keymap = loaded ?? CreateFallback();
        }

        keymap.LoadCustomOverrides(customKeymapPath ?? DefaultCustomKeymapPath);
        return keymap;
    }

    public void LoadCustomOverrides(string? path = null)
    {
        string targetPath = path ?? DefaultCustomKeymapPath;
        if (!File.Exists(targetPath)) return;
        try
        {
            string raw = File.ReadAllText(targetPath);
            var overrides = JsonSerializer.Deserialize<Dictionary<string, KeyBindingEntry>>(raw);
            if (overrides is null) return;
            foreach (var (id, entry) in overrides)
            {
                if (_actions.ContainsKey(id) && !string.IsNullOrWhiteSpace(entry.Key) && entry.ScanCode > 0)
                {
                    _actions[id] = entry;
                }
            }
        }
        catch { }
    }

    public bool UpdateBinding(string actionId, string key, ushort scanCode, bool extended, string? customKeymapPath = null)
    {
        if (!_actions.TryGetValue(actionId, out var current)) return false;
        if (string.IsNullOrWhiteSpace(key) || scanCode == 0) return false;
        _actions[actionId] = current with { Key = key.Trim(), ScanCode = scanCode, Extended = extended, DefaultSource = "custom" };
        SaveCustomOverrides(customKeymapPath);
        return true;
    }

    public void SaveCustomOverrides(string? customKeymapPath = null)
    {
        string targetPath = customKeymapPath ?? DefaultCustomKeymapPath;
        var diff = new Dictionary<string, KeyBindingEntry>(StringComparer.Ordinal);
        foreach (var (id, entry) in _actions)
        {
            if (!_defaults.TryGetValue(id, out var def) ||
                def.Key != entry.Key ||
                def.ScanCode != entry.ScanCode ||
                def.Extended != entry.Extended)
            {
                diff[id] = entry;
            }
        }

        string? dir = Path.GetDirectoryName(targetPath);
        if (!string.IsNullOrEmpty(dir)) Directory.CreateDirectory(dir);
        File.WriteAllText(targetPath, JsonSerializer.Serialize(diff, new JsonSerializerOptions { WriteIndented = true }));
    }

    public void ResetToDefaults(string? customKeymapPath = null)
    {
        foreach (var (id, def) in _defaults)
        {
            _actions[id] = def;
        }
        string targetPath = customKeymapPath ?? DefaultCustomKeymapPath;
        try { if (File.Exists(targetPath)) File.Delete(targetPath); } catch { }
    }

    public string ExportKeymapJson() =>
        JsonSerializer.Serialize(new { v = 1, type = "keymap_state", actions = _actions });

    private static readonly Dictionary<string, (ushort ScanCode, bool Extended)> KeyScanTable =
        new(StringComparer.OrdinalIgnoreCase)
        {
            ["Esc"] = (0x01, false), ["Escape"] = (0x01, false),
            ["1"] = (0x02, false), ["2"] = (0x03, false), ["3"] = (0x04, false), ["4"] = (0x05, false),
            ["5"] = (0x06, false), ["6"] = (0x07, false), ["7"] = (0x08, false), ["8"] = (0x09, false),
            ["9"] = (0x0A, false), ["0"] = (0x0B, false), ["-"] = (0x0C, false), ["="] = (0x0D, false),
            ["Backspace"] = (0x0E, false), ["Tab"] = (0x0F, false),
            ["Q"] = (0x10, false), ["W"] = (0x11, false), ["E"] = (0x12, false), ["R"] = (0x13, false),
            ["T"] = (0x14, false), ["Y"] = (0x15, false), ["U"] = (0x16, false), ["I"] = (0x17, false),
            ["O"] = (0x18, false), ["P"] = (0x19, false), ["["] = (0x1A, false), ["]"] = (0x1B, false),
            ["Enter"] = (0x1C, false), ["Return"] = (0x1C, false),
            ["LCtrl"] = (0x1D, false), ["Ctrl"] = (0x1D, false), ["RCtrl"] = (0x1D, true),
            ["A"] = (0x1E, false), ["S"] = (0x1F, false), ["D"] = (0x20, false), ["F"] = (0x21, false),
            ["G"] = (0x22, false), ["H"] = (0x23, false), ["J"] = (0x24, false), ["K"] = (0x25, false),
            ["L"] = (0x26, false), [";"] = (0x27, false), ["'"] = (0x28, false), ["`"] = (0x29, false),
            ["LShift"] = (0x2A, false), ["Shift"] = (0x2A, false), ["\\"] = (0x2B, false),
            ["Z"] = (0x2C, false), ["X"] = (0x2D, false), ["C"] = (0x2E, false), ["V"] = (0x2F, false),
            ["B"] = (0x30, false), ["N"] = (0x31, false), ["M"] = (0x32, false),
            [","] = (0x33, false), ["."] = (0x34, false), ["/"] = (0x35, false),
            ["RShift"] = (0x36, false), ["LAlt"] = (0x38, false), ["Alt"] = (0x38, false), ["RAlt"] = (0x38, true),
            ["Space"] = (0x39, false), ["CapsLock"] = (0x3A, false),
            ["F1"] = (0x3B, false), ["F2"] = (0x3C, false), ["F3"] = (0x3D, false), ["F4"] = (0x3E, false),
            ["F5"] = (0x3F, false), ["F6"] = (0x40, false), ["F7"] = (0x41, false), ["F8"] = (0x42, false),
            ["F9"] = (0x43, false), ["F10"] = (0x44, false), ["F11"] = (0x57, false), ["F12"] = (0x58, false),
            ["Numpad7"] = (0x47, false), ["Numpad8"] = (0x48, false), ["Numpad9"] = (0x49, false),
            ["NumpadMinus"] = (0x4A, false), ["NumMinus"] = (0x4A, false),
            ["Numpad4"] = (0x4B, false), ["Numpad5"] = (0x4C, false), ["Numpad6"] = (0x4D, false),
            ["NumpadPlus"] = (0x4E, false), ["NumPlus"] = (0x4E, false),
            ["Numpad1"] = (0x4F, false), ["Numpad2"] = (0x50, false), ["Numpad3"] = (0x51, false),
            ["Numpad0"] = (0x52, false), ["NumpadDot"] = (0x53, false),
            ["Home"] = (0x47, true), ["Up"] = (0x48, true), ["PageUp"] = (0x49, true),
            ["Left"] = (0x4B, true), ["Right"] = (0x4D, true),
            ["End"] = (0x4F, true), ["Down"] = (0x50, true), ["PageDown"] = (0x51, true),
            ["Insert"] = (0x52, true), ["Delete"] = (0x53, true)
        };

    public static bool TryResolveScanCode(string? keyName, out ushort scanCode, out bool extended)
    {
        if (!string.IsNullOrWhiteSpace(keyName) && KeyScanTable.TryGetValue(keyName.Trim(), out var entry))
        {
            scanCode = entry.ScanCode;
            extended = entry.Extended;
            return true;
        }
        scanCode = 0;
        extended = false;
        return false;
    }

    public static Ets2Keymap CreateFallback()
    {
        var file = new Ets2KeymapFile
        {
            Actions = new Dictionary<string, KeyBindingEntry>(StringComparer.Ordinal)
            {
                ["ignition_toggle"] = new("engine", "Electrics / Ignition", "Engine / Electrics", "engine", "E", 18, false, [], "tap"),
                ["engine_crank"] = new("engine", "Engine Crank", "Start / Stop Engine (Hold)", "engine", "E", 18, false, [], "long_press", 650),
                ["parking_brake"] = new("engine", "Parking Brake", "Parking Brake", "parkingbrake", "Space", 57, false, [], "toggle", 50, "parkingBrake"),
                ["engine_brake_toggle"] = new("engine", "Engine Brake", "Engine Brake Toggle", "motorbrake", "B", 48, false, [], "toggle", 50, "motorBrake"),
                ["engine_brake_up"] = new("engine", "Eng Brake +", "Engine Brake Increase", "motorbrakeup", "NumpadPlus", 78, false, [], "tap", 50, null, "custom"),
                ["engine_brake_down"] = new("engine", "Eng Brake -", "Engine Brake Decrease", "motorbrakedown", "NumpadMinus", 74, false, [], "tap", 50, null, "custom"),
                ["retarder_up"] = new("engine", "Retarder +", "Retarder Increase", "retarderup", ";", 39, false, [], "tap"),
                ["retarder_down"] = new("engine", "Retarder -", "Retarder Decrease", "retarderdown", "'", 40, false, [], "tap"),
                ["diff_lock"] = new("engine", "Diff Lock", "Differential Lock", "difflock", "V", 47, false, [], "toggle", 50, "differentialLock"),
                ["truck_axle_lift"] = new("engine", "Truck Axle", "Lift/Drop Truck Axle", "liftaxle", "U", 22, false, [], "toggle", 50, "liftAxle", "custom"),
                ["trailer_axle_lift"] = new("engine", "Trailer Axle", "Lift/Drop Trailer Axle", "trailer_axle", "Y", 21, false, [], "toggle", 50, "trailerLiftAxle", "custom"),
                ["gear_shift_up"] = new("engine", "Shift Up", "Shift Up (Real Automatic)", "gearup", "LShift", 42, false, [], "tap"),
                ["gear_shift_down"] = new("engine", "Shift Down", "Shift Down (Real Automatic)", "geardown", "LCtrl", 29, false, [], "tap"),
                ["light_mode"] = new("lights", "Light Mode", "Light Modes", "light", "L", 38, false, [], "tap"),
                ["high_beam"] = new("lights", "High Beam", "High Beam Headlights", "hblight", "K", 37, false, [], "toggle", 50, "lightsBeamHigh"),
                ["hazard"] = new("lights", "Hazard", "Hazard Warning", "warning", "F", 33, false, [], "toggle", 50, "lightsHazard"),
                ["beacon"] = new("lights", "Beacon", "Warning Beacon", "beacon", "O", 24, false, [], "toggle", 50, "lightsBeacon"),
                ["light_horn"] = new("lights", "Light Horn", "Headlight Flasher (Light Horn)", "lighthorn", "J", 36, false, [], "momentary"),
                ["air_horn"] = new("lights", "Air Horn", "Air Horn", "airhorn", "N", 49, false, [], "momentary"),
                ["horn"] = new("lights", "Horn", "Horn", "horn", "H", 35, false, [], "momentary"),
                ["wipers"] = new("lights", "Wipers", "Wipers", "wipers", "P", 25, false, [], "tap"),
                ["blinker_left"] = new("lights", "Left Blinker", "Left-Turn Indicator", "lblinker", "[", 26, false, [], "toggle", 50, "blinkerLeftOn"),
                ["blinker_right"] = new("lights", "Right Blinker", "Right-Turn Indicator", "rblinker", "]", 27, false, [], "toggle", 50, "blinkerRightOn"),
                ["cruise_toggle"] = new("cruise", "Cruise", "Cruise Control", "cruisectrl", "C", 46, false, [], "toggle", 50, "cruiseControlOn"),
                ["cruise_speed_up"] = new("cruise", "Cruise +", "Cruise Control Speed Increase", "cruisectrlinc", "PageUp", 73, true, [], "tap", 50, null, "custom"),
                ["cruise_speed_down"] = new("cruise", "Cruise -", "Cruise Control Speed Decrease", "cruisectrldec", "PageDown", 81, true, [], "tap", 50, null, "custom"),
                ["cruise_resume"] = new("cruise", "CC Resume", "Cruise Control Resume", "cruisectrlres", "Home", 71, true, [], "tap", 50, null, "custom"),
                ["cruise_adaptive_dist"] = new("cruise", "ACC Dist", "Adaptive Cruise Distance", "accdist", "End", 79, true, [], "tap", 50, null, "custom"),
                ["trailer_attach"] = new("cabin", "Trailer Detach", "Attach / Detach Trailer", "attach", "T", 20, false, [], "confirm_required"),
                ["window_left_up"] = new("cabin", "L Win Up", "Left Window Open/Close Up", "win_open_l", "Insert", 82, true, [], "momentary", 50, null, "custom"),
                ["window_left_down"] = new("cabin", "L Win Dn", "Left Window Down", "win_close_l", "Delete", 83, true, [], "momentary", 50, null, "custom"),
                ["window_right_up"] = new("cabin", "R Win Up", "Right Window Up", "win_open_r", "Numpad7", 71, false, [], "momentary", 50, null, "custom"),
                ["window_right_down"] = new("cabin", "R Win Dn", "Right Window Down", "win_close_r", "Numpad1", 79, false, [], "momentary", 50, null, "custom"),
                ["susp_front_up"] = new("cabin", "Front Susp +", "Raise Front Suspension", "susp_f_up", "Numpad8", 72, false, [], "momentary", 50, null, "custom"),
                ["susp_front_down"] = new("cabin", "Front Susp -", "Lower Front Suspension", "susp_f_down", "Numpad2", 80, false, [], "momentary", 50, null, "custom"),
                ["susp_rear_up"] = new("cabin", "Rear Susp +", "Raise Rear Suspension", "susp_r_up", "Numpad9", 73, false, [], "momentary", 50, null, "custom"),
                ["susp_rear_down"] = new("cabin", "Rear Susp -", "Lower Rear Suspension", "susp_r_down", "Numpad3", 81, false, [], "momentary", 50, null, "custom"),
                ["susp_reset"] = new("cabin", "Susp Reset", "Reset Suspension Height", "susp_reset", "Numpad0", 82, false, [], "tap", 50, null, "custom"),
                ["dashboard_mode"] = new("cabin", "Dash Mode", "Dashboard Display Mode", "dashmap", "I", 23, false, [], "tap"),
                ["dashboard_map_zoom"] = new("cabin", "Dash Zoom", "Dashboard Map Zoom", "dashzoom", "NumpadDot", 83, false, [], "tap", 50, null, "custom"),
                ["interact"] = new("cabin", "Interact / OK", "Activate / Confirm", "activate", "Enter", 28, false, [], "tap"),
                ["mirrors_toggle"] = new("hud", "Mirrors", "Show / Hide Mirrors", "mirrors", "F2", 60, false, [], "tap"),
                ["advisor_mode"] = new("hud", "Advisor", "Route Advisor Mode", "advisor", "F3", 61, false, [], "tap"),
                ["light_mirror_adjust"] = new("hud", "Cab Adjust", "Lights / Seat / Mirror Adjust", "advpage0", "F4", 62, false, [], "tap"),
                ["advisor_nav"] = new("hud", "RA Nav", "Route Advisor Navigation / Mouse", "advpage1", "F5", 63, false, [], "tap"),
                ["advisor_job"] = new("hud", "RA Job", "Route Advisor Job Info", "advpage2", "F6", 64, false, [], "tap"),
                ["advisor_diag"] = new("hud", "RA Diag/Tow", "Route Advisor Assistance / Diagnostics", "advpage3", "F7", 65, false, [], "tap"),
                ["advisor_info"] = new("hud", "RA Info", "Route Advisor Info", "advpage4", "F8", 66, false, [], "tap"),
                ["world_map"] = new("hud", "World Map", "World Map", "map", "M", 50, false, [], "tap"),
                ["garage_manager"] = new("hud", "Garage", "Garage Manager", "garage", "G", 34, false, [], "tap", 50, null, "custom"),
                ["radio"] = new("hud", "Radio", "Radio Player", "radio", "R", 19, false, [], "tap"),
                ["cam_interior"] = new("cameras", "1 Interior", "Interior Camera", "cam1", "1", 2, false, [], "tap"),
                ["cam_chase"] = new("cameras", "2 Chase", "Chasing Camera", "cam2", "2", 3, false, [], "tap"),
                ["cam_top"] = new("cameras", "3 Top", "Top Camera", "cam3", "3", 4, false, [], "tap"),
                ["cam_wheel"] = new("cameras", "7 Wheel", "Wheel Camera", "cam7", "7", 8, false, [], "tap"),
                ["cam_exterior_cycle"] = new("cameras", "Cam Cycle", "Next Camera", "camcycle", "8", 9, false, [], "tap"),
                ["look_left"] = new("cameras", "Look Left", "Look Left", "lookleft", "Numpad4", 75, false, [], "momentary", 50, null, "custom"),
                ["look_right"] = new("cameras", "Look Right", "Look Right", "lookright", "Numpad6", 77, false, [], "momentary", 50, null, "custom")
            }
        };
        return new Ets2Keymap(file);
    }

    public bool TryGet(string actionId, out KeyBindingEntry entry) => Actions.TryGetValue(actionId, out entry!);
}

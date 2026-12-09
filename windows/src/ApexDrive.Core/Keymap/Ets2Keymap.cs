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
    public IReadOnlyDictionary<string, KeyBindingEntry> Actions { get; }
    public string ProcessName { get; }

    public Ets2Keymap(Ets2KeymapFile file)
    {
        ProcessName = string.IsNullOrWhiteSpace(file.ProcessName) ? "eurotrucks2" : file.ProcessName;
        Actions = new Dictionary<string, KeyBindingEntry>(file.Actions, StringComparer.Ordinal);
    }

    public static Ets2Keymap LoadFromFile(string path)
    {
        string json = File.ReadAllText(path);
        var file = JsonSerializer.Deserialize<Ets2KeymapFile>(json)
            ?? throw new InvalidDataException("Empty ets2-keymap.json");
        return new Ets2Keymap(file);
    }

    public static Ets2Keymap LoadFromRepoOrDefault(string? explicitPath = null)
    {
        if (!string.IsNullOrWhiteSpace(explicitPath) && File.Exists(explicitPath))
        {
            return LoadFromFile(explicitPath);
        }

        string[] candidates =
        [
            Path.Combine(AppContext.BaseDirectory, "ets2-keymap.json"),
            Path.Combine(AppContext.BaseDirectory, "shared", "ets2-keymap.json"),
            Path.GetFullPath(Path.Combine(AppContext.BaseDirectory, "..", "..", "..", "..", "..", "shared", "ets2-keymap.json"))
        ];

        foreach (string c in candidates)
        {
            if (File.Exists(c))
            {
                return LoadFromFile(c);
            }
        }

        return CreateFallback();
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
                ["engine_brake_up"] = new("engine", "Engine Brake +", "Engine Brake Increase", "motorbrakeup", "NumPlus", 78, false, [], "tap"),
                ["engine_brake_down"] = new("engine", "Engine Brake -", "Engine Brake Decrease", "motorbrakedown", "NumMinus", 74, false, [], "tap"),
                ["retarder_up"] = new("engine", "Retarder +", "Retarder Increase", "retarderup", ";", 39, false, [], "tap"),
                ["retarder_down"] = new("engine", "Retarder -", "Retarder Decrease", "retarderdown", "'", 40, false, [], "tap"),
                ["diff_lock"] = new("engine", "Diff Lock", "Differential Lock", "difflock", "V", 47, false, [], "toggle", 50, "differentialLock"),
                ["truck_axle_lift"] = new("engine", "Truck Axle", "Lift Truck Axle", "liftaxle", "U", 22, false, [], "toggle", 50, "liftAxle"),
                ["trailer_axle_lift"] = new("engine", "Trailer Axle", "Lift Trailer Axle", "trailer_liftaxle", "Y", 21, false, [], "toggle", 50, "trailerLiftAxle"),
                ["gear_shift_up"] = new("engine", "Shift Up", "Shift Up", "gearup", "LShift", 42, false, [], "tap"),
                ["gear_shift_down"] = new("engine", "Shift Down", "Shift Down", "geardown", "LCtrl", 29, false, [], "tap"),
                ["light_mode"] = new("lights", "Light Mode", "Light Modes", "light", "L", 38, false, [], "tap"),
                ["high_beam"] = new("lights", "High Beam", "High Beam", "hblight", "K", 37, false, [], "toggle", 50, "lightsBeamHigh"),
                ["hazard"] = new("lights", "Hazard", "Hazard Warning", "warning", "F", 33, false, [], "toggle", 50, "lightsHazard"),
                ["beacon"] = new("lights", "Beacon", "Warning Beacon", "beacon", "O", 24, false, [], "toggle", 50, "lightsBeacon"),
                ["light_horn"] = new("lights", "Light Horn", "Light Horn", "lighthorn", "J", 36, false, [], "momentary"),
                ["air_horn"] = new("lights", "Air Horn", "Air Horn", "airhorn", "N", 49, false, [], "momentary"),
                ["horn"] = new("lights", "Horn", "Horn", "horn", "H", 35, false, [], "momentary"),
                ["wipers"] = new("lights", "Wipers", "Wipers", "wipers", "P", 25, false, [], "tap"),
                ["blinker_left"] = new("lights", "Left Blinker", "Left-Turn Indicator", "lblinker", "[", 26, false, [], "toggle", 50, "blinkerLeftOn"),
                ["blinker_right"] = new("lights", "Right Blinker", "Right-Turn Indicator", "rblinker", "]", 27, false, [], "toggle", 50, "blinkerRightOn"),
                ["cruise_toggle"] = new("cruise", "Cruise", "Cruise Control", "cruisectrl", "C", 46, false, [], "toggle", 50, "cruiseControlOn"),
                ["cruise_speed_up"] = new("cruise", "Cruise +", "Cruise Control Speed Increase", "cruisectrlinc", "PageUp", 73, true, [], "tap"),
                ["cruise_speed_down"] = new("cruise", "Cruise -", "Cruise Control Speed Decrease", "cruisectrldec", "PageDown", 81, true, [], "tap"),
                ["cruise_resume"] = new("cruise", "CC Resume", "Cruise Control Resume", "cruisectrlres", "Home", 71, true, [], "tap"),
                ["cruise_adaptive_dist"] = new("cruise", "ACC Dist", "Adaptive Cruise Distance", "accdist", "End", 79, true, [], "tap"),
                ["mirrors_toggle"] = new("advisor", "Mirrors", "F2 Mirrors", "f2", "F2", 60, false, [], "tap"),
                ["advisor_mode"] = new("advisor", "Advisor", "Route Advisor Mode", "f3", "F3", 61, false, [], "tap"),
                ["world_map"] = new("advisor", "World Map", "World Map", "worldmap", "M", 50, false, [], "tap"),
                ["trailer_attach"] = new("cabin", "Trailer Detach", "Attach / Detach Trailer", "attach", "T", 20, false, [], "confirm_required"),
                ["dashboard_mode"] = new("cabin", "Dash Mode", "Dashboard Mode", "dashmap", "I", 23, false, [], "tap"),
                ["interact"] = new("cabin", "Interact / OK", "Activate / Confirm", "activate", "Enter", 28, false, [], "tap"),
                ["cam_interior"] = new("cameras", "1 Interior", "Interior Camera", "cam1", "1", 2, false, [], "tap")
            }
        };
        return new Ets2Keymap(file);
    }

    public bool TryGet(string actionId, out KeyBindingEntry entry) => Actions.TryGetValue(actionId, out entry!);
}

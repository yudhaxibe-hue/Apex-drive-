using System.Text.Json;
using System.Text.Json.Serialization;

namespace ApexDrive.Core.Profiles;

public sealed record GameProfile(
    [property: JsonPropertyName("schemaVersion")] int SchemaVersion,
    [property: JsonPropertyName("profileId")] string ProfileId,
    [property: JsonPropertyName("displayName")] string DisplayName,
    [property: JsonPropertyName("processName")] string ProcessName,
    [property: JsonPropertyName("inputMode")] string InputMode, // "virtualGamepad" | "keyboardMouse"
    [property: JsonPropertyName("enableButtonBox")] bool EnableButtonBox,
    [property: JsonPropertyName("enablePwmFallback")] bool EnablePwmFallback
);

/// <summary>
/// Fail-closed profile store matching Windows foreground process names (strictly eurotrucks2 for ETS2).
/// Generic WASD/Space profiles are never inherited by ETS2.
/// </summary>
public sealed class ProfileStore
{
    public const int CurrentSchemaVersion = 1;

    public IReadOnlyList<GameProfile> Profiles { get; }
    public string? StoreFailureReason { get; }

    public ProfileStore(string? jsonPath = null)
    {
        if (!string.IsNullOrWhiteSpace(jsonPath) && File.Exists(jsonPath))
        {
            try
            {
                string raw = File.ReadAllText(jsonPath);
                var parsed = JsonSerializer.Deserialize<List<GameProfile>>(raw);
                if (parsed is null || parsed.Count == 0)
                {
                    StoreFailureReason = "Profile file contained zero profiles.";
                    Profiles = [];
                    return;
                }

                foreach (var p in parsed)
                {
                    if (p.SchemaVersion != CurrentSchemaVersion || string.IsNullOrWhiteSpace(p.ProfileId))
                    {
                        StoreFailureReason = $"Unsupported or invalid profile '{p.DisplayName}'.";
                        Profiles = [];
                        return;
                    }
                }
                Profiles = parsed;
                return;
            }
            catch (Exception ex)
            {
                StoreFailureReason = $"Corrupt profiles store: {ex.Message}";
                Profiles = [];
                return;
            }
        }

        Profiles = BuiltInDefaults();
    }

    public static IReadOnlyList<GameProfile> BuiltInDefaults() =>
    [
        new GameProfile(
            SchemaVersion: 1,
            ProfileId: "ets2-win64-gamepad-buttonbox",
            DisplayName: "Euro Truck Simulator 2 (Analog Gamepad + Button Box)",
            ProcessName: "eurotrucks2",
            InputMode: "virtualGamepad",
            EnableButtonBox: true,
            EnablePwmFallback: true
        ),
        new GameProfile(
            SchemaVersion: 1,
            ProfileId: "ats-win64-gamepad-buttonbox",
            DisplayName: "American Truck Simulator (Analog Gamepad + Button Box)",
            ProcessName: "amtrucks",
            InputMode: "virtualGamepad",
            EnableButtonBox: true,
            EnablePwmFallback: true
        ),
        new GameProfile(
            SchemaVersion: 1,
            ProfileId: "apex-notepad-test",
            DisplayName: "Notepad (Keystroke Verification Target)",
            ProcessName: "notepad",
            InputMode: "keyboardMouse",
            EnableButtonBox: true,
            EnablePwmFallback: false
        )
    ];

    public GameProfile? MatchProcess(string? processName)
    {
        if (string.IsNullOrWhiteSpace(processName)) return null;
        string normalized = Path.GetFileNameWithoutExtension(processName.Trim());
        return Profiles.FirstOrDefault(p =>
            string.Equals(p.ProcessName, normalized, StringComparison.OrdinalIgnoreCase));
    }
}

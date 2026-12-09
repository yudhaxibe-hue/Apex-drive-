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
    [property: JsonPropertyName("enablePwmFallback")] bool EnablePwmFallback,
    [property: JsonPropertyName("additionalProcessNames")] IReadOnlyList<string>? AdditionalProcessNames = null,
    [property: JsonPropertyName("windowTitleKeywords")] IReadOnlyList<string>? WindowTitleKeywords = null,
    [property: JsonPropertyName("gameKind")] string GameKind = "generic"
);

/// <summary>
/// Fail-closed profile store matching Windows foreground process names and explicit game window titles.
/// ETS2 strictly matches eurotrucks2; generic WASD/Space profiles are never inherited by ETS2.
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
            EnablePwmFallback: true,
            GameKind: "ets2"
        ),
        new GameProfile(
            SchemaVersion: 1,
            ProfileId: "ats-win64-gamepad-buttonbox",
            DisplayName: "American Truck Simulator (Analog Gamepad + Button Box)",
            ProcessName: "amtrucks",
            InputMode: "virtualGamepad",
            EnableButtonBox: true,
            EnablePwmFallback: true,
            GameKind: "ats"
        ),
        new GameProfile(
            SchemaVersion: 1,
            ProfileId: "gtav-win64-driving",
            DisplayName: "Grand Theft Auto V (WASD + Analog/PWM Driving)",
            ProcessName: "GTA5",
            InputMode: "virtualGamepad",
            EnableButtonBox: false,
            EnablePwmFallback: true,
            AdditionalProcessNames: ["PlayGTAV", "GTAVLauncher"],
            WindowTitleKeywords: ["Grand Theft Auto V", "GTA V"],
            GameKind: "gtav"
        ),
        new GameProfile(
            SchemaVersion: 1,
            ProfileId: "apex-notepad-test",
            DisplayName: "Notepad (Keystroke Verification Target)",
            ProcessName: "notepad",
            InputMode: "keyboardMouse",
            EnableButtonBox: true,
            EnablePwmFallback: false,
            GameKind: "generic"
        )
    ];

    public GameProfile? MatchProcess(string? processName) => MatchForeground(processName, null);

    public GameProfile? MatchForeground(string? processName, string? windowTitle)
    {
        string normalized = string.IsNullOrWhiteSpace(processName)
            ? ""
            : Path.GetFileNameWithoutExtension(processName.Trim());

        if (!string.IsNullOrEmpty(normalized))
        {
            var byProcess = Profiles.FirstOrDefault(p => MatchesProcessName(p, normalized));
            if (byProcess is not null)
            {
                return byProcess;
            }
        }

        if (!string.IsNullOrWhiteSpace(windowTitle))
        {
            return Profiles.FirstOrDefault(p =>
                p.WindowTitleKeywords is not null &&
                p.WindowTitleKeywords.Any(kw =>
                    !string.IsNullOrWhiteSpace(kw) &&
                    windowTitle.Contains(kw, StringComparison.OrdinalIgnoreCase)));
        }

        return null;
    }

    public GameProfile? GetByGameKind(string gameKind) =>
        Profiles.FirstOrDefault(p => string.Equals(p.GameKind, gameKind, StringComparison.OrdinalIgnoreCase));

    private static bool MatchesProcessName(GameProfile profile, string normalizedProcessName)
    {
        if (string.Equals(profile.ProcessName, normalizedProcessName, StringComparison.OrdinalIgnoreCase))
        {
            return true;
        }

        if (profile.AdditionalProcessNames is null)
        {
            return false;
        }

        return profile.AdditionalProcessNames.Any(extra =>
            string.Equals(Path.GetFileNameWithoutExtension(extra.Trim()), normalizedProcessName, StringComparison.OrdinalIgnoreCase));
    }
}

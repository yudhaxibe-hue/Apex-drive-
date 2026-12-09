using System.IO;
using System.IO.Compression;
using System.Net.Http;
using System.Text.RegularExpressions;
using Microsoft.Win32;

namespace ApexDrive.Windows.Telemetry;

public sealed record Ets2PluginStatus(
    bool GameFound,
    bool IsInstalled,
    string? PluginsDirectory,
    string? InstalledDllPath,
    string Summary
);

/// <summary>
/// Detects Euro Truck Simulator 2 Steam installation via Registry + libraryfolders.vdf
/// and installs RenCloud scs-telemetry.dll into bin\win_x64\plugins\.
/// </summary>
public static partial class Ets2PluginInstaller
{
    private const string RenCloudReleaseZipUrl =
        "https://github.com/RenCloud/scs-sdk-plugin/releases/download/V.1.12.1/release_v_1_12_1.zip";

    [GeneratedRegex(@"""path""\s+""([^""]+)""", RegexOptions.Compiled)]
    private static partial Regex LibraryPathRegex();

    public static Ets2PluginStatus DetectStatus()
    {
        foreach (string gameRoot in FindEts2InstallDirectories())
        {
            string win64Dir = Path.Combine(gameRoot, "bin", "win_x64");
            if (!Directory.Exists(win64Dir)) continue;

            string pluginsDir = Path.Combine(win64Dir, "plugins");
            string dllPath = Path.Combine(pluginsDir, "scs-telemetry.dll");
            if (File.Exists(dllPath))
            {
                return new Ets2PluginStatus(
                    GameFound: true,
                    IsInstalled: true,
                    PluginsDirectory: pluginsDir,
                    InstalledDllPath: dllPath,
                    Summary: $"Installed: {dllPath}"
                );
            }

            return new Ets2PluginStatus(
                GameFound: true,
                IsInstalled: false,
                PluginsDirectory: pluginsDir,
                InstalledDllPath: null,
                Summary: $"Missing scs-telemetry.dll in {pluginsDir}"
            );
        }

        return new Ets2PluginStatus(
            GameFound: false,
            IsInstalled: false,
            PluginsDirectory: null,
            InstalledDllPath: null,
            Summary: "ETS2 Steam folder not found (install scs-telemetry.dll manually into bin\\win_x64\\plugins)"
        );
    }

    public static async Task<(bool Success, string Message)> InstallPluginAsync(CancellationToken ct = default)
    {
        var status = DetectStatus();
        if (!status.GameFound || string.IsNullOrWhiteSpace(status.PluginsDirectory))
        {
            return (false, "Could not locate Euro Truck Simulator 2 (bin\\win_x64). Start ETS2 once via Steam or copy scs-telemetry.dll manually.");
        }

        try
        {
            Directory.CreateDirectory(status.PluginsDirectory);
            string destPath = Path.Combine(status.PluginsDirectory, "scs-telemetry.dll");

            // 1. Check bundled DLL shipped with ApexDrive installer/portable zip
            string[] bundledCandidates =
            [
                Path.Combine(AppContext.BaseDirectory, "plugins", "scs-telemetry.dll"),
                Path.Combine(AppContext.BaseDirectory, "scs-telemetry.dll")
            ];
            string? bundled = bundledCandidates.FirstOrDefault(File.Exists);
            if (bundled is not null)
            {
                File.Copy(bundled, destPath, overwrite: true);
                return (true, $"Installed bundled scs-telemetry.dll to {destPath}. Restart ETS2 to activate telemetry.");
            }

            // 2. Fallback: download official RenCloud release archive and extract Win64 scs-telemetry.dll
            using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(25) };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("ApexDrive-Windows/2.3.0");
            using var zipStream = await http.GetStreamAsync(RenCloudReleaseZipUrl, ct).ConfigureAwait(false);
            using var archive = new ZipArchive(zipStream, ZipArchiveMode.Read);
            var win64Entry = archive.Entries.FirstOrDefault(e =>
                e.FullName.EndsWith("Win64/scs-telemetry.dll", StringComparison.OrdinalIgnoreCase) ||
                e.FullName.EndsWith("Win64\\scs-telemetry.dll", StringComparison.OrdinalIgnoreCase));
            if (win64Entry is null || win64Entry.Length < 4096)
            {
                return (false, "Win64 scs-telemetry.dll was not found in official RenCloud release archive.");
            }
            await using var entryStream = win64Entry.Open();
            await using var fileStream = File.Create(destPath);
            await entryStream.CopyToAsync(fileStream, ct).ConfigureAwait(false);
            return (true, $"Downloaded & installed Win64 scs-telemetry.dll to {destPath}. Restart ETS2 to activate live SDK telemetry.");
        }
        catch (Exception ex)
        {
            return (false, $"Failed to install scs-telemetry.dll: {ex.Message}");
        }
    }

    public static IReadOnlyList<string> FindEts2InstallDirectories()
    {
        var steamLibs = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(@"Software\Valve\Steam");
            if (key?.GetValue("SteamPath") is string steamPath && !string.IsNullOrWhiteSpace(steamPath))
            {
                string normalized = steamPath.Replace('/', '\\');
                steamLibs.Add(normalized);

                string vdf = Path.Combine(normalized, "steamapps", "libraryfolders.vdf");
                if (File.Exists(vdf))
                {
                    string raw = File.ReadAllText(vdf);
                    foreach (Match m in LibraryPathRegex().Matches(raw))
                    {
                        string lib = m.Groups[1].Value.Replace(@"\\", @"\").Replace('/', '\\');
                        if (!string.IsNullOrWhiteSpace(lib))
                        {
                            steamLibs.Add(lib);
                        }
                    }
                }
            }
        }
        catch { }

        // Standard fallback Steam locations
        steamLibs.Add(@"C:\Program Files (x86)\Steam");
        steamLibs.Add(@"C:\Program Files\Steam");
        steamLibs.Add(@"D:\SteamLibrary");
        steamLibs.Add(@"E:\SteamLibrary");

        var results = new List<string>();
        foreach (string lib in steamLibs)
        {
            string ets2 = Path.Combine(lib, "steamapps", "common", "Euro Truck Simulator 2");
            if (Directory.Exists(ets2))
            {
                results.Add(ets2);
            }
        }
        return results;
    }
}

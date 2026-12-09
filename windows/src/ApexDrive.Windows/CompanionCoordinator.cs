using System.IO;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text.Json;
using ApexDrive.Core.Keymap;
using ApexDrive.Core.Profiles;
using ApexDrive.Core.Protocol;
using ApexDrive.Core.Session;
using ApexDrive.Core.Telemetry;
using ApexDrive.Windows.Input;
using ApexDrive.Windows.Telemetry;
using ApexDrive.Windows.Transport;

namespace ApexDrive.Windows;

public sealed class CompanionStateView
{
    public string ActiveMode { get; init; } = "Starting";
    public string ForegroundProcess { get; init; } = "";
    public string MatchedProfile { get; init; } = "None";
    public string ElevationWarning { get; init; } = "";
    public string TelemetryStatus { get; init; } = "Waiting";
    public string AdapterStatus { get; init; } = "";
    public string PhoneIp { get; init; } = "Not connected";
    public double PacketRateHz { get; init; }
    public float Steering { get; init; }
    public float Accelerator { get; init; }
    public float Brake { get; init; }
    public float SpeedKmh { get; init; }
    public string GearLabel { get; init; } = "N";
    public int TelemetryClients { get; init; }
}

public sealed class CompanionCoordinator : IDisposable
{
    private readonly SessionManager _session = new(TimeSpan.FromMilliseconds(200), TimeSpan.FromMilliseconds(1500));
    private readonly ProfileStore _profileStore = new();
    private readonly Ets2Keymap _keymap = Ets2Keymap.LoadFromRepoOrDefault();
    private readonly SendInputInjector _scanInjector = new();
    private readonly ButtonBoxController _buttonBox;
    private readonly IAnalogDrivingAdapter _analogAdapter;
    private readonly RenCloudSharedMemoryReader _renCloudReader = new();
    private readonly FunbitRelayReader _funbitRelay = new();
    private readonly FakeEts2Simulator _simulator = new();
    private readonly DeltaTelemetryEncoder _deltaEncoder = new(snapshotIntervalFrames: 30);
    private readonly UdpApexReceiver _udp = new(53535);
    private readonly UdpDiscoveryResponder _discovery;
    private readonly WebSocketServerHost _wsHost;

    private readonly Timer _telemetryTimer;
    private readonly Timer _foregroundTimer;
    private volatile bool _isEmergencyDisabled;
    private volatile bool _useSimulator;
    private volatile bool _forceSnapshotNext;
    private volatile string _profileOverride = "auto";
    private ForegroundProcessInfo _foreground = new("", 0, false, false);
    private Ets2TelemetrySnapshot _latestTelemetry = new();
    private ControllerPacket? _latestDrivingPacket;

    public event Action<CompanionStateView>? StateUpdated;
    public event Action<string>? LogAdded;

    public bool UseSimulator
    {
        get => _useSimulator;
        set
        {
            _useSimulator = value;
            _forceSnapshotNext = true;
            LogAdded?.Invoke($"Telemetry source switched to: {(value ? "Fake-ETS2 Simulator" : "Live RenCloud/Funbit")}");
        }
    }

    public string ProfileOverride
    {
        get => _profileOverride;
        set
        {
            string normalized = string.IsNullOrWhiteSpace(value) ? "auto" : value.Trim().ToLowerInvariant();
            if (_profileOverride == normalized) return;
            _profileOverride = normalized;
            ReleaseAll($"Profile mode switched to {normalized}");
            LogAdded?.Invoke($"Active profile mode: {normalized}");
            PublishView();
        }
    }

    public GameProfile? ResolveActiveProfile() => _profileOverride switch
    {
        "ets2" => _profileStore.GetByGameKind("ets2"),
        "gtav" => _profileStore.GetByGameKind("gtav"),
        _ => _profileStore.MatchForeground(_foreground.ProcessName, _foreground.WindowTitle)
    };

    public bool IsEmergencyDisabled => _isEmergencyDisabled;

    public CompanionCoordinator()
    {
        _buttonBox = new ButtonBoxController(_keymap, _scanInjector);
        _scanInjector.KeyEventLogged += msg => LogAdded?.Invoke(msg);

        var vigem = new ViGEmGamepadAdapter();
        _analogAdapter = vigem.IsAvailable ? vigem : new PwmKeyboardFallbackAdapter(_scanInjector);

        string webDist = ResolveWebDistPath();
        _wsHost = new WebSocketServerHost(webDist);
        _discovery = new UdpDiscoveryResponder(DiscoverLocalLanAddresses);

        _udp.PacketReceived += OnUdpDrivingPacket;
        _wsHost.BinaryDrivingMessageReceived += OnWsDrivingPacket;
        _wsHost.TelemetryButtonMessageReceived += OnWsButtonBoxMessage;
        _wsHost.TelemetryClientConnected += () => _forceSnapshotNext = true;

        _session.DrivingWatchdogExpired += reason =>
        {
            _analogAdapter.Neutralize();
            _buttonBox.ReleaseAllHeld(reason);
            LogAdded?.Invoke($"WATCHDOG: {reason}");
        };

        _session.ButtonBoxWatchdogExpired += reason =>
        {
            _buttonBox.ReleaseAllHeld(reason);
            LogAdded?.Invoke($"BUTTON WATCHDOG: {reason}");
        };

        _telemetryTimer = new Timer(_ => _ = BroadcastTelemetryTickAsync(), null, 33, 33);
        _foregroundTimer = new Timer(_ => RefreshForeground(), null, 150, 150);
    }

    public void Start()
    {
        _renCloudReader.Start();
        _udp.Start();
        _discovery.Start();
        _wsHost.Start();
        LogAdded?.Invoke($"Listening UDP :53535, Discovery :53538, WS :53536 (APEX), WS :53537 (Telemetry/ButtonBox), HTTP :5173");
        LogAdded?.Invoke($"Analog adapter: {_analogAdapter.DisplayName} — {_analogAdapter.StatusDetail}");
    }

    public void ToggleEmergencyDisable()
    {
        _isEmergencyDisabled = !_isEmergencyDisabled;
        if (_isEmergencyDisabled)
        {
            ReleaseAll("Emergency Disable toggled by user");
        }
        else
        {
            LogAdded?.Invoke("Emergency Disable cleared.");
        }
        PublishView();
    }

    public void ReleaseAll(string reason)
    {
        _analogAdapter.Neutralize();
        _buttonBox.ReleaseAllHeld(reason);
        LogAdded?.Invoke($"RELEASE ALL: {reason}");
    }

    public void ResetSession()
    {
        _session.ResetSession();
        ReleaseAll("Session reset");
    }

    public static string[] DiscoverLocalLanAddresses()
    {
        var list = new List<string>();
        foreach (var ni in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (ni.OperationalStatus != OperationalStatus.Up) continue;
            if (ni.NetworkInterfaceType == NetworkInterfaceType.Loopback) continue;
            foreach (var addr in ni.GetIPProperties().UnicastAddresses)
            {
                if (addr.Address.AddressFamily == AddressFamily.InterNetwork && !IPAddress.IsLoopback(addr.Address))
                {
                    list.Add(addr.Address.ToString());
                }
            }
        }
        return list.Count > 0 ? list.ToArray() : ["127.0.0.1"];
    }

    private void OnUdpDrivingPacket(byte[] data, IPEndPoint ep, Func<byte[], Task> reply)
    {
        HandleDrivingBytes(data, ep.Address.ToString(), reply);
    }

    private void OnWsDrivingPacket(byte[] data, string remoteIp, Func<byte[], Task> reply)
    {
        HandleDrivingBytes(data, remoteIp, reply);
    }

    private void HandleDrivingBytes(byte[] data, string remoteIp, Func<byte[], Task> reply)
    {
        if (!_session.TryProcessDrivingPacket(data, remoteIp, DateTimeOffset.UtcNow, out var packet) || packet is null)
        {
            return;
        }

        _latestDrivingPacket = packet;
        _ = reply(ApexPacketCodec.EncodeAck(packet.TimestampMs));

        if (_isEmergencyDisabled || !packet.IsAppActive || _profileStore.StoreFailureReason is not null)
        {
            _analogAdapter.Neutralize();
            return;
        }

        var profile = ResolveActiveProfile();
        if (profile is null || _foreground.HasUipiBlockedElevationMismatch)
        {
            _analogAdapter.Neutralize();
            return;
        }

        _analogAdapter.ApplyAnalog(packet.Steering, packet.Accelerator, packet.Brake);
        if (string.Equals(profile.GameKind, "gtav", StringComparison.OrdinalIgnoreCase))
        {
            _buttonBox.ApplyGtaVDrivingDiscreteControls(packet);
        }
        else
        {
            _buttonBox.ApplyDrivingDiscreteControls(packet, _latestTelemetry);
        }
    }

    private void OnWsButtonBoxMessage(string json, string remoteIp, Func<string, Task> reply)
    {
        ButtonEventMessage evt;
        try
        {
            evt = ButtonBoxProtocol.ParseAndVerify(json);
        }
        catch (Exception ex)
        {
            LogAdded?.Invoke($"Rejected :53537 packet from {remoteIp}: {ex.Message}");
            _ = reply(ButtonBoxProtocol.SerializeAck(0, 0, "", "invalid", ex.Message));
            return;
        }

        var sessionStatus = _session.ValidateButtonEvent(evt.SessionId, evt.Sequence, DateTimeOffset.UtcNow);
        if (sessionStatus == ButtonValidationStatus.WrongSession)
        {
            _ = reply(ButtonBoxProtocol.SerializeAck(evt.SessionId, evt.Sequence, evt.ButtonId, "ignored", "Session owned by another client"));
            return;
        }
        if (sessionStatus == ButtonValidationStatus.Duplicate)
        {
            _ = reply(ButtonBoxProtocol.SerializeAck(evt.SessionId, evt.Sequence, evt.ButtonId, "duplicate", "Idempotent seq drop"));
            return;
        }

        // Emergency key release MUST bypass foreground focus & UIPI checks so held keys can never remain stuck
        if (evt.Type == "release_all")
        {
            _buttonBox.ReleaseAllHeld("Client requested release_all");
            _ = reply(ButtonBoxProtocol.SerializeAck(evt.SessionId, evt.Sequence, evt.ButtonId, "ok", "Released all held keys"));
            return;
        }

        if (_isEmergencyDisabled)
        {
            _ = reply(ButtonBoxProtocol.SerializeAck(evt.SessionId, evt.Sequence, evt.ButtonId, "blocked", "Emergency disabled"));
            return;
        }

        var profile = ResolveActiveProfile();
        if (profile is null || !profile.EnableButtonBox)
        {
            _ = reply(ButtonBoxProtocol.SerializeAck(evt.SessionId, evt.Sequence, evt.ButtonId, "blocked", $"Target '{_foreground.ProcessName}' not focused/configured"));
            return;
        }

        if (_foreground.HasUipiBlockedElevationMismatch)
        {
            _ = reply(ButtonBoxProtocol.SerializeAck(evt.SessionId, evt.Sequence, evt.ButtonId, "blocked", "UIPI: ETS2 is elevated; run ApexDrive as Administrator"));
            return;
        }

        var exec = _buttonBox.ExecuteButtonEvent(evt, _latestTelemetry, DateTimeOffset.UtcNow);
        _ = reply(ButtonBoxProtocol.SerializeAck(evt.SessionId, evt.Sequence, evt.ButtonId, exec.Status, exec.Reason));
    }

    private async Task BroadcastTelemetryTickAsync()
    {
        Ets2TelemetrySnapshot snap;
        if (_useSimulator)
        {
            snap = _simulator.Step(0.033);
        }
        else if (_renCloudReader.IsConnected && _renCloudReader.LatestSnapshot.SdkActive)
        {
            snap = _renCloudReader.LatestSnapshot;
        }
        else
        {
            var funbit = await _funbitRelay.PollOnceAsync().ConfigureAwait(false);
            snap = funbit ?? _renCloudReader.LatestSnapshot;
        }

        _latestTelemetry = snap;
        var envelope = _deltaEncoder.EncodeNext(snap, forceSnapshot: _forceSnapshotNext);
        _forceSnapshotNext = false;

        if (envelope.Data.Count > 0 || envelope.Mode == "snapshot")
        {
            string json = JsonSerializer.Serialize(envelope);
            await _wsHost.BroadcastTelemetryJsonAsync(json).ConfigureAwait(false);
        }
        PublishView();
    }

    private void RefreshForeground()
    {
        var next = ForegroundWindowWatcher.GetForegroundProcess();
        bool changed = next.ProcessName != _foreground.ProcessName || next.WindowTitle != _foreground.WindowTitle;
        _foreground = next;
        if (changed && ResolveActiveProfile() is null)
        {
            _analogAdapter.Neutralize();
            _buttonBox.ReleaseAllHeld("Foreground left target game");
        }
    }

    private void PublishView()
    {
        var m = _session.SnapshotMetrics();
        var profile = ResolveActiveProfile();
        string fgProc = string.IsNullOrWhiteSpace(_foreground.ProcessName) ? "None" : $"{_foreground.ProcessName}.exe";
        string fgTitle = string.IsNullOrWhiteSpace(_foreground.WindowTitle)
            ? ""
            : (_foreground.WindowTitle.Length > 48 ? _foreground.WindowTitle[..48] + "..." : _foreground.WindowTitle);
        string fgDisplay = string.IsNullOrEmpty(fgTitle) ? fgProc : $"{fgProc} — {fgTitle}";
        string modeLabel = _isEmergencyDisabled
            ? "EMERGENCY DISABLED"
            : (profile is not null ? $"ACTIVE ({profile.GameKind.ToUpperInvariant()})" : "IDLE (Focus ETS2 / GTA V)");

        StateUpdated?.Invoke(new CompanionStateView
        {
            ActiveMode = modeLabel,
            ForegroundProcess = fgDisplay,
            MatchedProfile = profile?.DisplayName ?? "None (Safe Fail-Closed)",
            ElevationWarning = _foreground.HasUipiBlockedElevationMismatch
                ? "WARNING: Target game is elevated (Admin) — restart ApexDrive as Administrator!"
                : "",
            TelemetryStatus = _useSimulator ? "Fake-ETS2 Simulator Active" : _renCloudReader.StatusMessage,
            AdapterStatus = _analogAdapter.StatusDetail,
            PhoneIp = string.IsNullOrWhiteSpace(m.SourceAddress) ? "Not connected" : m.SourceAddress,
            PacketRateHz = m.CurrentPacketRateHz,
            Steering = _latestDrivingPacket?.Steering ?? 0f,
            Accelerator = _latestDrivingPacket?.Accelerator ?? 0f,
            Brake = _latestDrivingPacket?.Brake ?? 0f,
            SpeedKmh = _latestTelemetry.SpeedKmh,
            GearLabel = _latestTelemetry.GearLabel,
            TelemetryClients = _wsHost.TelemetryClientCount
        });
    }

    private static string ResolveWebDistPath()
    {
        string[] candidates =
        [
            Path.Combine(AppContext.BaseDirectory, "web", "dist"),
            Path.GetFullPath(Path.Combine(AppContext.BaseDirectory, "..", "..", "..", "..", "..", "web", "dist"))
        ];
        return candidates.FirstOrDefault(Directory.Exists) ?? candidates[0];
    }

    public string VerifyAndAutoBindControlsSii()
    {
        string docs = Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments);
        var roots = new[]
        {
            Path.Combine(docs, "Euro Truck Simulator 2", "profiles"),
            Path.Combine(docs, "American Truck Simulator", "profiles")
        };
        var files = roots
            .Where(Directory.Exists)
            .SelectMany(r => Directory.GetFiles(r, "controls.sii", SearchOption.AllDirectories))
            .ToList();

        if (files.Count == 0)
        {
            return "No ETS2/ATS controls.sii profiles found under Documents.";
        }

        int totalMatched = 0, totalFixed = 0, totalMismatch = 0;
        foreach (string file in files)
        {
            string raw = File.ReadAllText(file);
            var (patched, updated) = ControlsSiiVerifier.AutoBindUnboundActions(raw, _keymap);
            if (updated > 0)
            {
                File.Copy(file, file + ".apexdrive.bak", overwrite: true);
                File.WriteAllText(file, patched);
                totalFixed += updated;
                raw = patched;
            }
            var report = ControlsSiiVerifier.Verify(raw, _keymap);
            totalMatched += report.MatchedCount;
            totalMismatch += report.MismatchCount + report.MissingMixCount;
        }
        LogAdded?.Invoke($"ETS2 controls.sii checked across {files.Count} profile(s): {totalMatched} matched, {totalFixed} unbound fixed, {totalMismatch} mismatched.");
        return $"Checked {files.Count} profile(s)\nMatched keys: {totalMatched}\nAuto-bound empty slots: {totalFixed}\nMismatched/missing: {totalMismatch}";
    }

    public void Dispose()
    {
        _telemetryTimer.Dispose();
        _foregroundTimer.Dispose();
        _udp.Dispose();
        _discovery.Dispose();
        _wsHost.Dispose();
        _renCloudReader.Dispose();
        _funbitRelay.Dispose();
        _analogAdapter.Dispose();
        _session.Dispose();
    }
}

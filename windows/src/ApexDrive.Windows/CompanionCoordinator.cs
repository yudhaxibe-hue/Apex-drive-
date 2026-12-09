using System.Diagnostics;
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
    public string MatchedProfileId { get; init; } = "";
    public string MatchedGameKind { get; init; } = "";
    public string ProfileOverride { get; init; } = "auto";
    public string TransmissionMode { get; init; } = "simple_auto";
    public string ElevationWarning { get; init; } = "";
    public string TelemetryStatus { get; init; } = "Waiting";
    public string TelemetrySource { get; init; } = "none";
    public bool EstimateTelemetry { get; init; } = true;
    public bool PluginInstalled { get; init; }
    public string PluginStatusSummary { get; init; } = "";
    public string AdapterStatus { get; init; } = "";
    public string PhoneIp { get; init; } = "Not connected";
    public double PacketRateHz { get; init; }
    public ulong TotalPackets { get; init; }
    public ulong DroppedPackets { get; init; }
    public double InterArrivalMs { get; init; }
    public float Steering { get; init; }
    public float Accelerator { get; init; }
    public float Brake { get; init; }
    public float SpeedKmh { get; init; }
    public float Rpm { get; init; }
    public string GearLabel { get; init; } = "N";
    public byte CurrentGearByte { get; init; } = 3;
    public bool HandbrakeEngaged { get; init; }
    public bool HeadlightsOn { get; init; }
    public string TurnIndicator { get; init; } = "Off";
    public bool HornActive { get; init; }
    public int TelemetryClients { get; init; }
    public bool IsReceiverRunning { get; init; }
    public bool IsEmergencyDisabled { get; init; }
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
    private readonly FakeEts2Simulator _estimatedSimulator = new();
    private readonly DeltaTelemetryEncoder _deltaEncoder = new(snapshotIntervalFrames: 30);
    private readonly UdpApexReceiver _udp = new(53535);
    private readonly UdpDiscoveryResponder _discovery;
    private readonly WebSocketServerHost _wsHost;

    private readonly Timer _telemetryTimer;
    private readonly Timer _foregroundTimer;
    private volatile bool _isEmergencyDisabled;
    private volatile bool _isReceiverRunning;
    private volatile bool _useSimulator;
    private volatile bool _estimateTelemetry = true;
    private volatile bool _forceSnapshotNext;
    private volatile string _profileOverride = "auto";
    private string _telemetrySource = "none";
    private Ets2PluginStatus _pluginStatus = Ets2PluginInstaller.DetectStatus();
    private DateTimeOffset _lastFunbitProbeUtc = DateTimeOffset.MinValue;
    private Ets2TelemetrySnapshot? _lastFunbitSnapshot;
    private DateTimeOffset _lastViewPublishedUtc = DateTimeOffset.MinValue;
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

    public bool EstimateTelemetryFromController
    {
        get => _estimateTelemetry;
        set
        {
            _estimateTelemetry = value;
            _forceSnapshotNext = true;
            LogAdded?.Invoke($"Estimated speedometer/RPM: {(value ? "Enabled" : "Disabled")}");
            PublishView(force: true);
        }
    }

    public string TransmissionMode
    {
        get => _buttonBox.TransmissionMode;
        set
        {
            _buttonBox.TransmissionMode = value;
            _forceSnapshotNext = true;
            LogAdded?.Invoke($"Transmission mode switched to: {_buttonBox.TransmissionMode}");
            PublishView(force: true);
        }
    }

    public Ets2Keymap Keymap => _keymap;
    public IReadOnlyList<GameProfile> Profiles => _profileStore.Profiles;
    public bool IsReceiverRunning => _isReceiverRunning;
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
            _simulator.ResetInputs();
            _estimatedSimulator.ResetInputs();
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
        if (_isReceiverRunning) return;
        _renCloudReader.Start();
        _udp.Start();
        _discovery.Start();
        _wsHost.Start();
        _isReceiverRunning = true;
        LogAdded?.Invoke($"Listening UDP :53535, Discovery :53538, WS :53536 (APEX), WS :53537 (Telemetry/ButtonBox), HTTP :5173");
        LogAdded?.Invoke($"Analog adapter: {_analogAdapter.DisplayName} — {_analogAdapter.StatusDetail}");
        PublishView(force: true);
    }

    public void StopReceiver()
    {
        if (!_isReceiverRunning) return;
        ReleaseAll("Receiver stopped by user");
        _simulator.ResetInputs();
        _estimatedSimulator.ResetInputs();
        _udp.Stop();
        _discovery.Stop();
        _wsHost.Stop();
        _renCloudReader.Stop();
        _isReceiverRunning = false;
        LogAdded?.Invoke("Receiver stopped.");
        PublishView(force: true);
    }

    public void ToggleReceiver()
    {
        if (_isReceiverRunning) StopReceiver();
        else Start();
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

        // Feed live phone pedals/gear into simulator & estimated telemetry
        _simulator.UpdateInputs(packet.Accelerator, packet.Brake, packet.IsHandbrakeEngaged, packet.Gear);
        _estimatedSimulator.UpdateInputs(packet.Accelerator, packet.Brake, packet.IsHandbrakeEngaged, packet.Gear);
        _estimatedSimulator.LightsBeamLow = packet.HeadlightsOn;
        _estimatedSimulator.BlinkerLeftActive = packet.TurnIndicatorState == TurnIndicatorState.Left;
        _estimatedSimulator.BlinkerRightActive = packet.TurnIndicatorState == TurnIndicatorState.Right;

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

        if (string.Equals(profile.GameKind, "gtav", StringComparison.OrdinalIgnoreCase))
        {
            _buttonBox.ApplyGtaVDrivingDiscreteControls(packet);
        }
        else
        {
            _buttonBox.ApplyDrivingDiscreteControls(packet, _latestTelemetry);
        }

        var (effSteer, effAccel, effBrake) = _buttonBox.TransformAnalogForTransmission(
            packet.Steering, packet.Accelerator, packet.Brake);
        _analogAdapter.ApplyAnalog(effSteer, effAccel, effBrake);
    }

    private void OnWsButtonBoxMessage(string json, string remoteIp, Func<string, Task> reply)
    {
        WsControlMessage ctrl;
        try
        {
            ctrl = ButtonBoxProtocol.ParseControlMessage(json);
        }
        catch (Exception ex)
        {
            LogAdded?.Invoke($"Rejected :53537 packet from {remoteIp}: {ex.Message}");
            _ = reply(ButtonBoxProtocol.SerializeAck(0, 0, "", "invalid", ex.Message));
            return;
        }

        // 1. Trackpad events (allowed whenever not emergency-disabled & not UIPI-blocked, even on game menus!)
        if (ctrl.Trackpad is { } tp)
        {
            if (_isEmergencyDisabled || _foreground.HasUipiBlockedElevationMismatch)
            {
                return;
            }
            switch (tp.Type)
            {
                case "mouse_move":
                    _scanInjector.MoveMouseRelative(tp.Dx, tp.Dy);
                    break;
                case "mouse_click":
                    _scanInjector.MouseClick(tp.Button, tp.Action);
                    break;
                case "mouse_scroll":
                    _scanInjector.MouseScroll(tp.Dx, tp.Dy);
                    break;
            }
            return;
        }

        // 2. Transmission & Keymap sync commands
        if (ctrl.Type == "set_transmission" && !string.IsNullOrWhiteSpace(ctrl.TransmissionMode))
        {
            TransmissionMode = ctrl.TransmissionMode;
            _ = reply(JsonSerializer.Serialize(new { v = 1, type = "transmission_state", mode = TransmissionMode }));
            return;
        }
        if (ctrl.Type == "keymap_get")
        {
            _ = reply(_keymap.ExportKeymapJson());
            return;
        }
        if (ctrl.Type == "keymap_set" && !string.IsNullOrWhiteSpace(ctrl.ActionId) && !string.IsNullOrWhiteSpace(ctrl.Key))
        {
            ushort sc;
            bool ext;
            if (ctrl.ScanCode is ushort providedSc && providedSc > 0)
            {
                sc = providedSc;
                ext = ctrl.Extended ?? false;
            }
            else if (!Ets2Keymap.TryResolveScanCode(ctrl.Key, out sc, out ext))
            {
                _ = reply(ButtonBoxProtocol.SerializeAck(0, 0, ctrl.ActionId, "invalid", $"Unknown key '{ctrl.Key}'"));
                return;
            }

            bool ok = _keymap.UpdateBinding(ctrl.ActionId, ctrl.Key, sc, ext);
            _ = reply(_keymap.ExportKeymapJson());
            if (ok) LogAdded?.Invoke($"Keymap updated via phone: {ctrl.ActionId} -> {ctrl.Key} (0x{sc:X2})");
            return;
        }
        if (ctrl.Type == "keymap_reset")
        {
            _keymap.ResetToDefaults();
            _ = reply(_keymap.ExportKeymapJson());
            LogAdded?.Invoke("Keymap reset to defaults via phone.");
            return;
        }

        var evt = ctrl.ButtonEvent!;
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

        // Sync direct gear button with simulator/estimated state immediately
        if (evt.ButtonId == "gear_park") { _simulator.SetGear(0); _estimatedSimulator.SetGear(0); }
        else if (evt.ButtonId == "gear_reverse") { _simulator.SetGear(1); _estimatedSimulator.SetGear(1); }
        else if (evt.ButtonId == "gear_neutral") { _simulator.SetGear(2); _estimatedSimulator.SetGear(2); }
        else if (evt.ButtonId == "gear_drive") { _simulator.SetGear(3); _estimatedSimulator.SetGear(3); }

        var profile = ResolveActiveProfile();
        bool isDirectGear = evt.ButtonId is "gear_park" or "gear_reverse" or "gear_neutral" or "gear_drive";
        if (profile is null || (!profile.EnableButtonBox && !isDirectGear))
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
        if (!_isReceiverRunning) return;

        Ets2TelemetrySnapshot snap;
        var activeProfile = ResolveActiveProfile();

        if (_useSimulator)
        {
            _simulator.GameName = activeProfile?.GameKind == "gtav" ? "GTA V" : "ETS2";
            snap = _simulator.Step(0.033);
            _telemetrySource = "sim";
        }
        else if (_renCloudReader.IsConnected && _renCloudReader.LatestSnapshot.SdkActive)
        {
            snap = _renCloudReader.LatestSnapshot;
            _telemetrySource = "sdk";
        }
        else
        {
            // Only probe Funbit HTTP :25555 every 5s in background so 33ms loop never stalls on HTTP timeouts
            var now = DateTimeOffset.UtcNow;
            if ((now - _lastFunbitProbeUtc).TotalSeconds >= 5.0)
            {
                _lastFunbitProbeUtc = now;
                _lastFunbitSnapshot = await _funbitRelay.PollOnceAsync().ConfigureAwait(false);
            }

            if (_lastFunbitSnapshot is { SdkActive: true })
            {
                snap = _lastFunbitSnapshot;
                _telemetrySource = "sdk";
            }
            else if (_estimateTelemetry && activeProfile is not null)
            {
                _estimatedSimulator.GameName = activeProfile.GameKind == "gtav" ? "GTA V" : "ETS2";
                snap = _estimatedSimulator.Step(0.033);
                _telemetrySource = "estimated";
            }
            else
            {
                snap = _renCloudReader.LatestSnapshot;
                _telemetrySource = "none";
            }
        }

        _latestTelemetry = snap;
        var envelope = _deltaEncoder.EncodeNext(snap, forceSnapshot: _forceSnapshotNext);
        _forceSnapshotNext = false;

        if (envelope.Data.Count > 0 || envelope.Mode == "snapshot")
        {
            string json = JsonSerializer.Serialize(new
            {
                v = envelope.Version,
                type = envelope.Type,
                mode = envelope.Mode,
                seq = envelope.Sequence,
                ts = envelope.TimestampMs,
                telemetrySource = _telemetrySource,
                transmissionMode = _buttonBox.TransmissionMode,
                data = envelope.Data
            });
            await _wsHost.BroadcastTelemetryJsonAsync(json).ConfigureAwait(false);
        }
        PublishView(force: false);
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

    public void RefreshPluginStatus()
    {
        _pluginStatus = Ets2PluginInstaller.DetectStatus();
        PublishView(force: true);
    }

    public async Task<(bool Success, string Message)> InstallEts2PluginAsync()
    {
        var res = await Ets2PluginInstaller.InstallPluginAsync().ConfigureAwait(false);
        _pluginStatus = Ets2PluginInstaller.DetectStatus();
        LogAdded?.Invoke(res.Message);
        PublishView(force: true);
        return res;
    }

    public void TestKeyBinding(string actionId)
    {
        if (_keymap.TryGet(actionId, out var binding))
        {
            _scanInjector.Tap(binding.ScanCode, binding.Extended, Math.Max(65, binding.HoldMs), binding.Key);
            LogAdded?.Invoke($"TEST KEY: {binding.Label} -> {binding.Key}");
        }
    }

    public async Task<string> EnableUsbAdbLinkAsync()
    {
        string? adbPath = FindAdbExecutable();
        if (adbPath is null)
        {
            string msg = "adb.exe not found in PATH or %LocalAppData%\\Android\\Sdk\\platform-tools.";
            LogAdded?.Invoke($"USB ADB: {msg}");
            return msg;
        }

        int[] ports = [53536, 53537, 5173];
        var outputs = new List<string>();
        foreach (int port in ports)
        {
            try
            {
                var psi = new ProcessStartInfo(adbPath, $"reverse tcp:{port} tcp:{port}")
                {
                    RedirectStandardOutput = true,
                    RedirectStandardError = true,
                    UseShellExecute = false,
                    CreateNoWindow = true
                };
                using var proc = Process.Start(psi);
                if (proc is not null)
                {
                    await proc.WaitForExitAsync().ConfigureAwait(false);
                    string err = await proc.StandardError.ReadToEndAsync().ConfigureAwait(false);
                    outputs.Add(proc.ExitCode == 0 ? $"tcp:{port} OK" : $"tcp:{port} ERR({err.Trim()})");
                }
            }
            catch (Exception ex)
            {
                outputs.Add($"tcp:{port} EX({ex.Message})");
            }
        }

        string summary = $"USB ADB reverse: {string.Join(", ", outputs)}";
        LogAdded?.Invoke(summary);
        return summary;
    }

    private static string? FindAdbExecutable()
    {
        string localSdk = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "Android", "Sdk", "platform-tools", "adb.exe");
        string[] candidates =
        [
            localSdk,
            @"C:\Program Files (x86)\Android\android-sdk\platform-tools\adb.exe",
            @"C:\platform-tools\adb.exe"
        ];
        foreach (string c in candidates)
        {
            if (File.Exists(c)) return c;
        }

        string? pathEnv = Environment.GetEnvironmentVariable("PATH");
        if (!string.IsNullOrWhiteSpace(pathEnv))
        {
            foreach (string dir in pathEnv.Split(Path.PathSeparator, StringSplitOptions.RemoveEmptyEntries))
            {
                string full = Path.Combine(dir.Trim(), "adb.exe");
                if (File.Exists(full)) return full;
            }
        }
        return null;
    }

    private void PublishView(bool force = true)
    {
        var now = DateTimeOffset.UtcNow;
        if (!force && (now - _lastViewPublishedUtc).TotalMilliseconds < 66)
        {
            return;
        }
        _lastViewPublishedUtc = now;

        var m = _session.SnapshotMetrics();
        var profile = ResolveActiveProfile();
        string fgProc = string.IsNullOrWhiteSpace(_foreground.ProcessName) ? "None" : $"{_foreground.ProcessName}.exe";
        string fgTitle = string.IsNullOrWhiteSpace(_foreground.WindowTitle)
            ? ""
            : (_foreground.WindowTitle.Length > 48 ? _foreground.WindowTitle[..48] + "..." : _foreground.WindowTitle);
        string fgDisplay = string.IsNullOrEmpty(fgTitle) ? fgProc : $"{fgProc} — {fgTitle}";
        string modeLabel = !_isReceiverRunning
            ? "RECEIVER STOPPED"
            : _isEmergencyDisabled
                ? "EMERGENCY DISABLED"
                : (profile is not null ? $"ACTIVE ({profile.GameKind.ToUpperInvariant()})" : "IDLE (Focus ETS2 / GTA V)");

        string telStatus = _telemetrySource switch
        {
            "sim" => $"Fake-ETS2 Simulator ({_latestTelemetry.GameName})",
            "sdk" => _renCloudReader.IsConnected && _renCloudReader.LatestSnapshot.SdkActive
                ? _renCloudReader.StatusMessage
                : $"Funbit Live ({_latestTelemetry.GameName})",
            "estimated" => $"{(profile?.GameKind == "gtav" ? "GTA V" : "ETS2")} Connected — Estimated Speed/RPM" +
                           (!_pluginStatus.IsInstalled && profile?.GameKind == "ets2" ? " (Install scs-telemetry.dll for full SDK)" : ""),
            _ => _renCloudReader.StatusMessage
        };

        StateUpdated?.Invoke(new CompanionStateView
        {
            ActiveMode = modeLabel,
            ForegroundProcess = fgDisplay,
            MatchedProfile = profile?.DisplayName ?? "None (Safe Fail-Closed)",
            MatchedProfileId = profile?.ProfileId ?? "",
            MatchedGameKind = profile?.GameKind ?? "",
            ProfileOverride = _profileOverride,
            TransmissionMode = _buttonBox.TransmissionMode,
            ElevationWarning = _foreground.HasUipiBlockedElevationMismatch
                ? "WARNING: Target game is elevated (Admin) — restart ApexDrive as Administrator!"
                : "",
            TelemetryStatus = telStatus,
            TelemetrySource = _telemetrySource,
            EstimateTelemetry = _estimateTelemetry,
            PluginInstalled = _pluginStatus.IsInstalled,
            PluginStatusSummary = _pluginStatus.Summary,
            AdapterStatus = _analogAdapter.StatusDetail,
            PhoneIp = string.IsNullOrWhiteSpace(m.SourceAddress) ? "Not connected" : m.SourceAddress,
            PacketRateHz = m.CurrentPacketRateHz,
            TotalPackets = m.TotalPacketsReceived,
            DroppedPackets = m.DroppedPackets,
            InterArrivalMs = m.LastInterArrivalMs,
            Steering = _latestDrivingPacket?.Steering ?? 0f,
            Accelerator = _latestDrivingPacket?.Accelerator ?? 0f,
            Brake = _latestDrivingPacket?.Brake ?? 0f,
            SpeedKmh = _latestTelemetry.SpeedKmh,
            Rpm = _latestTelemetry.Rpm,
            GearLabel = _latestTelemetry.GearLabel,
            CurrentGearByte = _buttonBox.CurrentGear,
            HandbrakeEngaged = _latestDrivingPacket?.IsHandbrakeEngaged ?? false,
            HeadlightsOn = _latestDrivingPacket?.HeadlightsOn ?? false,
            TurnIndicator = _latestDrivingPacket?.TurnIndicatorState.ToString() ?? "Off",
            HornActive = _latestDrivingPacket?.HornActive ?? false,
            TelemetryClients = _wsHost.TelemetryClientCount,
            IsReceiverRunning = _isReceiverRunning,
            IsEmergencyDisabled = _isEmergencyDisabled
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

using ApexDrive.Core.Keymap;
using ApexDrive.Core.Profiles;
using ApexDrive.Core.Protocol;
using ApexDrive.Core.Session;
using ApexDrive.Core.Telemetry;
using Xunit;

namespace ApexDrive.Core.Tests;

internal sealed class FakeScanInjector : IScanCodeInjector
{
    public List<string> Events { get; } = [];
    public void KeyDown(ushort scanCode, bool extended, string label) => Events.Add($"DOWN:{label}");
    public void KeyUp(ushort scanCode, bool extended, string label) => Events.Add($"UP:{label}");
    public void Tap(ushort scanCode, bool extended, int holdMs, string label) => Events.Add($"TAP:{label}:{holdMs}");
    public void ReleaseAll(string reason) => Events.Add($"RELEASE_ALL:{reason}");
}

public sealed class ButtonBoxAndTelemetryTests
{
    [Fact]
    public void ButtonEvent_CrcAndIdempotentDedupAndSessionLock()
    {
        using var session = new SessionManager(startBackgroundTimer: false);
        var t0 = DateTimeOffset.UtcNow;

        uint crc = ButtonBoxProtocol.ComputeButtonEventCrc(1, "btn", 100, 1, "air_horn", "press");
        string json = $$"""{"v":1,"type":"btn","sessionId":"100","seq":1,"buttonId":"air_horn","action":"press","ts":1000,"crc32":{{crc}}}""";

        var parsed = ButtonBoxProtocol.ParseAndVerify(json);
        Assert.Equal(ButtonValidationStatus.Ok, session.ValidateButtonEvent(parsed.SessionId, parsed.Sequence, t0));
        Assert.Equal(ButtonValidationStatus.Duplicate, session.ValidateButtonEvent(parsed.SessionId, parsed.Sequence, t0));
        Assert.Equal(ButtonValidationStatus.WrongSession, session.ValidateButtonEvent(999, 2, t0));
    }

    [Fact]
    public void Watchdogs_NeutralizeDrivingAndButtonBoxIndependently()
    {
        using var session = new SessionManager(
            drivingTimeout: TimeSpan.FromMilliseconds(200),
            buttonBoxTimeout: TimeSpan.FromMilliseconds(1500),
            startBackgroundTimer: false);

        int drivingExpired = 0;
        int buttonExpired = 0;
        session.DrivingWatchdogExpired += _ => drivingExpired++;
        session.ButtonBoxWatchdogExpired += _ => buttonExpired++;

        var t0 = DateTimeOffset.UtcNow;
        byte[] raw = ApexPacketCodec.Encode(55, 1, 1000, 0.2f, 90f, 0.5f, 0f);
        Assert.True(session.TryProcessDrivingPacket(raw, "10.0.0.2", t0, out _));
        Assert.Equal(ButtonValidationStatus.Ok, session.ValidateButtonEvent(55, 1, t0));

        session.CheckWatchdogs(t0.AddMilliseconds(250));
        Assert.Equal(1, drivingExpired);
        Assert.Equal(0, buttonExpired);

        session.CheckWatchdogs(t0.AddMilliseconds(1600));
        Assert.Equal(1, buttonExpired);
    }

    [Fact]
    public void DeltaEncoder_EmitsFullSnapshotAtStartAndEvery30Frames()
    {
        var encoder = new DeltaTelemetryEncoder(snapshotIntervalFrames: 30);
        var sim = new FakeEts2Simulator();

        var first = encoder.EncodeNext(sim.Step(0.033));
        Assert.Equal("snapshot", first.Mode);
        Assert.True(first.Data.Count > 40);

        var second = encoder.EncodeNext(sim.Step(0.033));
        Assert.Equal("delta", second.Mode);
        Assert.True(second.Data.Count < first.Data.Count);

        TelemetryEnvelope? frame31 = null;
        for (int i = 0; i < 30; i++) frame31 = encoder.EncodeNext(sim.Step(0.033));
        Assert.Equal("snapshot", frame31!.Mode);
    }

    [Fact]
    public void TrailerDetach_IsBlockedWhileMoving()
    {
        var keymap = Ets2Keymap.CreateFallback();
        var injector = new FakeScanInjector();
        var controller = new ButtonBoxController(keymap, injector);
        var evt = new ButtonEventMessage(1, "btn", 1, 1, "trailer_attach", ButtonAction.Tap, 0, 0);

        var moving = new Ets2TelemetrySnapshot { SdkActive = true, SpeedKmh = 45f };
        var resMoving = controller.ExecuteButtonEvent(evt, moving, DateTimeOffset.UtcNow);
        Assert.Equal("blocked", resMoving.Status);
        Assert.Empty(injector.Events);

        var parked = new Ets2TelemetrySnapshot { SdkActive = true, SpeedKmh = 0f, ParkingBrake = true };
        var resParked = controller.ExecuteButtonEvent(evt, parked, DateTimeOffset.UtcNow.AddSeconds(1));
        Assert.Equal("ok", resParked.Status);
        Assert.Contains("TAP:T:", injector.Events[0]);
    }

    [Fact]
    public void ControlsSiiVerifier_DetectsMatchedAndMismatchedBindings()
    {
        var keymap = Ets2Keymap.CreateFallback();
        string sii = """
            config_lines[10]: "mix engine `keyboard.e?0`"
            config_lines[11]: "mix parkingbrake `keyboard.p?0`"
            config_lines[12]: "mix horn ``"
            """;

        var report = ControlsSiiVerifier.Verify(sii, keymap);
        Assert.Equal(2, report.MatchedCount); // ignition_toggle + engine_crank share mix engine
        Assert.Equal(1, report.MismatchCount);
        Assert.Equal(1, report.UnboundCount);
    }

    [Fact]
    public void ProfileStore_MatchesGtaVByProcessAndWindowTitle_AndPreservesEts2Strictness()
    {
        var store = new ProfileStore();

        Assert.Equal("gtav-win64-driving", store.MatchForeground("GTA5", null)?.ProfileId);
        Assert.Equal("gtav-win64-driving", store.MatchForeground("GTA5.exe", null)?.ProfileId);
        Assert.Equal("gtav-win64-driving", store.MatchForeground("PlayGTAV.exe", null)?.ProfileId);
        Assert.Equal("gtav-win64-driving", store.MatchForeground("GTAVLauncher.exe", null)?.ProfileId);
        Assert.Equal("gtav-win64-driving", store.MatchForeground("chrome", "Grand Theft Auto V - Xbox Cloud Gaming")?.ProfileId);
        Assert.Equal("gtav-win64-driving", store.MatchForeground("msedge", "GTA V (GeForce NOW)")?.ProfileId);

        // ETS2 remains strictly matched by eurotrucks2 with zero regression
        Assert.Equal("ets2-win64-gamepad-buttonbox", store.MatchForeground("eurotrucks2", "Grand Theft Auto V")?.ProfileId);
        Assert.Equal("ets2-win64-gamepad-buttonbox", store.MatchProcess("eurotrucks2")?.ProfileId);

        // Fail-closed for unrelated processes/titles
        Assert.Null(store.MatchForeground("explorer", "Documents"));
        Assert.Null(store.MatchForeground("", ""));
    }

    [Fact]
    public void ButtonBoxController_GtaVDrivingControls_MapsSpaceHVEAndSkipsEts2Gears()
    {
        var injector = new FakeScanInjector();
        var controller = new ButtonBoxController(Ets2Keymap.CreateFallback(), injector);

        ControllerPacket MakePacket(byte flags = 0, byte gear = 3, byte aux = 0) =>
            new(ApexPacketCodec.Magic, 1, 1, 1, 1, 1000, 0f, 0f, 0f, 0f, flags, gear, 0, aux, 0);

        // First packet initializes edge-detection state without spurious taps
        controller.ApplyGtaVDrivingDiscreteControls(MakePacket());
        Assert.Empty(injector.Events);

        // Handbrake (Space), Headlights (H), Camera (V), Horn (E) + Gear change (should NOT emit LShift/LCtrl)
        controller.ApplyGtaVDrivingDiscreteControls(MakePacket(flags: 0x01, gear: 1, aux: 0x01 | 0x02 | 0x10));
        Assert.Contains("TAP:Space:65", injector.Events);
        Assert.Contains("TAP:H:65", injector.Events);
        Assert.Contains("TAP:V:65", injector.Events);
        Assert.Contains("DOWN:E", injector.Events);
        Assert.DoesNotContain(injector.Events, e => e.Contains("LShift") || e.Contains("LCtrl"));

        injector.Events.Clear();
        // Horn release -> UP:E
        controller.ApplyGtaVDrivingDiscreteControls(MakePacket(flags: 0x01, gear: 1, aux: 0x01 | 0x02));
        Assert.Equal(["UP:E"], injector.Events);
    }

    [Fact]
    public void Ets2Keymap_CreateFallback_ContainsAll58Actions()
    {
        var keymap = Ets2Keymap.CreateFallback();
        Assert.Equal(58, keymap.Actions.Count);
        Assert.True(keymap.TryGet("gear_shift_up", out _));
        Assert.True(keymap.TryGet("cam_exterior_cycle", out _));
        Assert.True(keymap.TryGet("look_right", out _));
    }

    [Fact]
    public void ButtonBoxController_SimpleAuto_PrndGearButtonsAndAnalogTransform()
    {
        var keymap = Ets2Keymap.CreateFallback();
        var injector = new FakeScanInjector();
        var controller = new ButtonBoxController(keymap, injector);
        var offline = new Ets2TelemetrySnapshot { SdkActive = false };

        Assert.Equal("simple_auto", controller.TransmissionMode);

        // gear_park -> engages Space even when SdkActive == false, and blocks analog W/S
        var resP = controller.ExecuteButtonEvent(new ButtonEventMessage(1, "btn", 1, 1, "gear_park", ButtonAction.Tap, 0, 0), offline, DateTimeOffset.UtcNow);
        Assert.Equal("ok", resP.Status);
        Assert.Contains("TAP:Space:65", injector.Events);
        var (sP, aP, bP) = controller.TransformAnalogForTransmission(0.5f, 0.9f, 0.2f);
        Assert.Equal(0.5f, sP);
        Assert.Equal(0f, aP);
        Assert.Equal(0f, bP);

        // gear_reverse -> releases Space, Gas drives backward (brake/S channel = accel)
        injector.Events.Clear();
        var resR = controller.ExecuteButtonEvent(new ButtonEventMessage(1, "btn", 1, 2, "gear_reverse", ButtonAction.Tap, 0, 0), offline, DateTimeOffset.UtcNow.AddSeconds(1));
        Assert.Equal("ok", resR.Status);
        Assert.Contains("TAP:Space:65", injector.Events);
        var (_, aR, bR) = controller.TransformAnalogForTransmission(0f, 0.8f, 0f);
        Assert.Equal(0f, aR);
        Assert.Equal(0.8f, bR);

        // gear_neutral -> blocks movement
        var resN = controller.ExecuteButtonEvent(new ButtonEventMessage(1, "btn", 1, 3, "gear_neutral", ButtonAction.Tap, 0, 0), offline, DateTimeOffset.UtcNow.AddSeconds(2));
        Assert.Equal("ok", resN.Status);
        var (_, aN, bN) = controller.TransformAnalogForTransmission(0f, 0.9f, 0.1f);
        Assert.Equal(0f, aN);
        Assert.Equal(0f, bN);

        // gear_drive -> normal forward throttle & brake
        var resD = controller.ExecuteButtonEvent(new ButtonEventMessage(1, "btn", 1, 4, "gear_drive", ButtonAction.Tap, 0, 0), offline, DateTimeOffset.UtcNow.AddSeconds(3));
        Assert.Equal("ok", resD.Status);
        var (_, aD, bD) = controller.TransformAnalogForTransmission(0f, 0.7f, 0.3f);
        Assert.Equal(0.7f, aD);
        Assert.Equal(0.3f, bD);
    }

    [Fact]
    public void Ets2Keymap_CustomPersistence_SavesLoadsAndResets()
    {
        string tempPath = Path.Combine(Path.GetTempPath(), $"apexdrive-keymap-{Guid.NewGuid():N}.json");
        try
        {
            var km = Ets2Keymap.CreateFallback();
            Assert.True(km.UpdateBinding("horn", "B", 48, false, tempPath));
            Assert.True(File.Exists(tempPath));

            var reloaded = Ets2Keymap.CreateFallback();
            reloaded.LoadCustomOverrides(tempPath);
            Assert.True(reloaded.TryGet("horn", out var horn));
            Assert.Equal("B", horn.Key);
            Assert.Equal((ushort)48, horn.ScanCode);

            reloaded.ResetToDefaults(tempPath);
            Assert.False(File.Exists(tempPath));
            Assert.True(reloaded.TryGet("horn", out var resetHorn));
            Assert.Equal("H", resetHorn.Key);
        }
        finally
        {
            if (File.Exists(tempPath)) File.Delete(tempPath);
        }
    }

    [Fact]
    public void ButtonBoxProtocol_ParsesTrackpadAndControlMessages()
    {
        var move = ButtonBoxProtocol.ParseControlMessage("""{"v":1,"type":"mouse_move","sessionId":12,"dx":4.5,"dy":-3.2}""");
        Assert.Equal("mouse_move", move.Type);
        Assert.NotNull(move.Trackpad);
        Assert.Equal(4.5, move.Trackpad!.Dx);
        Assert.Equal(-3.2, move.Trackpad.Dy);

        var click = ButtonBoxProtocol.ParseControlMessage("""{"v":1,"type":"mouse_click","sessionId":12,"button":"right","action":"tap"}""");
        Assert.Equal("right", click.Trackpad!.Button);
        Assert.Equal("tap", click.Trackpad.Action);

        var scroll = ButtonBoxProtocol.ParseControlMessage("""{"v":1,"type":"mouse_scroll","sessionId":12,"dx":0,"dy":-2.0}""");
        Assert.Equal(-2.0, scroll.Trackpad!.Dy);

        var trans = ButtonBoxProtocol.ParseControlMessage("""{"v":1,"type":"set_transmission","mode":"real_auto"}""");
        Assert.Equal("real_auto", trans.TransmissionMode);

        var keySet = ButtonBoxProtocol.ParseControlMessage("""{"v":1,"type":"keymap_set","sessionId":"12","actionId":"horn","key":"B"}""");
        Assert.Null(keySet.ScanCode);
        Assert.True(Ets2Keymap.TryResolveScanCode(keySet.Key, out ushort sc, out bool ext));
        Assert.Equal((ushort)0x30, sc);
        Assert.False(ext);

        string exported = Ets2Keymap.CreateFallback().ExportKeymapJson();
        Assert.Contains("\"type\":\"keymap_state\"", exported);
        Assert.Contains("\"key\":\"Space\"", exported);
    }
}

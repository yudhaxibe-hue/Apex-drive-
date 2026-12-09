using ApexDrive.Core.Protocol;

namespace ApexDrive.Core.Keymap;

public interface IScanCodeInjector
{
    void KeyDown(ushort scanCode, bool extended, string label);
    void KeyUp(ushort scanCode, bool extended, string label);
    void Tap(ushort scanCode, bool extended, int holdMs, string label);
    void ReleaseAll(string reason);
}

public sealed record ButtonExecutionResult(
    string Status, // "ok" | "blocked" | "ignored"
    string Reason
);

/// <summary>
/// Translates validated :53537 button events and driving P/R/N/D / aux transitions into ETS2 scan-code actions.
/// Enforces debounce, trailer-detach parked safety lock, and automatic P/R/N/D mapping.
/// </summary>
public sealed class ButtonBoxController
{
    private readonly Ets2Keymap _keymap;
    private readonly IScanCodeInjector _injector;
    private readonly object _gate = new();
    private readonly Dictionary<string, DateTimeOffset> _lastButtonDispatch = new(StringComparer.Ordinal);
    private readonly HashSet<string> _heldMomentaryIds = new(StringComparer.Ordinal);
    private readonly TimeSpan _debounceWindow = TimeSpan.FromMilliseconds(45);

    private byte? _lastDrivingGear;
    private bool? _lastDrivingHandbrake;
    private TurnIndicatorState? _lastDrivingTurn;
    private bool? _lastDrivingHeadlights;
    private bool? _lastDrivingDiffLock;
    private bool? _lastDrivingCamera;
    private bool _lastDrivingHorn;

    // GTA V discrete control edge-detection state
    private bool? _lastGtaHandbrake;
    private bool? _lastGtaHeadlights;
    private bool? _lastGtaCamera;
    private bool _lastGtaHorn;

    // Standard US QWERTY AT Set 1 scan codes for GTA V driving controls
    private const ushort GtaScanSpace = 0x39; // Handbrake
    private const ushort GtaScanH = 0x23;     // Headlights
    private const ushort GtaScanV = 0x2F;     // Camera toggle
    private const ushort GtaScanE = 0x12;     // Horn (momentary hold)

    public ButtonBoxController(Ets2Keymap keymap, IScanCodeInjector injector)
    {
        _keymap = keymap;
        _injector = injector;
    }

    public ButtonExecutionResult ExecuteButtonEvent(
        ButtonEventMessage evt,
        Ets2TelemetrySnapshot telemetry,
        DateTimeOffset now)
    {
        if (evt.Type == "release_all")
        {
            ReleaseAllHeld("Phone emergency Release All");
            return new ButtonExecutionResult("ok", "Released all held keys");
        }

        if (!_keymap.TryGet(evt.ButtonId, out var binding))
        {
            return new ButtonExecutionResult("ignored", $"Unknown buttonId '{evt.ButtonId}'");
        }

        // Safety gate: trailer detach is blocked while moving
        if (evt.ButtonId == "trailer_attach" && telemetry.SdkActive && MathF.Abs(telemetry.SpeedKmh) > 1.0f)
        {
            return new ButtonExecutionResult("blocked", "Trailer detach blocked while truck is moving (> 1 km/h).");
        }

        lock (_gate)
        {
            if (evt.Action != ButtonAction.Release &&
                _lastButtonDispatch.TryGetValue(evt.ButtonId, out var prevAt) &&
                (now - prevAt) < _debounceWindow)
            {
                return new ButtonExecutionResult("ignored", "Debounced rapid repeat.");
            }
            _lastButtonDispatch[evt.ButtonId] = now;
        }

        switch (evt.Action)
        {
            case ButtonAction.Press:
                lock (_gate) { _heldMomentaryIds.Add(evt.ButtonId); }
                _injector.KeyDown(binding.ScanCode, binding.Extended, binding.Key);
                return new ButtonExecutionResult("ok", $"KeyDown {binding.Key}");

            case ButtonAction.Release:
                lock (_gate) { _heldMomentaryIds.Remove(evt.ButtonId); }
                _injector.KeyUp(binding.ScanCode, binding.Extended, binding.Key);
                return new ButtonExecutionResult("ok", $"KeyUp {binding.Key}");

            case ButtonAction.Tap:
            case ButtonAction.Toggle:
                int holdMs = binding.Mode == "long_press" ? Math.Max(600, binding.HoldMs) : Math.Max(65, binding.HoldMs);
                _injector.Tap(binding.ScanCode, binding.Extended, holdMs, binding.Key);
                return new ButtonExecutionResult("ok", $"Tap {binding.Key} ({holdMs} ms)");

            default:
                return new ButtonExecutionResult("ignored", "Unsupported action");
        }
    }

    /// <summary>
    /// Applies discrete driving-cockpit actions from the 56-byte APEX packet using ETS2 Automatic P/R/N/D rules.
    /// Analog steering/accel/brake are handled separately by ViGEmBus/vJoy/PWM.
    /// </summary>
    public void ApplyDrivingDiscreteControls(ControllerPacket packet, Ets2TelemetrySnapshot telemetry)
    {
        // 1. E-Brake / Parking Brake (owner: ApexDrive E-Brake -> ETS2 Space)
        if (_lastDrivingHandbrake != packet.IsHandbrakeEngaged)
        {
            if (_lastDrivingHandbrake is not null && _keymap.TryGet("parking_brake", out var pb))
            {
                bool desired = packet.IsHandbrakeEngaged;
                if (!telemetry.SdkActive || telemetry.ParkingBrake != desired)
                {
                    _injector.Tap(pb.ScanCode, pb.Extended, 65, pb.Key);
                }
            }
            _lastDrivingHandbrake = packet.IsHandbrakeEngaged;
        }

        // 2. P/R/N/D Automatic ETS2 mapping (P = Neutral + Parking Brake ON)
        if (_lastDrivingGear != packet.Gear)
        {
            if (_lastDrivingGear is not null)
            {
                ApplyAutomaticGearTransition(_lastDrivingGear.Value, packet.Gear, packet.IsHandbrakeEngaged, telemetry);
            }
            _lastDrivingGear = packet.Gear;
        }

        // 3. Turn indicators (mutually exclusive)
        if (_lastDrivingTurn != packet.TurnIndicatorState)
        {
            if (_lastDrivingTurn is not null)
            {
                if (packet.TurnIndicatorState == TurnIndicatorState.Left && _keymap.TryGet("blinker_left", out var bl))
                {
                    _injector.Tap(bl.ScanCode, bl.Extended, 65, bl.Key);
                }
                else if (packet.TurnIndicatorState == TurnIndicatorState.Right && _keymap.TryGet("blinker_right", out var br))
                {
                    _injector.Tap(br.ScanCode, br.Extended, 65, br.Key);
                }
                else if (packet.TurnIndicatorState == TurnIndicatorState.Off)
                {
                    if (_lastDrivingTurn == TurnIndicatorState.Left && _keymap.TryGet("blinker_left", out var blOff) && (!telemetry.SdkActive || telemetry.BlinkerLeftActive))
                        _injector.Tap(blOff.ScanCode, blOff.Extended, 65, blOff.Key);
                    if (_lastDrivingTurn == TurnIndicatorState.Right && _keymap.TryGet("blinker_right", out var brOff) && (!telemetry.SdkActive || telemetry.BlinkerRightActive))
                        _injector.Tap(brOff.ScanCode, brOff.Extended, 65, brOff.Key);
                }
            }
            _lastDrivingTurn = packet.TurnIndicatorState;
        }

        // 4. Differential Lock (FrontDiffLock 0x20 / RearDiffLock 0x40 -> diff_lock V)
        bool desiredDiffLock = packet.FrontDiffLock || packet.RearDiffLock;
        if (_lastDrivingDiffLock != desiredDiffLock)
        {
            if (_lastDrivingDiffLock is not null && _keymap.TryGet("diff_lock", out var dl))
            {
                if (!telemetry.SdkActive || telemetry.DifferentialLock != desiredDiffLock)
                    _injector.Tap(dl.ScanCode, dl.Extended, 65, dl.Key);
            }
            _lastDrivingDiffLock = desiredDiffLock;
        }

        // 5. Headlights mode cycle (sync 2-state HeadlightsOn with ETS2 3-state Off -> Parking -> LowBeam)
        if (_lastDrivingHeadlights != packet.HeadlightsOn)
        {
            if (_lastDrivingHeadlights is not null && _keymap.TryGet("light_mode", out var lm))
            {
                int taps = 1;
                if (telemetry.SdkActive)
                {
                    if (packet.HeadlightsOn)
                    {
                        taps = telemetry.LightsBeamLow ? 0 : (telemetry.LightsParking ? 1 : 2);
                    }
                    else
                    {
                        taps = telemetry.LightsBeamLow ? 1 : (telemetry.LightsParking ? 2 : 0);
                    }
                }
                for (int i = 0; i < taps; i++)
                {
                    _injector.Tap(lm.ScanCode, lm.Extended, 65, lm.Key);
                    if (i + 1 < taps) Thread.Sleep(100);
                }
            }
            _lastDrivingHeadlights = packet.HeadlightsOn;
        }

        // 6. Camera toggle
        if (_lastDrivingCamera != packet.CameraViewToggle)
        {
            if (_lastDrivingCamera is not null && _keymap.TryGet("cam_exterior_cycle", out var cam))
            {
                _injector.Tap(cam.ScanCode, cam.Extended, 65, cam.Key);
            }
            _lastDrivingCamera = packet.CameraViewToggle;
        }

        // 7. Horn (momentary hold)
        if (_lastDrivingHorn != packet.HornActive && _keymap.TryGet("horn", out var horn))
        {
            if (packet.HornActive)
                _injector.KeyDown(horn.ScanCode, horn.Extended, horn.Key);
            else
                _injector.KeyUp(horn.ScanCode, horn.Extended, horn.Key);
            _lastDrivingHorn = packet.HornActive;
        }
    }

    private void ApplyAutomaticGearTransition(byte prevGear, byte nextGear, bool handbrakeEngaged, Ets2TelemetrySnapshot telemetry)
    {
        // Map P(0)->N(2) in terms of ETS2 sequential R(1) < N(2) < D(3)
        int ToLinear(byte g) => g switch
        {
            1 => 0, // R
            0 => 1, // P -> N
            2 => 1, // N
            3 => 2, // D
            _ => 1
        };

        const int holdMs = 65;
        int diff = ToLinear(nextGear) - ToLinear(prevGear);
        if (diff > 0 && _keymap.TryGet("gear_shift_up", out var up))
        {
            for (int i = 0; i < diff; i++)
            {
                _injector.Tap(up.ScanCode, up.Extended, holdMs, up.Key);
                if (i + 1 < diff) Thread.Sleep(holdMs + 35);
            }
        }
        else if (diff < 0 && _keymap.TryGet("gear_shift_down", out var dn))
        {
            for (int i = 0; i < -diff; i++)
            {
                _injector.Tap(dn.ScanCode, dn.Extended, holdMs, dn.Key);
                if (i + 1 < -diff) Thread.Sleep(holdMs + 35);
            }
        }

        // P engages parking brake; leaving P releases parking brake unless phone E-Brake is engaged
        if (_keymap.TryGet("parking_brake", out var pb))
        {
            if (nextGear == 0 && (!telemetry.SdkActive || !telemetry.ParkingBrake))
            {
                _injector.Tap(pb.ScanCode, pb.Extended, holdMs, pb.Key);
            }
            else if (prevGear == 0 && nextGear != 0 && !handbrakeEngaged && telemetry.SdkActive && telemetry.ParkingBrake)
            {
                _injector.Tap(pb.ScanCode, pb.Extended, holdMs, pb.Key);
            }
        }
    }

    /// <summary>
    /// Applies discrete driving-cockpit actions from the 56-byte APEX packet for GTA V:
    /// Space handbrake, H headlights, V camera toggle, and E horn (momentary hold).
    /// Analog steering/accel/brake (WASD PWM or ViGEm gamepad) are handled separately by IAnalogDrivingAdapter.
    /// </summary>
    public void ApplyGtaVDrivingDiscreteControls(ControllerPacket packet)
    {
        const int holdMs = 65;

        // 1. Handbrake (Space)
        if (_lastGtaHandbrake != packet.IsHandbrakeEngaged)
        {
            if (_lastGtaHandbrake is not null)
            {
                _injector.Tap(GtaScanSpace, false, holdMs, "Space");
            }
            _lastGtaHandbrake = packet.IsHandbrakeEngaged;
        }

        // 2. Headlights (H)
        if (_lastGtaHeadlights != packet.HeadlightsOn)
        {
            if (_lastGtaHeadlights is not null)
            {
                _injector.Tap(GtaScanH, false, holdMs, "H");
            }
            _lastGtaHeadlights = packet.HeadlightsOn;
        }

        // 3. Camera toggle (V)
        if (_lastGtaCamera != packet.CameraViewToggle)
        {
            if (_lastGtaCamera is not null)
            {
                _injector.Tap(GtaScanV, false, holdMs, "V");
            }
            _lastGtaCamera = packet.CameraViewToggle;
        }

        // 4. Horn (E, momentary hold)
        if (_lastGtaHorn != packet.HornActive)
        {
            if (packet.HornActive)
                _injector.KeyDown(GtaScanE, false, "E");
            else
                _injector.KeyUp(GtaScanE, false, "E");
            _lastGtaHorn = packet.HornActive;
        }
    }

    public void ReleaseAllHeld(string reason)
    {
        lock (_gate)
        {
            _heldMomentaryIds.Clear();
            _lastDrivingHorn = false;
            _lastGtaHorn = false;
        }
        _injector.ReleaseAll(reason);
    }
}

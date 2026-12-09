using ApexDrive.Core.Keymap;
using Nefarius.ViGEm.Client;
using Nefarius.ViGEm.Client.Targets;
using Nefarius.ViGEm.Client.Targets.Xbox360;

namespace ApexDrive.Windows.Input;

public interface IAnalogDrivingAdapter : IDisposable
{
    string DisplayName { get; }
    bool IsAvailable { get; }
    string StatusDetail { get; }
    void ApplyAnalog(float steering, float accelerator, float brake);
    void Neutralize();
}

/// <summary>
/// True floating-point analog driving via ViGEmBus virtual Xbox 360 controller.
/// Note: ViGEmBus is archived upstream (Nov 2023) but signed Win10/11 drivers remain installable.
/// </summary>
public sealed class ViGEmGamepadAdapter : IAnalogDrivingAdapter
{
    private ViGEmClient? _client;
    private IXbox360Controller? _pad;

    public string DisplayName => "ViGEmBus Xbox 360 Virtual Gamepad";
    public bool IsAvailable { get; private set; }
    public string StatusDetail { get; private set; } = "Not initialized";

    public ViGEmGamepadAdapter()
    {
        TryConnect();
    }

    public void TryConnect()
    {
        try
        {
            _client = new ViGEmClient();
            _pad = _client.CreateXbox360Controller();
            _pad.Connect();
            IsAvailable = true;
            StatusDetail = "ViGEmBus connected (true analog steering/throttle/brake)";
        }
        catch (Exception ex)
        {
            IsAvailable = false;
            StatusDetail = $"ViGEmBus unavailable ({ex.Message}). Install ViGEmBus or use PWM fallback.";
            Dispose();
        }
    }

    public void ApplyAnalog(float steering, float accelerator, float brake)
    {
        if (!IsAvailable || _pad is null) return;

        short thumbX = (short)Math.Clamp(MathF.Round(steering * 32767f), -32768f, 32767f);
        byte rightTrigger = (byte)Math.Clamp(MathF.Round(accelerator * 255f), 0f, 255f);
        byte leftTrigger = (byte)Math.Clamp(MathF.Round(brake * 255f), 0f, 255f);

        _pad.SetAxisValue(Xbox360Axis.LeftThumbX, thumbX);
        _pad.SetSliderValue(Xbox360Slider.RightTrigger, rightTrigger);
        _pad.SetSliderValue(Xbox360Slider.LeftTrigger, leftTrigger);
        _pad.SubmitReport();
    }

    public void Neutralize()
    {
        if (!IsAvailable || _pad is null) return;
        _pad.SetAxisValue(Xbox360Axis.LeftThumbX, 0);
        _pad.SetSliderValue(Xbox360Slider.RightTrigger, 0);
        _pad.SetSliderValue(Xbox360Slider.LeftTrigger, 0);
        _pad.SubmitReport();
    }

    public void Dispose()
    {
        try { _pad?.Disconnect(); } catch { }
        try { _client?.Dispose(); } catch { }
        _pad = null;
        _client = null;
        IsAvailable = false;
    }
}

/// <summary>
/// Software PWM scan-code fallback (25 ms period) when ViGEmBus/vJoy is unavailable.
/// </summary>
public sealed class PwmKeyboardFallbackAdapter : IAnalogDrivingAdapter
{
    private const ushort ScanA = 0x1E;
    private const ushort ScanD = 0x20;
    private const ushort ScanW = 0x11;
    private const ushort ScanS = 0x1F;
    private const double SteerThreshold = 0.16;
    private const double PedalThreshold = 0.12;
    private const int PeriodMs = 25;

    private readonly IScanCodeInjector _injector;
    private readonly Timer _timer;
    private readonly object _gate = new();
    private float _steer;
    private float _accel;
    private float _brake;
    private int _tickPhase;

    public string DisplayName => "PWM Scan-Code Fallback (25 ms)";
    public bool IsAvailable => true;
    public string StatusDetail => "Active (25 ms PWM fallback over SendInput scan codes)";

    public PwmKeyboardFallbackAdapter(IScanCodeInjector injector)
    {
        _injector = injector;
        _timer = new Timer(_ => StepPwm(), null, 5, 5);
    }

    public void ApplyAnalog(float steering, float accelerator, float brake)
    {
        lock (_gate)
        {
            _steer = Math.Clamp(steering, -1f, 1f);
            _accel = Math.Clamp(accelerator, 0f, 1f);
            _brake = Math.Clamp(brake, 0f, 1f);
        }
    }

    public void Neutralize()
    {
        lock (_gate)
        {
            _steer = 0f;
            _accel = 0f;
            _brake = 0f;
        }
        _injector.KeyUp(ScanA, false, "A");
        _injector.KeyUp(ScanD, false, "D");
        _injector.KeyUp(ScanW, false, "W");
        _injector.KeyUp(ScanS, false, "S");
    }

    private void StepPwm()
    {
        float steer, accel, brake;
        int phase;
        lock (_gate)
        {
            steer = _steer;
            accel = _accel;
            brake = _brake;
            _tickPhase = (_tickPhase + 5) % PeriodMs;
            phase = _tickPhase;
        }

        double normPhase = phase / (double)PeriodMs;

        // Steering PWM
        if (steer <= -SteerThreshold)
        {
            double duty = (-steer - SteerThreshold) / (1.0 - SteerThreshold);
            _injector.KeyUp(ScanD, false, "D");
            if (normPhase < duty) _injector.KeyDown(ScanA, false, "A"); else _injector.KeyUp(ScanA, false, "A");
        }
        else if (steer >= SteerThreshold)
        {
            double duty = (steer - SteerThreshold) / (1.0 - SteerThreshold);
            _injector.KeyUp(ScanA, false, "A");
            if (normPhase < duty) _injector.KeyDown(ScanD, false, "D"); else _injector.KeyUp(ScanD, false, "D");
        }
        else
        {
            _injector.KeyUp(ScanA, false, "A");
            _injector.KeyUp(ScanD, false, "D");
        }

        // Accel PWM
        if (accel >= PedalThreshold)
        {
            double duty = (accel - PedalThreshold) / (1.0 - PedalThreshold);
            if (normPhase < duty) _injector.KeyDown(ScanW, false, "W"); else _injector.KeyUp(ScanW, false, "W");
        }
        else
        {
            _injector.KeyUp(ScanW, false, "W");
        }

        // Brake PWM
        if (brake >= PedalThreshold)
        {
            double duty = (brake - PedalThreshold) / (1.0 - PedalThreshold);
            if (normPhase < duty) _injector.KeyDown(ScanS, false, "S"); else _injector.KeyUp(ScanS, false, "S");
        }
        else
        {
            _injector.KeyUp(ScanS, false, "S");
        }
    }

    public void Dispose()
    {
        _timer.Dispose();
        Neutralize();
    }
}

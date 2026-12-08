using ApexDrive.Core.Protocol;

namespace ApexDrive.Core.Session;

public sealed record SessionMetrics
{
    public ulong TotalPacketsReceived { get; init; }
    public ulong DroppedPackets { get; init; }
    public ulong OutOfOrderPackets { get; init; }
    public ulong RejectedInvalidPackets { get; init; }
    public ulong WrongSessionPackets { get; init; }
    public ulong ButtonEventsAccepted { get; init; }
    public ulong ButtonEventsDuplicate { get; init; }
    public double CurrentPacketRateHz { get; init; }
    public double LastInterArrivalMs { get; init; }
    public string SourceAddress { get; init; } = "";
}

public enum ButtonValidationStatus
{
    Ok,
    Duplicate,
    WrongSession
}

/// <summary>
/// Thread-safe session lock and dual-watchdog manager:
/// - 200 ms watchdog for high-frequency driving stream (:53535 / :53536)
/// - Separate 1500 ms watchdog for held button-box keys (:53537)
/// </summary>
public sealed class SessionManager : IDisposable
{
    private readonly object _gate = new();
    private readonly TimeSpan _drivingTimeout;
    private readonly TimeSpan _buttonBoxTimeout;
    private readonly Timer? _watchdogTimer;

    private ulong? _activeSessionId;
    private ulong _lastDrivingSeq;
    private ulong _lastButtonSeq;
    private DateTimeOffset? _lastDrivingAt;
    private DateTimeOffset? _lastButtonAt;
    private bool _drivingStale = true;
    private bool _buttonStale = true;

    private ulong _totalPackets;
    private ulong _droppedPackets;
    private ulong _outOfOrderPackets;
    private ulong _rejectedInvalid;
    private ulong _wrongSession;
    private ulong _buttonAccepted;
    private ulong _buttonDuplicate;
    private double _packetRateHz;
    private double _lastInterArrivalMs;
    private string _sourceAddress = "";

    private ulong _packetsInRateWindow;
    private DateTimeOffset _rateWindowStart = DateTimeOffset.UtcNow;

    public event Action<string>? DrivingWatchdogExpired;
    public event Action<string>? ButtonBoxWatchdogExpired;

    public SessionManager(
        TimeSpan? drivingTimeout = null,
        TimeSpan? buttonBoxTimeout = null,
        bool startBackgroundTimer = true)
    {
        _drivingTimeout = drivingTimeout ?? TimeSpan.FromMilliseconds(200);
        _buttonBoxTimeout = buttonBoxTimeout ?? TimeSpan.FromMilliseconds(1500);

        if (startBackgroundTimer)
        {
            _watchdogTimer = new Timer(_ => CheckWatchdogs(DateTimeOffset.UtcNow), null, 40, 40);
        }
    }

    public ulong? ActiveSessionId
    {
        get { lock (_gate) return _activeSessionId; }
    }

    public SessionMetrics SnapshotMetrics()
    {
        lock (_gate)
        {
            return new SessionMetrics
            {
                TotalPacketsReceived = _totalPackets,
                DroppedPackets = _droppedPackets,
                OutOfOrderPackets = _outOfOrderPackets,
                RejectedInvalidPackets = _rejectedInvalid,
                WrongSessionPackets = _wrongSession,
                ButtonEventsAccepted = _buttonAccepted,
                ButtonEventsDuplicate = _buttonDuplicate,
                CurrentPacketRateHz = _packetRateHz,
                LastInterArrivalMs = _lastInterArrivalMs,
                SourceAddress = _sourceAddress
            };
        }
    }

    public void ResetSession()
    {
        lock (_gate)
        {
            _activeSessionId = null;
            _lastDrivingSeq = 0;
            _lastButtonSeq = 0;
            _lastDrivingAt = null;
            _lastButtonAt = null;
            _drivingStale = true;
            _buttonStale = true;
            _packetRateHz = 0;
        }
    }

    public bool TryProcessDrivingPacket(ReadOnlySpan<byte> payload, string sourceAddress, DateTimeOffset now, out ControllerPacket? packet)
    {
        packet = null;
        ControllerPacket decoded;
        try
        {
            decoded = ApexPacketCodec.Decode(payload);
        }
        catch
        {
            lock (_gate) { _rejectedInvalid++; }
            return false;
        }

        lock (_gate)
        {
            if (_activeSessionId is null || (_drivingStale && _buttonStale))
            {
                if (_activeSessionId != decoded.SessionId)
                {
                    _activeSessionId = decoded.SessionId;
                    _lastDrivingSeq = 0;
                    _lastButtonSeq = 0;
                }
            }
            else if (_activeSessionId != decoded.SessionId)
            {
                _wrongSession++;
                return false;
            }

            if (_lastDrivingSeq > 0 && decoded.Sequence <= _lastDrivingSeq)
            {
                _outOfOrderPackets++;
                return false;
            }

            if (_lastDrivingSeq > 0 && decoded.Sequence > _lastDrivingSeq + 1)
            {
                _droppedPackets += (decoded.Sequence - _lastDrivingSeq - 1);
            }

            if (_lastDrivingAt is not null)
            {
                _lastInterArrivalMs = (now - _lastDrivingAt.Value).TotalMilliseconds;
            }

            _lastDrivingAt = now;
            _lastDrivingSeq = decoded.Sequence;
            _drivingStale = false;
            _totalPackets++;
            _sourceAddress = sourceAddress;
            _packetsInRateWindow++;

            double elapsed = (now - _rateWindowStart).TotalSeconds;
            if (elapsed >= 0.5)
            {
                _packetRateHz = _packetsInRateWindow / elapsed;
                _packetsInRateWindow = 0;
                _rateWindowStart = now;
            }

            packet = decoded;
            return true;
        }
    }

    public ButtonValidationStatus ValidateButtonEvent(ulong sessionId, ulong seq, DateTimeOffset now)
    {
        lock (_gate)
        {
            if (_activeSessionId is null || (_drivingStale && _buttonStale))
            {
                if (_activeSessionId != sessionId)
                {
                    _activeSessionId = sessionId;
                    _lastDrivingSeq = 0;
                    _lastButtonSeq = 0;
                }
            }
            else if (_activeSessionId != sessionId)
            {
                _wrongSession++;
                return ButtonValidationStatus.WrongSession;
            }

            if (_lastButtonSeq > 0 && seq <= _lastButtonSeq)
            {
                _buttonDuplicate++;
                return ButtonValidationStatus.Duplicate;
            }

            _lastButtonSeq = seq;
            _lastButtonAt = now;
            _buttonStale = false;
            _buttonAccepted++;
            return ButtonValidationStatus.Ok;
        }
    }

    public void CheckWatchdogs(DateTimeOffset now)
    {
        bool fireDriving = false;
        bool fireButton = false;

        lock (_gate)
        {
            if (!_drivingStale && _lastDrivingAt is not null && (now - _lastDrivingAt.Value) > _drivingTimeout)
            {
                _drivingStale = true;
                _packetRateHz = 0;
                fireDriving = true;
            }

            if (!_buttonStale && _lastButtonAt is not null && (now - _lastButtonAt.Value) > _buttonBoxTimeout)
            {
                _buttonStale = true;
                fireButton = true;
            }
        }

        if (fireDriving)
        {
            DrivingWatchdogExpired?.Invoke($"Driving stream watchdog expired (> {(int)_drivingTimeout.TotalMilliseconds} ms)");
        }
        if (fireButton)
        {
            ButtonBoxWatchdogExpired?.Invoke($"Button-box watchdog expired (> {(int)_buttonBoxTimeout.TotalMilliseconds} ms)");
        }
    }

    public void Dispose()
    {
        _watchdogTimer?.Dispose();
    }
}

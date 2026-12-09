using ApexDrive.Core.Protocol;

namespace ApexDrive.Core.Telemetry;

/// <summary>
/// Deterministic Fake-ETS2 telemetry generator for testing the dashboard and button-box offline.
/// </summary>
public sealed class FakeEts2Simulator
{
    private double _elapsedSeconds;
    private readonly object _inputGate = new();
    private float _liveThrottle;
    private float _liveBrake;
    private byte _liveGear = 3; // 0=P, 1=R, 2=N, 3=D
    private bool _hasLiveInput;
    private float _simSpeedKmh;
    private float _simRpm = 650f;
    private string _gameName = "ETS2";

    public string GameName { get => _gameName; set => _gameName = string.IsNullOrWhiteSpace(value) ? "ETS2" : value; }
    public bool ParkingBrake { get; set; }
    public bool MotorBrake { get; set; }
    public uint RetarderLevel { get; set; }
    public bool CruiseControlOn { get; set; }
    public float CruiseControlKmh { get; set; } = 80f;

    public void UpdateInputs(float throttle, float brake, bool handbrake, byte gear)
    {
        lock (_inputGate)
        {
            _liveThrottle = Math.Clamp(throttle, 0f, 1f);
            _liveBrake = Math.Clamp(brake, 0f, 1f);
            _liveGear = gear;
            ParkingBrake = handbrake || gear == 0;
            _hasLiveInput = true;
        }
    }

    public void SetGear(byte gear)
    {
        lock (_inputGate)
        {
            _liveGear = gear;
            ParkingBrake = gear == 0;
            _hasLiveInput = true;
        }
    }

    public void ResetInputs()
    {
        lock (_inputGate)
        {
            _liveThrottle = 0f;
            _liveBrake = 0f;
            _hasLiveInput = false;
        }
    }
    public bool DifferentialLock { get; set; }
    public bool LiftAxle { get; set; }
    public bool TrailerLiftAxle { get; set; }
    public bool LightsParking { get; set; } = true;
    public bool LightsBeamLow { get; set; } = true;
    public bool LightsBeamHigh { get; set; }
    public bool LightsBeacon { get; set; }
    public bool LightsHazard { get; set; }
    public bool BlinkerLeftActive { get; set; }
    public bool BlinkerRightActive { get; set; }
    public bool WipersOn { get; set; }
    public bool TrailerAttached { get; set; } = true;
    public bool EngineOn { get; set; } = true;
    public bool ElectricOn { get; set; } = true;
    public bool Paused { get; set; }

    public Ets2TelemetrySnapshot Step(double dtSeconds)
    {
        _elapsedSeconds += dtSeconds;
        float dt = (float)Math.Clamp(dtSeconds, 0.005, 0.2);

        float throttle, brake;
        byte liveGear;
        bool hasLive;
        lock (_inputGate)
        {
            throttle = _liveThrottle;
            brake = _liveBrake;
            liveGear = _liveGear;
            hasLive = _hasLiveInput;
        }

        float speedKmh;
        int gear;
        string gearLabel;
        float targetRpm;

        if (!EngineOn)
        {
            _simSpeedKmh = MathF.Max(0f, _simSpeedKmh - 18f * dt);
            speedKmh = _simSpeedKmh;
            gear = 0;
            gearLabel = liveGear == 0 ? "P" : "N";
            targetRpm = 0f;
        }
        else if (hasLive)
        {
            switch (liveGear)
            {
                case 0: // Park
                    _simSpeedKmh = 0f;
                    ParkingBrake = true;
                    speedKmh = 0f;
                    gear = 0;
                    gearLabel = "P";
                    targetRpm = 650f;
                    break;

                case 2: // Neutral
                    _simSpeedKmh = 0f;
                    speedKmh = 0f;
                    gear = 0;
                    gearLabel = "N";
                    targetRpm = 650f + throttle * 1750f; // Revs smoothly up to 2400 RPM
                    break;

                case 1: // Reverse
                    if (ParkingBrake)
                    {
                        _simSpeedKmh = MathF.Max(0f, _simSpeedKmh - 45f * dt);
                    }
                    else
                    {
                        float drive = throttle > 0.05f ? throttle : (CruiseControlOn ? 0.35f : 0f);
                        float accelR = drive * 18f - brake * 40f - 4f;
                        _simSpeedKmh = Math.Clamp(_simSpeedKmh + accelR * dt, 0f, 35f);
                    }
                    speedKmh = _simSpeedKmh;
                    gear = -1;
                    gearLabel = "R";
                    targetRpm = 650f + (_simSpeedKmh / 35f) * 1100f + throttle * 550f;
                    break;

                default: // Drive (3)
                    if (ParkingBrake)
                    {
                        _simSpeedKmh = MathF.Max(0f, _simSpeedKmh - 45f * dt);
                    }
                    else
                    {
                        float cruiseDrive = CruiseControlOn && _simSpeedKmh < CruiseControlKmh ? 0.55f : 0f;
                        float drive = MathF.Max(throttle, cruiseDrive);
                        float accelD = drive * 28f - brake * 52f - 3.2f;
                        _simSpeedKmh = Math.Clamp(_simSpeedKmh + accelD * dt, 0f, 110f);
                    }
                    speedKmh = _simSpeedKmh;
                    gear = speedKmh < 1f ? 1 : Math.Clamp((int)(speedKmh / 8.5f) + 1, 1, 12);
                    gearLabel = Ets2TelemetrySnapshot.FormatGearLabel(gear);
                    targetRpm = 650f + ((speedKmh % 12f) / 12f) * 850f + throttle * 650f;
                    break;
            }
        }
        else
        {
            speedKmh = ParkingBrake
                ? 0f
                : (CruiseControlOn ? (float)(74.0 + 10.0 * Math.Sin(_elapsedSeconds * 0.35)) : 0f);
            gear = speedKmh < 1f ? 0 : Math.Clamp((int)(speedKmh / 7.5f) + 1, 1, 12);
            gearLabel = Ets2TelemetrySnapshot.FormatGearLabel(gear);
            targetRpm = speedKmh < 1f ? 650f : (float)(1150.0 + 550.0 * (0.5 + 0.5 * Math.Sin(_elapsedSeconds * 0.9)));
        }

        _simRpm += (targetRpm - _simRpm) * Math.Clamp(dt * 8f, 0.05f, 1f);
        float rpm = _simRpm;
        float speedMps = speedKmh / 3.6f;
        bool blinkPhase = ((int)(_elapsedSeconds * 2.5) % 2) == 0;

        float fuelLiters = Math.Max(45f, 520f - (float)(_elapsedSeconds * 0.08));
        float fuelCap = 600f;
        float distanceKm = Math.Max(0f, 342.5f - (float)(_elapsedSeconds * (speedKmh / 3600.0)));

        return new Ets2TelemetrySnapshot
        {
            SdkActive = true,
            Paused = Paused,
            GameName = _gameName,
            GameTimeMinutes = 14 * 60 + 25 + (uint)(_elapsedSeconds / 3),
            NextRestStopMinutes = Math.Max(15, 410 - (int)(_elapsedSeconds / 4)),
            SpeedMps = speedMps,
            SpeedKmh = speedKmh,
            SpeedMph = speedMps * 2.23694f,
            SpeedLimitKmh = 80f,
            Rpm = rpm,
            RpmMax = 2500f,
            RpmRedline = rpm >= 2200f,
            Gear = gear,
            GearRaw = gear,
            GearLabel = gearLabel,
            RangeText = gear > 6 ? "HIGH" : (gear > 0 ? "LOW" : "NEUT"),
            CruiseControlOn = CruiseControlOn && !ParkingBrake && speedKmh > 25f,
            CruiseControlKmh = CruiseControlKmh,
            FuelLiters = fuelLiters,
            FuelCapacity = fuelCap,
            FuelPercent = (fuelLiters / fuelCap) * 100f,
            FuelRangeKm = fuelLiters * 3.1f,
            FuelAvgConsumptionLPerKm = EngineOn ? (speedKmh > 5f ? 0.31f : 0.05f) : 0f,
            FuelWarning = fuelLiters < 90f,
            AirPressurePsi = 118.4f,
            AirPressureWarning = false,
            AirPressureEmergency = false,
            OilPressurePsi = EngineOn ? 58.2f : 0f,
            OilPressureWarning = false,
            OilTempC = 88.5f,
            WaterTempC = 84.0f,
            WaterTempWarning = false,
            BatteryVoltage = EngineOn ? 28.2f : 24.4f,
            BatteryWarning = false,
            AdBlueLiters = 46.0f,
            AdBlueCapacity = 60f,
            AdBlueWarning = false,
            ParkingBrake = ParkingBrake,
            MotorBrake = MotorBrake,
            RetarderLevel = RetarderLevel,
            ElectricOn = ElectricOn,
            EngineOn = EngineOn,
            BlinkerLeftActive = BlinkerLeftActive,
            BlinkerRightActive = BlinkerRightActive,
            BlinkerLeftOn = (BlinkerLeftActive || LightsHazard) && blinkPhase,
            BlinkerRightOn = (BlinkerRightActive || LightsHazard) && blinkPhase,
            LightsHazard = LightsHazard,
            LightsParking = LightsParking,
            LightsBeamLow = LightsBeamLow,
            LightsBeamHigh = LightsBeamHigh,
            LightsBeacon = LightsBeacon,
            DifferentialLock = DifferentialLock,
            LiftAxle = LiftAxle,
            TrailerLiftAxle = TrailerLiftAxle,
            WipersOn = WipersOn,
            WindowsExposed = false,
            TrailerAttached = TrailerAttached,
            JobActive = TrailerAttached,
            CargoName = TrailerAttached ? "Medical Vaccines" : "",
            CargoMassKg = TrailerAttached ? 14200f : 0f,
            SourceCity = "Rotterdam",
            SourceCompany = "Tradeaux",
            DestCity = "Berlin",
            DestCompany = "EuroGoodies",
            NavDistanceKm = distanceKm,
            NavEtaMinutes = speedKmh > 5f ? (distanceKm / 72f) * 60f : 285f,
            TruckWearMaxPct = 12.4f,
            TrailerWearPct = 3.2f
        };
    }
}

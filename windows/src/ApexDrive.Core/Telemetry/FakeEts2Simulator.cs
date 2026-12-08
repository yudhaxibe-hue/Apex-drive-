using ApexDrive.Core.Protocol;

namespace ApexDrive.Core.Telemetry;

/// <summary>
/// Deterministic Fake-ETS2 telemetry generator for testing the dashboard and button-box offline.
/// </summary>
public sealed class FakeEts2Simulator
{
    private double _elapsedSeconds;
    public bool ParkingBrake { get; set; }
    public bool MotorBrake { get; set; }
    public uint RetarderLevel { get; set; }
    public bool CruiseControlOn { get; set; } = true;
    public float CruiseControlKmh { get; set; } = 80f;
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

        float speedKmh = !EngineOn || ParkingBrake
            ? 0f
            : (float)(74.0 + 10.0 * Math.Sin(_elapsedSeconds * 0.35));
        float speedMps = speedKmh / 3.6f;

        int gear = speedKmh < 1f ? 0 : Math.Clamp((int)(speedKmh / 7.5f) + 1, 1, 12);
        float rpm = !EngineOn ? 0f : (speedKmh < 1f ? 620f : (float)(1150.0 + 550.0 * (0.5 + 0.5 * Math.Sin(_elapsedSeconds * 0.9))));
        bool blinkPhase = ((int)(_elapsedSeconds * 2.5) % 2) == 0;

        float fuelLiters = Math.Max(45f, 520f - (float)(_elapsedSeconds * 0.08));
        float fuelCap = 600f;
        float distanceKm = Math.Max(0f, 342.5f - (float)(_elapsedSeconds * (speedKmh / 3600.0)));

        return new Ets2TelemetrySnapshot
        {
            SdkActive = true,
            Paused = Paused,
            GameName = "ETS2",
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
            GearLabel = Ets2TelemetrySnapshot.FormatGearLabel(gear),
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

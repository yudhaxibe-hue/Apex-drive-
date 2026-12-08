using System.Text.Json;
using System.Text.Json.Serialization;

namespace ApexDrive.Core.Protocol;

/// <summary>
/// Full ETS2 telemetry state mapped from RenCloud scs-sdk-plugin (Local\SCSTelemetry) or Funbit relay.
/// Each field is documented in docs/protocol/ets2_telemetry_buttonbox_protocol.md as SDK-native or Derived.
/// </summary>
public sealed record Ets2TelemetrySnapshot
{
    [JsonPropertyName("sdkActive")] public bool SdkActive { get; init; }
    [JsonPropertyName("paused")] public bool Paused { get; init; }
    [JsonPropertyName("gameName")] public string GameName { get; init; } = "ETS2";
    [JsonPropertyName("gameTimeMinutes")] public uint GameTimeMinutes { get; init; }
    [JsonPropertyName("nextRestStopMinutes")] public int NextRestStopMinutes { get; init; }

    [JsonPropertyName("speedMps")] public float SpeedMps { get; init; }
    [JsonPropertyName("speedKmh")] public float SpeedKmh { get; init; }
    [JsonPropertyName("speedMph")] public float SpeedMph { get; init; }
    [JsonPropertyName("speedLimitKmh")] public float SpeedLimitKmh { get; init; }

    [JsonPropertyName("rpm")] public float Rpm { get; init; }
    [JsonPropertyName("rpmMax")] public float RpmMax { get; init; } = 2500f;
    [JsonPropertyName("rpmRedline")] public bool RpmRedline { get; init; }

    [JsonPropertyName("gear")] public int Gear { get; init; }
    [JsonPropertyName("gearRaw")] public int GearRaw { get; init; }
    [JsonPropertyName("gearLabel")] public string GearLabel { get; init; } = "N";
    [JsonPropertyName("rangeText")] public string RangeText { get; init; } = "";

    [JsonPropertyName("cruiseControlOn")] public bool CruiseControlOn { get; init; }
    [JsonPropertyName("cruiseControlKmh")] public float CruiseControlKmh { get; init; }

    [JsonPropertyName("fuelLiters")] public float FuelLiters { get; init; }
    [JsonPropertyName("fuelCapacity")] public float FuelCapacity { get; init; } = 600f;
    [JsonPropertyName("fuelPercent")] public float FuelPercent { get; init; }
    [JsonPropertyName("fuelRangeKm")] public float FuelRangeKm { get; init; }
    [JsonPropertyName("fuelAvgConsumptionLPerKm")] public float FuelAvgConsumptionLPerKm { get; init; }
    [JsonPropertyName("fuelWarning")] public bool FuelWarning { get; init; }

    [JsonPropertyName("airPressurePsi")] public float AirPressurePsi { get; init; }
    [JsonPropertyName("airPressureWarning")] public bool AirPressureWarning { get; init; }
    [JsonPropertyName("airPressureEmergency")] public bool AirPressureEmergency { get; init; }

    [JsonPropertyName("oilPressurePsi")] public float OilPressurePsi { get; init; }
    [JsonPropertyName("oilPressureWarning")] public bool OilPressureWarning { get; init; }
    [JsonPropertyName("oilTempC")] public float OilTempC { get; init; }
    [JsonPropertyName("waterTempC")] public float WaterTempC { get; init; }
    [JsonPropertyName("waterTempWarning")] public bool WaterTempWarning { get; init; }
    [JsonPropertyName("batteryVoltage")] public float BatteryVoltage { get; init; }
    [JsonPropertyName("batteryWarning")] public bool BatteryWarning { get; init; }

    [JsonPropertyName("adBlueLiters")] public float AdBlueLiters { get; init; }
    [JsonPropertyName("adBlueCapacity")] public float AdBlueCapacity { get; init; } = 60f;
    [JsonPropertyName("adBlueWarning")] public bool AdBlueWarning { get; init; }

    [JsonPropertyName("parkingBrake")] public bool ParkingBrake { get; init; }
    [JsonPropertyName("motorBrake")] public bool MotorBrake { get; init; }
    [JsonPropertyName("retarderLevel")] public uint RetarderLevel { get; init; }
    [JsonPropertyName("electricOn")] public bool ElectricOn { get; init; }
    [JsonPropertyName("engineOn")] public bool EngineOn { get; init; }

    [JsonPropertyName("blinkerLeftActive")] public bool BlinkerLeftActive { get; init; }
    [JsonPropertyName("blinkerRightActive")] public bool BlinkerRightActive { get; init; }
    [JsonPropertyName("blinkerLeftOn")] public bool BlinkerLeftOn { get; init; }
    [JsonPropertyName("blinkerRightOn")] public bool BlinkerRightOn { get; init; }
    [JsonPropertyName("lightsHazard")] public bool LightsHazard { get; init; }
    [JsonPropertyName("lightsParking")] public bool LightsParking { get; init; }
    [JsonPropertyName("lightsBeamLow")] public bool LightsBeamLow { get; init; }
    [JsonPropertyName("lightsBeamHigh")] public bool LightsBeamHigh { get; init; }
    [JsonPropertyName("lightsBeacon")] public bool LightsBeacon { get; init; }

    [JsonPropertyName("differentialLock")] public bool DifferentialLock { get; init; }
    [JsonPropertyName("liftAxle")] public bool LiftAxle { get; init; }
    [JsonPropertyName("trailerLiftAxle")] public bool TrailerLiftAxle { get; init; }
    [JsonPropertyName("wipersOn")] public bool WipersOn { get; init; }
    [JsonPropertyName("windowsExposed")] public bool WindowsExposed { get; init; } = false;
    [JsonPropertyName("trailerAttached")] public bool TrailerAttached { get; init; }

    [JsonPropertyName("jobActive")] public bool JobActive { get; init; }
    [JsonPropertyName("cargoName")] public string CargoName { get; init; } = "";
    [JsonPropertyName("cargoMassKg")] public float CargoMassKg { get; init; }
    [JsonPropertyName("sourceCity")] public string SourceCity { get; init; } = "";
    [JsonPropertyName("sourceCompany")] public string SourceCompany { get; init; } = "";
    [JsonPropertyName("destCity")] public string DestCity { get; init; } = "";
    [JsonPropertyName("destCompany")] public string DestCompany { get; init; } = "";
    [JsonPropertyName("navDistanceKm")] public float NavDistanceKm { get; init; }
    [JsonPropertyName("navEtaMinutes")] public float NavEtaMinutes { get; init; }

    [JsonPropertyName("truckWearMaxPct")] public float TruckWearMaxPct { get; init; }
    [JsonPropertyName("trailerWearPct")] public float TrailerWearPct { get; init; }

    public static string FormatGearLabel(int displayedGear)
    {
        if (displayedGear < 0) return $"R{Math.Abs(displayedGear)}";
        if (displayedGear == 0) return "N";
        return $"A{displayedGear}";
    }
}

public sealed record TelemetryEnvelope(
    [property: JsonPropertyName("v")] int Version,
    [property: JsonPropertyName("type")] string Type,
    [property: JsonPropertyName("mode")] string Mode,
    [property: JsonPropertyName("seq")] ulong Sequence,
    [property: JsonPropertyName("ts")] long TimestampMs,
    [property: JsonPropertyName("data")] Dictionary<string, object?> Data
);

/// <summary>
/// Produces 30 Hz delta-compressed JSON payloads plus a full snapshot every 30 frames (~1 Hz).
/// </summary>
public sealed class DeltaTelemetryEncoder
{
    private Dictionary<string, object?>? _previous;
    private ulong _seq;
    private int _framesSinceSnapshot;
    private readonly int _snapshotIntervalFrames;

    public DeltaTelemetryEncoder(int snapshotIntervalFrames = 30)
    {
        _snapshotIntervalFrames = Math.Max(1, snapshotIntervalFrames);
    }

    public void Reset()
    {
        _previous = null;
        _framesSinceSnapshot = 0;
    }

    public TelemetryEnvelope EncodeNext(Ets2TelemetrySnapshot snapshot, long? timestampMs = null, bool forceSnapshot = false)
    {
        _seq++;
        long ts = timestampMs ?? DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var current = ToDictionary(snapshot);

        bool emitSnapshot = forceSnapshot || _previous is null || _framesSinceSnapshot >= _snapshotIntervalFrames;
        if (emitSnapshot)
        {
            _previous = current;
            _framesSinceSnapshot = 0;
            return new TelemetryEnvelope(1, "telemetry", "snapshot", _seq, ts, current);
        }

        var delta = new Dictionary<string, object?>(StringComparer.Ordinal);
        foreach (var (key, val) in current)
        {
            if (!_previous!.TryGetValue(key, out var prevVal) || !ValuesEqual(prevVal, val))
            {
                delta[key] = val;
            }
        }

        _previous = current;
        _framesSinceSnapshot++;
        return new TelemetryEnvelope(1, "telemetry", "delta", _seq, ts, delta);
    }

    public static Dictionary<string, object?> ToDictionary(Ets2TelemetrySnapshot s)
    {
        return new Dictionary<string, object?>(StringComparer.Ordinal)
        {
            ["sdkActive"] = s.SdkActive,
            ["paused"] = s.Paused,
            ["gameName"] = s.GameName,
            ["gameTimeMinutes"] = s.GameTimeMinutes,
            ["nextRestStopMinutes"] = s.NextRestStopMinutes,
            ["speedMps"] = MathF.Round(s.SpeedMps, 2),
            ["speedKmh"] = MathF.Round(s.SpeedKmh, 1),
            ["speedMph"] = MathF.Round(s.SpeedMph, 1),
            ["speedLimitKmh"] = MathF.Round(s.SpeedLimitKmh, 0),
            ["rpm"] = MathF.Round(s.Rpm, 0),
            ["rpmMax"] = MathF.Round(s.RpmMax, 0),
            ["rpmRedline"] = s.RpmRedline,
            ["gear"] = s.Gear,
            ["gearRaw"] = s.GearRaw,
            ["gearLabel"] = s.GearLabel,
            ["rangeText"] = s.RangeText,
            ["cruiseControlOn"] = s.CruiseControlOn,
            ["cruiseControlKmh"] = MathF.Round(s.CruiseControlKmh, 0),
            ["fuelLiters"] = MathF.Round(s.FuelLiters, 1),
            ["fuelCapacity"] = MathF.Round(s.FuelCapacity, 0),
            ["fuelPercent"] = MathF.Round(s.FuelPercent, 1),
            ["fuelRangeKm"] = MathF.Round(s.FuelRangeKm, 0),
            ["fuelAvgConsumptionLPerKm"] = MathF.Round(s.FuelAvgConsumptionLPerKm, 4),
            ["fuelWarning"] = s.FuelWarning,
            ["airPressurePsi"] = MathF.Round(s.AirPressurePsi, 1),
            ["airPressureWarning"] = s.AirPressureWarning,
            ["airPressureEmergency"] = s.AirPressureEmergency,
            ["oilPressurePsi"] = MathF.Round(s.OilPressurePsi, 1),
            ["oilPressureWarning"] = s.OilPressureWarning,
            ["oilTempC"] = MathF.Round(s.OilTempC, 1),
            ["waterTempC"] = MathF.Round(s.WaterTempC, 1),
            ["waterTempWarning"] = s.WaterTempWarning,
            ["batteryVoltage"] = MathF.Round(s.BatteryVoltage, 2),
            ["batteryWarning"] = s.BatteryWarning,
            ["adBlueLiters"] = MathF.Round(s.AdBlueLiters, 1),
            ["adBlueCapacity"] = MathF.Round(s.AdBlueCapacity, 0),
            ["adBlueWarning"] = s.AdBlueWarning,
            ["parkingBrake"] = s.ParkingBrake,
            ["motorBrake"] = s.MotorBrake,
            ["retarderLevel"] = s.RetarderLevel,
            ["electricOn"] = s.ElectricOn,
            ["engineOn"] = s.EngineOn,
            ["blinkerLeftActive"] = s.BlinkerLeftActive,
            ["blinkerRightActive"] = s.BlinkerRightActive,
            ["blinkerLeftOn"] = s.BlinkerLeftOn,
            ["blinkerRightOn"] = s.BlinkerRightOn,
            ["lightsHazard"] = s.LightsHazard,
            ["lightsParking"] = s.LightsParking,
            ["lightsBeamLow"] = s.LightsBeamLow,
            ["lightsBeamHigh"] = s.LightsBeamHigh,
            ["lightsBeacon"] = s.LightsBeacon,
            ["differentialLock"] = s.DifferentialLock,
            ["liftAxle"] = s.LiftAxle,
            ["trailerLiftAxle"] = s.TrailerLiftAxle,
            ["wipersOn"] = s.WipersOn,
            ["windowsExposed"] = s.WindowsExposed,
            ["trailerAttached"] = s.TrailerAttached,
            ["jobActive"] = s.JobActive,
            ["cargoName"] = s.CargoName,
            ["cargoMassKg"] = MathF.Round(s.CargoMassKg, 0),
            ["sourceCity"] = s.SourceCity,
            ["sourceCompany"] = s.SourceCompany,
            ["destCity"] = s.DestCity,
            ["destCompany"] = s.DestCompany,
            ["navDistanceKm"] = MathF.Round(s.NavDistanceKm, 1),
            ["navEtaMinutes"] = MathF.Round(s.NavEtaMinutes, 1),
            ["truckWearMaxPct"] = MathF.Round(s.TruckWearMaxPct, 1),
            ["trailerWearPct"] = MathF.Round(s.TrailerWearPct, 1)
        };
    }

    private static bool ValuesEqual(object? a, object? b)
    {
        if (ReferenceEquals(a, b)) return true;
        if (a is null || b is null) return false;
        return Equals(a, b);
    }
}

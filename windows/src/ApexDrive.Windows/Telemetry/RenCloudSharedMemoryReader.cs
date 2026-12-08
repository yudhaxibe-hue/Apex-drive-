using System.Reflection;
using ApexDrive.Core.Protocol;
using SCSSdkClient;
using SCSSdkClient.Object;

namespace ApexDrive.Windows.Telemetry;

/// <summary>
/// Reads RenCloud scs-sdk-plugin shared memory (Local\SCSTelemetry) via SCSSdkClient.
/// Uses resilient property resolution so minor SCSSdkClient NuGet revisions compile and map cleanly.
/// </summary>
public sealed class RenCloudSharedMemoryReader : IDisposable
{
    private SCSSdkTelemetry? _sdk;
    private readonly object _gate = new();
    private Ets2TelemetrySnapshot _latest = new() { SdkActive = false };

    public bool IsConnected => _sdk is not null && !_sdk.Error;
    public string StatusMessage { get; private set; } = "Waiting for Local\\SCSTelemetry";

    public void Start()
    {
        try
        {
            _sdk = new SCSSdkTelemetry(33);
            if (_sdk.Error)
            {
                StatusMessage = "SCSSdkClient reported initialization error (is scs-telemetry.dll installed?)";
                return;
            }
            _sdk.Data += OnTelemetryData;
            StatusMessage = "Listening on Local\\SCSTelemetry";
        }
        catch (Exception ex)
        {
            StatusMessage = $"SCSSdkTelemetry unavailable: {ex.Message}";
        }
    }

    public Ets2TelemetrySnapshot LatestSnapshot
    {
        get { lock (_gate) return _latest; }
    }

    private void OnTelemetryData(SCSTelemetry data, bool updated)
    {
        if (!updated || data is null) return;
        var mapped = MapFromSdk(data);
        lock (_gate)
        {
            _latest = mapped;
        }
        StatusMessage = mapped.SdkActive
            ? $"Live ({mapped.GameName}) — {mapped.SpeedKmh:F0} km/h"
            : "ETS2 running / waiting for SDK active";
    }

    private static Ets2TelemetrySnapshot MapFromSdk(SCSTelemetry data)
    {
        bool sdkActive = data.SdkActive;
        bool paused = data.Paused;
        string gameName = data.Game.ToString();

        object? common = GetProp(data, "CommonValues");
        object? truck = GetProp(data, "TruckValues");
        object? truckConst = GetProp(truck, "ConstantsValues");
        object? truckCurr = GetProp(truck, "CurrentValues");
        object? dash = GetProp(truckCurr, "DashboardValues");
        object? motor = GetProp(truckCurr, "MotorValues");
        object? gearVals = GetProp(motor, "GearValues");
        object? brakeVals = GetProp(motor, "BrakeValues");
        object? lights = GetProp(truckCurr, "LightsValues");
        object? warn = GetProp(dash, "WarningValues");
        object? damage = GetProp(truckCurr, "DamageValues");
        object? cap = GetProp(truckConst, "CapacityValues");
        object? motorConst = GetProp(truckConst, "MotorValues");
        object? fuelVal = GetProp(dash, "FuelValue");
        object? adBlueVal = GetProp(dash, "AdBlueValue") ?? GetProp(dash, "AdBlue");

        object? nav = GetProp(data, "NavigationValues");
        object? job = GetProp(data, "JobValues");
        object? cargo = GetProp(job, "CargoValues");
        object? trailer0 = GetFirstTrailer(GetProp(data, "TrailerValues"));
        object? trailerDmg = GetProp(trailer0, "DamageValues");

        float speedMps = ReadFloat(dash, "Speed");
        float rpm = ReadFloat(dash, "RPM");
        float rpmMax = MathF.Max(1500f, ReadFloat(motorConst, "EngineRpmMax"));
        int gearDash = ReadInt(dash, "GearDashboards");
        int gearRaw = ReadInt(gearVals, "Selected");
        float fuelLiters = ReadFloat(fuelVal, "Amount");
        float fuelCap = MathF.Max(1f, ReadFloat(cap, "Fuel"));
        float fuelRange = ReadFloat(fuelVal, "Range");
        float fuelAvg = ReadFloat(fuelVal, "AverageConsumption");
        float cruiseMps = ReadFloat(dash, "CruiseControlSpeed");

        float wearEngine = ReadFloat(damage, "Engine");
        float wearTrans = ReadFloat(damage, "Transmission");
        float wearCabin = ReadFloat(damage, "Cabin");
        float wearChassis = ReadFloat(damage, "Chassis");
        float wearWheels = ReadFloat(damage, "WheelsAvg", "Wheels");
        float maxTruckWear = MathF.Max(MathF.Max(wearEngine, wearTrans), MathF.Max(wearCabin, MathF.Max(wearChassis, wearWheels))) * 100f;

        float trailerWear = MathF.Max(ReadFloat(trailerDmg, "Cargo"), ReadFloat(trailerDmg, "Chassis")) * 100f;

        string cargoName = ReadString(cargo, "Name");
        float navDistM = ReadFloat(nav, "NavigationDistance", "EstimatedDistance");
        float navTimeS = ReadFloat(nav, "NavigationTime", "EstimatedTime");

        return new Ets2TelemetrySnapshot
        {
            SdkActive = sdkActive,
            Paused = paused,
            GameName = string.IsNullOrWhiteSpace(gameName) ? "ETS2" : gameName,
            GameTimeMinutes = (uint)Math.Max(0, ReadInt(common, "GameTime")),
            NextRestStopMinutes = ReadInt(common, "NextRestStop"),
            SpeedMps = speedMps,
            SpeedKmh = speedMps * 3.6f,
            SpeedMph = speedMps * 2.23694f,
            SpeedLimitKmh = ReadFloat(nav, "SpeedLimit") * 3.6f,
            Rpm = rpm,
            RpmMax = rpmMax,
            RpmRedline = rpm >= rpmMax * 0.88f,
            Gear = gearDash,
            GearRaw = gearRaw,
            GearLabel = Ets2TelemetrySnapshot.FormatGearLabel(gearDash),
            RangeText = gearDash > 6 ? "HIGH" : (gearDash > 0 ? "LOW" : (gearDash < 0 ? "REV" : "NEUT")),
            CruiseControlOn = ReadBool(dash, "CruiseControl"),
            CruiseControlKmh = cruiseMps * 3.6f,
            FuelLiters = fuelLiters,
            FuelCapacity = fuelCap,
            FuelPercent = Math.Clamp((fuelLiters / fuelCap) * 100f, 0f, 100f),
            FuelRangeKm = fuelRange,
            FuelAvgConsumptionLPerKm = fuelAvg,
            FuelWarning = ReadBool(warn, "FuelW", "Fuel"),
            AirPressurePsi = ReadFloat(warn, "AirPressure"),
            AirPressureWarning = ReadBool(warn, "AirPressureWarning"),
            AirPressureEmergency = ReadBool(warn, "AirPressureEmergency"),
            OilPressurePsi = ReadFloat(dash, "OilPressure"),
            OilPressureWarning = ReadBool(warn, "OilPressure"),
            OilTempC = ReadFloat(dash, "OilTemperature"),
            WaterTempC = ReadFloat(dash, "WaterTemperature"),
            WaterTempWarning = ReadBool(warn, "WaterTemperature"),
            BatteryVoltage = ReadFloat(dash, "BatteryVoltage"),
            BatteryWarning = ReadBool(warn, "BatteryVoltage"),
            AdBlueLiters = adBlueVal is float f ? f : ReadFloat(dash, "AdBlue"),
            AdBlueCapacity = MathF.Max(1f, ReadFloat(cap, "AdBlue")),
            AdBlueWarning = ReadBool(warn, "AdBlue"),
            ParkingBrake = ReadBool(brakeVals, "ParkingBrake"),
            MotorBrake = ReadBool(brakeVals, "MotorBrake"),
            RetarderLevel = (uint)Math.Max(0, ReadInt(brakeVals, "RetarderLevel")),
            ElectricOn = ReadBool(truckCurr, "ElectricEnabled"),
            EngineOn = ReadBool(truckCurr, "EngineEnabled"),
            BlinkerLeftActive = ReadBool(lights, "BlinkerLeftActive"),
            BlinkerRightActive = ReadBool(lights, "BlinkerRightActive"),
            BlinkerLeftOn = ReadBool(lights, "BlinkerLeftOn"),
            BlinkerRightOn = ReadBool(lights, "BlinkerRightOn"),
            LightsHazard = ReadBool(lights, "HazardWarningLights") || (ReadBool(lights, "BlinkerLeftActive") && ReadBool(lights, "BlinkerRightActive")),
            LightsParking = ReadBool(lights, "Parking"),
            LightsBeamLow = ReadBool(lights, "BeamLow"),
            LightsBeamHigh = ReadBool(lights, "BeamHigh"),
            LightsBeacon = ReadBool(lights, "Beacon"),
            DifferentialLock = ReadBool(truckCurr, "DifferentialLock"),
            LiftAxle = ReadBool(truckCurr, "LiftAxle"),
            TrailerLiftAxle = ReadBool(truckCurr, "TrailerLiftAxle"),
            WipersOn = ReadBool(dash, "Wipers"),
            WindowsExposed = false,
            TrailerAttached = ReadBool(trailer0, "Attached"),
            JobActive = !string.IsNullOrWhiteSpace(cargoName),
            CargoName = cargoName,
            CargoMassKg = ReadFloat(cargo, "Mass"),
            SourceCity = ReadString(job, "CitySource"),
            SourceCompany = ReadString(job, "CompanySource"),
            DestCity = ReadString(job, "CityDestination"),
            DestCompany = ReadString(job, "CompanyDestination"),
            NavDistanceKm = navDistM / 1000f,
            NavEtaMinutes = navTimeS / 60f,
            TruckWearMaxPct = maxTruckWear,
            TrailerWearPct = trailerWear
        };
    }

    private static object? GetFirstTrailer(object? trailersObj)
    {
        if (trailersObj is Array arr && arr.Length > 0) return arr.GetValue(0);
        return null;
    }

    private static object? GetProp(object? target, params string[] names)
    {
        if (target is null) return null;
        var type = target.GetType();
        foreach (string name in names)
        {
            var prop = type.GetProperty(name, BindingFlags.Public | BindingFlags.Instance);
            if (prop is not null) return prop.GetValue(target);
            var field = type.GetField(name, BindingFlags.Public | BindingFlags.Instance);
            if (field is not null) return field.GetValue(target);
        }
        return null;
    }

    private static float ReadFloat(object? target, params string[] names)
    {
        object? val = GetProp(target, names);
        if (val is null) return 0f;
        if (val is float f) return float.IsFinite(f) ? f : 0f;
        if (val is double d) return double.IsFinite(d) ? (float)d : 0f;
        object? nested = GetProp(val, "Value", "Kph", "Mps");
        if (nested is float nf) return float.IsFinite(nf) ? nf : 0f;
        if (nested is double nd) return double.IsFinite(nd) ? (float)nd : 0f;
        return 0f;
    }

    private static int ReadInt(object? target, params string[] names)
    {
        object? val = GetProp(target, names);
        if (val is null) return 0;
        if (val is int i) return i;
        if (val is uint u) return (int)u;
        object? nested = GetProp(val, "Value");
        if (nested is int ni) return ni;
        if (nested is uint nu) return (int)nu;
        return 0;
    }

    private static bool ReadBool(object? target, params string[] names)
    {
        object? val = GetProp(target, names);
        return val is bool b && b;
    }

    private static string ReadString(object? target, params string[] names)
    {
        object? val = GetProp(target, names);
        return val?.ToString() ?? "";
    }

    public void Dispose()
    {
        try { _sdk?.Dispose(); } catch { }
        _sdk = null;
    }
}

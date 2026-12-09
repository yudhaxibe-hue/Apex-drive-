using System.Buffers.Binary;
using System.IO;
using System.IO.MemoryMappedFiles;
using System.Text;
using ApexDrive.Core.Protocol;

namespace ApexDrive.Windows.Telemetry;

/// <summary>
/// Direct pure-.NET reader for RenCloud scs-sdk-plugin shared memory (Local\SCSTelemetry).
/// Byte offsets match RenCloud scs-telemetry-common.hpp (PLUGIN_REVID 12, 32 KB MMF).
/// Zero external NuGet dependency required.
/// </summary>
public sealed class RenCloudSharedMemoryReader : IDisposable
{
    private static readonly string[] MmfNames = ["Local\\SCSTelemetry", "Global\\SCSTelemetry"];
    private const int MmfSize = 32 * 1024;

    private readonly object _gate = new();
    private readonly byte[] _buffer = new byte[MmfSize];
    private MemoryMappedFile? _mmf;
    private MemoryMappedViewAccessor? _accessor;
    private string _activeMmfName = MmfNames[0];
    private Timer? _pollTimer;
    private Ets2TelemetrySnapshot _latest = new() { SdkActive = false };

    public bool IsConnected { get; private set; }
    public string StatusMessage { get; private set; } = "Waiting for Local\\SCSTelemetry / Global\\SCSTelemetry";

    public Ets2TelemetrySnapshot LatestSnapshot
    {
        get { lock (_gate) return _latest; }
    }

    public void Start()
    {
        Stop();
        _pollTimer = new Timer(_ => PollSharedMemory(), null, 0, 33);
    }

    public void Stop()
    {
        _pollTimer?.Dispose();
        _pollTimer = null;
        DisposeMapping();
    }

    private void PollSharedMemory()
    {
        try
        {
            if (_accessor is null)
            {
                foreach (string name in MmfNames)
                {
                    try
                    {
                        _mmf = MemoryMappedFile.OpenExisting(name, MemoryMappedFileRights.Read);
                        _accessor = _mmf.CreateViewAccessor(0, MmfSize, MemoryMappedFileAccess.Read);
                        _activeMmfName = name;
                        IsConnected = true;
                        break;
                    }
                    catch (FileNotFoundException)
                    {
                        DisposeMapping();
                    }
                }
                if (_accessor is null)
                {
                    throw new FileNotFoundException("SCSTelemetry shared memory not found.");
                }
            }

            _accessor.ReadArray(0, _buffer, 0, MmfSize);
            var mapped = ParseTelemetryMap(_buffer);
            lock (_gate)
            {
                _latest = mapped;
            }
            StatusMessage = mapped.SdkActive
                ? $"Live ({mapped.GameName} @ {_activeMmfName}) — {mapped.SpeedKmh:F0} km/h"
                : $"Shared memory open ({_activeMmfName}) / waiting for SDK active";
        }
        catch (FileNotFoundException)
        {
            IsConnected = false;
            DisposeMapping();
            lock (_gate) { _latest = new Ets2TelemetrySnapshot { SdkActive = false }; }
            StatusMessage = "Waiting for SCSTelemetry (install scs-telemetry.dll & start ETS2)";
        }
        catch (Exception ex)
        {
            IsConnected = false;
            DisposeMapping();
            StatusMessage = $"Shared memory read paused: {ex.Message}";
        }
    }

    public static Ets2TelemetrySnapshot ParseTelemetryMap(ReadOnlySpan<byte> b)
    {
        if (b.Length < 6200) return new Ets2TelemetrySnapshot { SdkActive = false };

        bool sdkActive = b[0] != 0;
        bool paused = b[4] != 0;
        uint gameId = ReadUInt32(b, 52);
        string gameName = gameId == 2 ? "ATS" : "ETS2";

        uint timeAbs = ReadUInt32(b, 64);
        uint retarderBrake = ReadUInt32(b, 108);
        int restStop = ReadInt32(b, 500);
        int gearRaw = ReadInt32(b, 504);
        int gearDash = ReadInt32(b, 508);

        float fuelCap = MathF.Max(1f, ReadFloat(b, 704));
        float adblueCap = MathF.Max(1f, ReadFloat(b, 712));
        float rpmMax = MathF.Max(1500f, ReadFloat(b, 740));
        float cargoMass = ReadFloat(b, 748);

        float speedMps = ReadFloat(b, 948);
        float rpm = ReadFloat(b, 952);
        float cruiseMps = ReadFloat(b, 988);
        float airPsi = ReadFloat(b, 992);
        float fuel = ReadFloat(b, 1000);
        float fuelAvg = ReadFloat(b, 1004);
        float fuelRange = ReadFloat(b, 1008);
        float adblue = ReadFloat(b, 1012);
        float oilPsi = ReadFloat(b, 1016);
        float oilTempC = ReadFloat(b, 1020);
        float waterTempC = ReadFloat(b, 1024);
        float battV = ReadFloat(b, 1028);

        float wearEngine = ReadFloat(b, 1036);
        float wearTrans = ReadFloat(b, 1040);
        float wearCabin = ReadFloat(b, 1044);
        float wearChassis = ReadFloat(b, 1048);
        float wearWheels = ReadFloat(b, 1052);
        float maxTruckWear = MathF.Max(MathF.Max(wearEngine, wearTrans), MathF.Max(wearCabin, MathF.Max(wearChassis, wearWheels))) * 100f;

        float routeDistM = ReadFloat(b, 1060);
        float routeTimeSec = ReadFloat(b, 1064);
        float speedLimitMps = ReadFloat(b, 1068);

        bool parkBrake = b[1566] != 0;
        bool motorBrake = b[1567] != 0;
        bool airWarn = b[1568] != 0;
        bool airEmerg = b[1569] != 0;
        bool fuelWarn = b[1570] != 0;
        bool adblueWarn = b[1571] != 0;
        bool oilWarn = b[1572] != 0;
        bool waterWarn = b[1573] != 0;
        bool battWarn = b[1574] != 0;
        bool electricOn = b[1575] != 0;
        bool engineOn = b[1576] != 0;
        bool wipersOn = b[1577] != 0;
        bool blinkLAct = b[1578] != 0;
        bool blinkRAct = b[1579] != 0;
        bool blinkLOn = b[1580] != 0;
        bool blinkROn = b[1581] != 0;
        bool lightPark = b[1582] != 0;
        bool lightLow = b[1583] != 0;
        bool lightHigh = b[1584] != 0;
        bool lightBeacon = b[1585] != 0;
        bool lightHazard = b[1588] != 0 || (blinkLAct && blinkRAct);
        bool cruiseOn = b[1589] != 0;
        bool diffLock = b[1608] != 0;
        bool liftAxle = b[1609] != 0;
        bool trailerLiftAxle = b[1611] != 0;

        string cargoName = ReadFixedCString(b, 2620, 64);
        string cityDst = ReadFixedCString(b, 2748, 64);
        string compDst = ReadFixedCString(b, 2876, 64);
        string citySrc = ReadFixedCString(b, 3004, 64);
        string compSrc = ReadFixedCString(b, 3132, 64);
        bool onJob = b[4300] != 0;

        bool trailerAttached = b[6080] != 0;
        float trlCargoDmg = ReadFloat(b, 6152);
        float trlChassisDmg = ReadFloat(b, 6156);
        float trlBodyDmg = ReadFloat(b, 6164);
        float trailerWear = MathF.Max(trlCargoDmg, MathF.Max(trlChassisDmg, trlBodyDmg)) * 100f;

        return new Ets2TelemetrySnapshot
        {
            SdkActive = sdkActive,
            Paused = paused,
            GameName = gameName,
            GameTimeMinutes = timeAbs,
            NextRestStopMinutes = restStop,
            SpeedMps = speedMps,
            SpeedKmh = speedMps * 3.6f,
            SpeedMph = speedMps * 2.23694f,
            SpeedLimitKmh = speedLimitMps * 3.6f,
            Rpm = rpm,
            RpmMax = rpmMax,
            RpmRedline = rpm >= rpmMax * 0.88f,
            Gear = gearDash,
            GearRaw = gearRaw,
            GearLabel = Ets2TelemetrySnapshot.FormatGearLabel(gearDash),
            RangeText = gearDash > 6 ? "HIGH" : (gearDash > 0 ? "LOW" : (gearDash < 0 ? "REV" : "NEUT")),
            CruiseControlOn = cruiseOn,
            CruiseControlKmh = cruiseMps * 3.6f,
            FuelLiters = fuel,
            FuelCapacity = fuelCap,
            FuelPercent = Math.Clamp((fuel / fuelCap) * 100f, 0f, 100f),
            FuelRangeKm = fuelRange,
            FuelAvgConsumptionLPerKm = fuelAvg,
            FuelWarning = fuelWarn,
            AirPressurePsi = airPsi,
            AirPressureWarning = airWarn,
            AirPressureEmergency = airEmerg,
            OilPressurePsi = oilPsi,
            OilPressureWarning = oilWarn,
            OilTempC = oilTempC,
            WaterTempC = waterTempC,
            WaterTempWarning = waterWarn,
            BatteryVoltage = battV,
            BatteryWarning = battWarn,
            AdBlueLiters = adblue,
            AdBlueCapacity = adblueCap,
            AdBlueWarning = adblueWarn,
            ParkingBrake = parkBrake,
            MotorBrake = motorBrake,
            RetarderLevel = retarderBrake,
            ElectricOn = electricOn,
            EngineOn = engineOn,
            BlinkerLeftActive = blinkLAct,
            BlinkerRightActive = blinkRAct,
            BlinkerLeftOn = blinkLOn,
            BlinkerRightOn = blinkROn,
            LightsHazard = lightHazard,
            LightsParking = lightPark,
            LightsBeamLow = lightLow,
            LightsBeamHigh = lightHigh,
            LightsBeacon = lightBeacon,
            DifferentialLock = diffLock,
            LiftAxle = liftAxle,
            TrailerLiftAxle = trailerLiftAxle,
            WipersOn = wipersOn,
            WindowsExposed = false,
            TrailerAttached = trailerAttached,
            JobActive = onJob || !string.IsNullOrWhiteSpace(cargoName),
            CargoName = cargoName,
            CargoMassKg = cargoMass,
            SourceCity = citySrc,
            SourceCompany = compSrc,
            DestCity = cityDst,
            DestCompany = compDst,
            NavDistanceKm = routeDistM / 1000f,
            NavEtaMinutes = routeTimeSec / 60f,
            TruckWearMaxPct = maxTruckWear,
            TrailerWearPct = trailerWear
        };
    }

    private static float ReadFloat(ReadOnlySpan<byte> b, int offset)
    {
        float v = BinaryPrimitives.ReadSingleLittleEndian(b.Slice(offset, 4));
        return float.IsFinite(v) ? v : 0f;
    }

    private static int ReadInt32(ReadOnlySpan<byte> b, int offset) =>
        BinaryPrimitives.ReadInt32LittleEndian(b.Slice(offset, 4));

    private static uint ReadUInt32(ReadOnlySpan<byte> b, int offset) =>
        BinaryPrimitives.ReadUInt32LittleEndian(b.Slice(offset, 4));

    private static string ReadFixedCString(ReadOnlySpan<byte> b, int offset, int maxLen)
    {
        var slice = b.Slice(offset, maxLen);
        int zeroIdx = slice.IndexOf((byte)0);
        if (zeroIdx >= 0) slice = slice.Slice(0, zeroIdx);
        return Encoding.UTF8.GetString(slice).Trim();
    }

    private void DisposeMapping()
    {
        try { _accessor?.Dispose(); } catch { }
        try { _mmf?.Dispose(); } catch { }
        _accessor = null;
        _mmf = null;
    }

    public void Dispose()
    {
        Stop();
    }
}

using System.Net.Http;
using System.Text.Json;
using ApexDrive.Core.Protocol;

namespace ApexDrive.Windows.Telemetry;

/// <summary>
/// Stage-1 optional telemetry relay reader for Funbit ets2-telemetry-server / JAGFx dashboard REST API.
/// </summary>
public sealed class FunbitRelayReader : IDisposable
{
    private readonly HttpClient _http = new() { Timeout = TimeSpan.FromMilliseconds(350) };
    private readonly Uri _endpoint;

    public FunbitRelayReader(string url = "http://127.0.0.1:25555/api/ets2/telemetry")
    {
        _endpoint = new Uri(url);
    }

    public async Task<Ets2TelemetrySnapshot?> PollOnceAsync(CancellationToken ct = default)
    {
        try
        {
            using var resp = await _http.GetAsync(_endpoint, ct).ConfigureAwait(false);
            if (!resp.IsSuccessStatusCode) return null;
            await using var stream = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false);
            using var doc = await JsonDocument.ParseAsync(stream, cancellationToken: ct).ConfigureAwait(false);
            var root = doc.RootElement;

            var game = GetObj(root, "game");
            var truck = GetObj(root, "truck");
            var trailer = GetObj(root, "trailer");
            var job = GetObj(root, "job");
            var nav = GetObj(root, "navigation");

            bool connected = GetBool(game, "connected");
            float speedKmh = GetFloat(truck, "speed"); // Funbit reports km/h in many builds; VERIFY against fork
            float speedMps = speedKmh / 3.6f;
            float rpm = GetFloat(truck, "engineRpm");
            float rpmMax = MathF.Max(1500f, GetFloat(truck, "engineRpmMax"));
            int gear = GetInt(truck, "displayedGear");
            float fuel = GetFloat(truck, "fuel");
            float fuelCap = MathF.Max(1f, GetFloat(truck, "fuelCapacity"));

            return new Ets2TelemetrySnapshot
            {
                SdkActive = connected,
                Paused = GetBool(game, "paused"),
                GameName = GetStr(game, "gameName", "ETS2"),
                SpeedMps = speedMps,
                SpeedKmh = speedKmh,
                SpeedMph = speedMps * 2.23694f,
                SpeedLimitKmh = GetFloat(nav, "speedLimit"),
                Rpm = rpm,
                RpmMax = rpmMax,
                RpmRedline = rpm >= rpmMax * 0.88f,
                Gear = gear,
                GearRaw = GetInt(truck, "gear"),
                GearLabel = Ets2TelemetrySnapshot.FormatGearLabel(gear),
                CruiseControlOn = GetBool(truck, "cruiseControlOn"),
                CruiseControlKmh = GetFloat(truck, "cruiseControlSpeed"),
                FuelLiters = fuel,
                FuelCapacity = fuelCap,
                FuelPercent = Math.Clamp((fuel / fuelCap) * 100f, 0f, 100f),
                FuelWarning = GetBool(truck, "fuelWarning"),
                AirPressurePsi = GetFloat(truck, "airPressure"),
                AirPressureWarning = GetBool(truck, "airPressureWarning"),
                AirPressureEmergency = GetBool(truck, "airPressureEmergency"),
                OilPressurePsi = GetFloat(truck, "oilPressure"),
                OilPressureWarning = GetBool(truck, "oilPressureWarning"),
                OilTempC = GetFloat(truck, "oilTemperature"),
                WaterTempC = GetFloat(truck, "waterTemperature"),
                WaterTempWarning = GetBool(truck, "waterTemperatureWarning"),
                BatteryVoltage = GetFloat(truck, "batteryVoltage"),
                BatteryWarning = GetBool(truck, "batteryVoltageWarning"),
                AdBlueLiters = GetFloat(truck, "adblue"),
                AdBlueCapacity = MathF.Max(1f, GetFloat(truck, "adblueCapacity")),
                AdBlueWarning = GetBool(truck, "adblueWarning"),
                ParkingBrake = GetBool(truck, "parkBrake"),
                MotorBrake = GetBool(truck, "motorBrake"),
                RetarderLevel = (uint)Math.Max(0, GetInt(truck, "retarderBrake")),
                ElectricOn = GetBool(truck, "electricOn"),
                EngineOn = GetBool(truck, "engineOn"),
                BlinkerLeftActive = GetBool(truck, "blinkerLeftActive"),
                BlinkerRightActive = GetBool(truck, "blinkerRightActive"),
                BlinkerLeftOn = GetBool(truck, "blinkerLeftOn"),
                BlinkerRightOn = GetBool(truck, "blinkerRightOn"),
                LightsHazard = GetBool(truck, "lightsHazard"),
                LightsParking = GetBool(truck, "lightsParkingOn"),
                LightsBeamLow = GetBool(truck, "lightsBeamLowOn"),
                LightsBeamHigh = GetBool(truck, "lightsBeamHighOn"),
                LightsBeacon = GetBool(truck, "lightsBeaconOn"),
                WipersOn = GetBool(truck, "wipersOn"),
                WindowsExposed = false,
                TrailerAttached = GetBool(trailer, "attached"),
                JobActive = GetInt(job, "income") > 0 || !string.IsNullOrWhiteSpace(GetStr(trailer, "name")),
                CargoName = GetStr(trailer, "name"),
                CargoMassKg = GetFloat(trailer, "mass"),
                SourceCity = GetStr(job, "sourceCity"),
                SourceCompany = GetStr(job, "sourceCompany"),
                DestCity = GetStr(job, "destinationCity"),
                DestCompany = GetStr(job, "destinationCompany"),
                NavDistanceKm = GetFloat(nav, "estimatedDistance") / 1000f,
                TrailerWearPct = GetFloat(trailer, "wear") * 100f
            };
        }
        catch
        {
            return null;
        }
    }

    private static JsonElement GetObj(JsonElement root, string name) =>
        root.ValueKind == JsonValueKind.Object && root.TryGetProperty(name, out var el) ? el : default;

    private static bool GetBool(JsonElement el, string name) =>
        el.ValueKind == JsonValueKind.Object && el.TryGetProperty(name, out var p) && p.ValueKind == JsonValueKind.True;

    private static float GetFloat(JsonElement el, string name) =>
        el.ValueKind == JsonValueKind.Object && el.TryGetProperty(name, out var p) && p.TryGetSingle(out float v) ? v : 0f;

    private static int GetInt(JsonElement el, string name) =>
        el.ValueKind == JsonValueKind.Object && el.TryGetProperty(name, out var p) && p.TryGetInt32(out int v) ? v : 0;

    private static string GetStr(JsonElement el, string name, string fallback = "") =>
        el.ValueKind == JsonValueKind.Object && el.TryGetProperty(name, out var p) && p.ValueKind == JsonValueKind.String
            ? (p.GetString() ?? fallback)
            : fallback;

    public void Dispose() => _http.Dispose();
}

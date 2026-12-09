package com.apexdrive.core.transport

import org.json.JSONObject

enum class TelemetryOrigin(val badge: String) {
    SDK_NATIVE("SDK-native"),
    DERIVED("derived"),
    NOT_AVAILABLE("NOT AVAILABLE")
}

data class TelemetryFieldMeta(
    val key: String,
    val label: String,
    val origin: TelemetryOrigin,
    val sdkChannel: String,
    val siUnit: String
)

data class Ets2TelemetryState(
    val wsConnected: Boolean = false,
    val sdkActive: Boolean = false,
    val paused: Boolean = false,
    val gameName: String = "ETS2",
    val telemetrySource: String = "sdk",
    val transmissionMode: String = "simple_auto",
    val gameTimeMinutes: Int = 0,
    val nextRestStopMinutes: Int = 0,

    // SI internals (m/s, K, kPa, L, kg, m, L/km)
    val speedMps: Float = 0f,
    val speedLimitMps: Float = 0f,
    val cruiseControlMps: Float = 0f,
    val cruiseControlOn: Boolean = false,

    val rpm: Float = 0f,
    val rpmMax: Float = 2500f,
    val rpmRedline: Boolean = false,

    val gear: Int = 0,
    val gearRaw: Int = 0,
    val gearLabel: String = "N",
    val rangeText: String = "NEUT",

    val airPressureKpa: Float = 0f,
    val airPressureWarning: Boolean = false,
    val airPressureEmergency: Boolean = false,
    val oilPressureKpa: Float = 0f,
    val oilPressureWarning: Boolean = false,
    val oilTempK: Float = 273.15f,
    val waterTempK: Float = 273.15f,
    val waterTempWarning: Boolean = false,
    val batteryVoltage: Float = 0f,
    val batteryWarning: Boolean = false,

    val fuelLiters: Float = 0f,
    val fuelCapacityLiters: Float = 600f,
    val fuelPercent: Float = 0f,
    val fuelRangeM: Float = 0f,
    val fuelAvgConsumptionLPerKm: Float = 0f,
    val fuelWarning: Boolean = false,

    val adBlueLiters: Float = 0f,
    val adBlueCapacityLiters: Float = 60f,
    val adBlueWarning: Boolean = false,

    val parkingBrake: Boolean = false,
    val motorBrake: Boolean = false,
    val retarderLevel: Int = 0,
    val electricOn: Boolean = false,
    val engineOn: Boolean = false,

    val blinkerLeftActive: Boolean = false,
    val blinkerRightActive: Boolean = false,
    val blinkerLeftOn: Boolean = false,
    val blinkerRightOn: Boolean = false,
    val lightsHazard: Boolean = false,
    val lightsParking: Boolean = false,
    val lightsBeamLow: Boolean = false,
    val lightsBeamHigh: Boolean = false,
    val lightsBeacon: Boolean = false,

    val differentialLock: Boolean = false,
    val liftAxle: Boolean = false,
    val trailerLiftAxle: Boolean = false,
    val wipersOn: Boolean = false,
    val trailerAttached: Boolean = false,

    val jobActive: Boolean = false,
    val cargoName: String = "",
    val cargoMassKg: Float = 0f,
    val sourceCity: String = "",
    val sourceCompany: String = "",
    val destCity: String = "",
    val destCompany: String = "",
    val navDistanceM: Float = 0f,
    val navEtaMinutes: Float = 0f,
    val truckWearMaxPct: Float = 0f,
    val trailerWearPct: Float = 0f
)

object Ets2TelemetryCatalog {
    val fields: Map<String, TelemetryFieldMeta> = listOf(
        TelemetryFieldMeta("speedMps", "Speed", TelemetryOrigin.SDK_NATIVE, "DashboardValues.Speed", "m/s"),
        TelemetryFieldMeta("speedLimitMps", "Speed Limit", TelemetryOrigin.SDK_NATIVE, "NavigationValues.SpeedLimit", "m/s"),
        TelemetryFieldMeta("cruiseControlMps", "Cruise Target", TelemetryOrigin.SDK_NATIVE, "DashboardValues.CruiseControlSpeed", "m/s"),
        TelemetryFieldMeta("rpm", "Engine RPM", TelemetryOrigin.SDK_NATIVE, "DashboardValues.RPM", "rpm"),
        TelemetryFieldMeta("rpmMax", "Max RPM", TelemetryOrigin.SDK_NATIVE, "ConstantsValues.EngineRpmMax", "rpm"),
        TelemetryFieldMeta("airPressureKpa", "Air Brake Pressure", TelemetryOrigin.SDK_NATIVE, "WarningValues.AirPressure", "kPa"),
        TelemetryFieldMeta("oilPressureKpa", "Oil Pressure", TelemetryOrigin.SDK_NATIVE, "DashboardValues.OilPressure", "kPa"),
        TelemetryFieldMeta("oilTempK", "Oil Temp", TelemetryOrigin.SDK_NATIVE, "DashboardValues.OilTemperature", "K"),
        TelemetryFieldMeta("waterTempK", "Coolant Temp", TelemetryOrigin.SDK_NATIVE, "DashboardValues.WaterTemperature", "K"),
        TelemetryFieldMeta("batteryVoltage", "Battery", TelemetryOrigin.SDK_NATIVE, "DashboardValues.BatteryVoltage", "V"),
        TelemetryFieldMeta("fuelLiters", "Fuel Level", TelemetryOrigin.SDK_NATIVE, "FuelValue.Amount", "L"),
        TelemetryFieldMeta("fuelRangeM", "Fuel Range", TelemetryOrigin.SDK_NATIVE, "FuelValue.Range", "m"),
        TelemetryFieldMeta("fuelAvgConsumptionLPerKm", "Fuel Consumption", TelemetryOrigin.SDK_NATIVE, "FuelValue.AverageConsumption", "L/km"),
        TelemetryFieldMeta("adBlueLiters", "AdBlue", TelemetryOrigin.SDK_NATIVE, "DashboardValues.AdBlue", "L"),
        TelemetryFieldMeta("turboBoost", "Turbo Boost", TelemetryOrigin.NOT_AVAILABLE, "Not exposed by SCS SDK", "kPa"),
        TelemetryFieldMeta("cabinWindows", "Cabin Windows", TelemetryOrigin.NOT_AVAILABLE, "Not exposed by SCS SDK", "%")
    ).associateBy { it.key }
}

class DeltaTelemetryMerger {
    private val merged = JSONObject()
    private val minTracker = mutableMapOf<String, Float>()
    private val maxTracker = mutableMapOf<String, Float>()

    fun reset() {
        val keys = merged.keys().asSequence().toList()
        for (k in keys) merged.remove(k)
        minTracker.clear()
        maxTracker.clear()
    }

    fun applyMessage(rawJson: String, wsConnected: Boolean): Ets2TelemetryState? {
        val root = try { JSONObject(rawJson) } catch (_: Exception) { return null }
        if (root.optInt("v", 0) != 1 || root.optString("type") != "telemetry") return null
        val data = root.optJSONObject("data") ?: return null
        val mode = root.optString("mode", "delta")

        if (mode == "snapshot") {
            val keys = merged.keys().asSequence().toList()
            for (k in keys) merged.remove(k)
        }
        val it = data.keys()
        while (it.hasNext()) {
            val key = it.next()
            merged.put(key, data.get(key))
        }

        val state = toState(merged, wsConnected)
        if (state.sdkActive) {
            recordMinMax("speedMps", state.speedMps)
            recordMinMax("rpm", state.rpm)
            recordMinMax("airPressureKpa", state.airPressureKpa)
            recordMinMax("oilPressureKpa", state.oilPressureKpa)
            recordMinMax("waterTempK", state.waterTempK)
            recordMinMax("batteryVoltage", state.batteryVoltage)
            recordMinMax("fuelAvgConsumptionLPerKm", state.fuelAvgConsumptionLPerKm)
        }
        return state
    }

    fun getMinMax(key: String): Pair<Float, Float>? {
        val lo = minTracker[key] ?: return null
        val hi = maxTracker[key] ?: return null
        return lo to hi
    }

    private fun recordMinMax(key: String, v: Float) {
        if (!v.isFinite()) return
        val curMin = minTracker[key]
        val curMax = maxTracker[key]
        minTracker[key] = if (curMin == null) v else minOf(curMin, v)
        maxTracker[key] = if (curMax == null) v else maxOf(curMax, v)
    }

    companion object {
        private const val PSI_TO_KPA = 6.894757f
        private const val C_TO_K = 273.15f

        fun toState(j: JSONObject, wsConnected: Boolean): Ets2TelemetryState {
            val speedMps = if (j.has("speedMps")) j.optDouble("speedMps", 0.0).toFloat()
            else (j.optDouble("speedKmh", 0.0).toFloat() / 3.6f)

            val speedLimitMps = if (j.has("speedLimitMps")) j.optDouble("speedLimitMps", 0.0).toFloat()
            else (j.optDouble("speedLimitKmh", 0.0).toFloat() / 3.6f)

            val cruiseMps = if (j.has("cruiseControlMps")) j.optDouble("cruiseControlMps", 0.0).toFloat()
            else (j.optDouble("cruiseControlKmh", 0.0).toFloat() / 3.6f)

            val airKpa = j.optDouble("airPressurePsi", 0.0).toFloat() * PSI_TO_KPA
            val oilKpa = j.optDouble("oilPressurePsi", 0.0).toFloat() * PSI_TO_KPA

            return Ets2TelemetryState(
                wsConnected = wsConnected,
                sdkActive = j.optBoolean("sdkActive", false),
                paused = j.optBoolean("paused", false),
                gameName = j.optString("gameName", "ETS2"),
                telemetrySource = j.optString("telemetrySource", "sdk"),
                transmissionMode = j.optString("transmissionMode", "simple_auto"),
                gameTimeMinutes = j.optInt("gameTimeMinutes", 0),
                nextRestStopMinutes = j.optInt("nextRestStopMinutes", 0),
                speedMps = speedMps,
                speedLimitMps = speedLimitMps,
                cruiseControlMps = cruiseMps,
                cruiseControlOn = j.optBoolean("cruiseControlOn", false),
                rpm = j.optDouble("rpm", 0.0).toFloat(),
                rpmMax = maxOf(1500f, j.optDouble("rpmMax", 2500.0).toFloat()),
                rpmRedline = j.optBoolean("rpmRedline", false),
                gear = j.optInt("gear", 0),
                gearRaw = j.optInt("gearRaw", 0),
                gearLabel = j.optString("gearLabel", "N"),
                rangeText = j.optString("rangeText", "NEUT"),
                airPressureKpa = airKpa,
                airPressureWarning = j.optBoolean("airPressureWarning", false),
                airPressureEmergency = j.optBoolean("airPressureEmergency", false),
                oilPressureKpa = oilKpa,
                oilPressureWarning = j.optBoolean("oilPressureWarning", false),
                oilTempK = j.optDouble("oilTempC", 0.0).toFloat() + C_TO_K,
                waterTempK = j.optDouble("waterTempC", 0.0).toFloat() + C_TO_K,
                waterTempWarning = j.optBoolean("waterTempWarning", false),
                batteryVoltage = j.optDouble("batteryVoltage", 0.0).toFloat(),
                batteryWarning = j.optBoolean("batteryWarning", false),
                fuelLiters = j.optDouble("fuelLiters", 0.0).toFloat(),
                fuelCapacityLiters = maxOf(1f, j.optDouble("fuelCapacity", 600.0).toFloat()),
                fuelPercent = j.optDouble("fuelPercent", 0.0).toFloat(),
                fuelRangeM = j.optDouble("fuelRangeKm", 0.0).toFloat() * 1000f,
                fuelAvgConsumptionLPerKm = j.optDouble("fuelAvgConsumptionLPerKm", 0.0).toFloat(),
                fuelWarning = j.optBoolean("fuelWarning", false),
                adBlueLiters = j.optDouble("adBlueLiters", 0.0).toFloat(),
                adBlueCapacityLiters = maxOf(1f, j.optDouble("adBlueCapacity", 60.0).toFloat()),
                adBlueWarning = j.optBoolean("adBlueWarning", false),
                parkingBrake = j.optBoolean("parkingBrake", false),
                motorBrake = j.optBoolean("motorBrake", false),
                retarderLevel = j.optInt("retarderLevel", 0),
                electricOn = j.optBoolean("electricOn", false),
                engineOn = j.optBoolean("engineOn", false),
                blinkerLeftActive = j.optBoolean("blinkerLeftActive", false),
                blinkerRightActive = j.optBoolean("blinkerRightActive", false),
                blinkerLeftOn = j.optBoolean("blinkerLeftOn", false),
                blinkerRightOn = j.optBoolean("blinkerRightOn", false),
                lightsHazard = j.optBoolean("lightsHazard", false),
                lightsParking = j.optBoolean("lightsParking", false),
                lightsBeamLow = j.optBoolean("lightsBeamLow", false),
                lightsBeamHigh = j.optBoolean("lightsBeamHigh", false),
                lightsBeacon = j.optBoolean("lightsBeacon", false),
                differentialLock = j.optBoolean("differentialLock", false),
                liftAxle = j.optBoolean("liftAxle", false),
                trailerLiftAxle = j.optBoolean("trailerLiftAxle", false),
                wipersOn = j.optBoolean("wipersOn", false),
                trailerAttached = j.optBoolean("trailerAttached", false),
                jobActive = j.optBoolean("jobActive", false),
                cargoName = j.optString("cargoName", ""),
                cargoMassKg = j.optDouble("cargoMassKg", 0.0).toFloat(),
                sourceCity = j.optString("sourceCity", ""),
                sourceCompany = j.optString("sourceCompany", ""),
                destCity = j.optString("destCity", ""),
                destCompany = j.optString("destCompany", ""),
                navDistanceM = j.optDouble("navDistanceKm", 0.0).toFloat() * 1000f,
                navEtaMinutes = j.optDouble("navEtaMinutes", 0.0).toFloat(),
                truckWearMaxPct = j.optDouble("truckWearMaxPct", 0.0).toFloat(),
                trailerWearPct = j.optDouble("trailerWearPct", 0.0).toFloat()
            )
        }
    }
}

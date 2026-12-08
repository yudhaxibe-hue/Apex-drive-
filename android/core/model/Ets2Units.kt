package com.apexdrive.core.model

enum class SpeedUnit(val label: String) { KMH("KM/H"), MPH("MPH") }
enum class TempUnit(val label: String) { C("°C"), F("°F"), K("K") }
enum class PressureUnit(val label: String) { BAR("bar"), KPA("kPa"), PSI("psi") }
enum class VolumeUnit(val label: String) { L("L"), GAL("gal") }
enum class MassUnit(val label: String) { KG("kg"), LBS("lbs") }
enum class DistanceUnit(val label: String) { KM("km"), MI("mi") }
enum class ConsumptionUnit(val label: String) { L100KM("L/100km"), MPG_US("MPG"), KML("km/L") }

data class UnitPreferences(
    val speed: SpeedUnit = SpeedUnit.KMH,
    val temp: TempUnit = TempUnit.C,
    val pressure: PressureUnit = PressureUnit.BAR,
    val volume: VolumeUnit = VolumeUnit.L,
    val mass: MassUnit = MassUnit.KG,
    val distance: DistanceUnit = DistanceUnit.KM,
    val consumption: ConsumptionUnit = ConsumptionUnit.L100KM
)

object Ets2Units {
    fun convertSpeed(mps: Float, unit: SpeedUnit): Float = when (unit) {
        SpeedUnit.KMH -> mps * 3.6f
        SpeedUnit.MPH -> mps * 2.2369363f
    }

    fun convertTemp(kelvin: Float, unit: TempUnit): Float = when (unit) {
        TempUnit.C -> kelvin - 273.15f
        TempUnit.F -> (kelvin - 273.15f) * 9f / 5f + 32f
        TempUnit.K -> kelvin
    }

    fun convertPressure(kpa: Float, unit: PressureUnit): Float = when (unit) {
        PressureUnit.BAR -> kpa / 100f
        PressureUnit.KPA -> kpa
        PressureUnit.PSI -> kpa * 0.14503774f
    }

    fun convertVolume(liters: Float, unit: VolumeUnit): Float = when (unit) {
        VolumeUnit.L -> liters
        VolumeUnit.GAL -> liters * 0.26417205f
    }

    fun convertMass(kg: Float, unit: MassUnit): Float = when (unit) {
        MassUnit.KG -> kg
        MassUnit.LBS -> kg * 2.2046226f
    }

    fun convertDistance(meters: Float, unit: DistanceUnit): Float = when (unit) {
        DistanceUnit.KM -> meters / 1000f
        DistanceUnit.MI -> meters / 1609.344f
    }

    fun convertFuelConsumption(litersPerKm: Float, unit: ConsumptionUnit): Float {
        if (litersPerKm <= 0f) return 0f
        return when (unit) {
            ConsumptionUnit.L100KM -> litersPerKm * 100f
            ConsumptionUnit.KML -> 1f / litersPerKm
            ConsumptionUnit.MPG_US -> 235.21458f / (litersPerKm * 100f)
        }
    }

    fun formatBinding(binding: String, siValue: Float?, units: UnitPreferences): Pair<String, String> {
        return when (binding) {
            "turboBoost" -> "NOT AVAILABLE" to "NO SDK"
            "cabinWindows" -> "NOT AVAILABLE" to "NO SDK"
            "speedMps", "speedLimitMps", "cruiseControlMps" -> {
                if (siValue == null) "--" to units.speed.label
                else "${convertSpeed(siValue, units.speed).toInt()}" to units.speed.label
            }
            "rpm" -> (siValue?.toInt()?.toString() ?: "--") to "RPM"
            "waterTempK", "oilTempK" -> {
                if (siValue == null) "--" to units.temp.label
                else "${convertTemp(siValue, units.temp).toInt()}" to units.temp.label
            }
            "airPressureKpa", "oilPressureKpa" -> {
                if (siValue == null) "--" to units.pressure.label
                else {
                    val v = convertPressure(siValue, units.pressure)
                    val s = if (units.pressure == PressureUnit.BAR) String.format("%.1f", v) else "${v.toInt()}"
                    s to units.pressure.label
                }
            }
            "fuelLiters", "adBlueLiters" -> {
                if (siValue == null) "--" to units.volume.label
                else "${convertVolume(siValue, units.volume).toInt()}" to units.volume.label
            }
            "fuelRangeM" -> {
                if (siValue == null) "--" to units.distance.label
                else "${convertDistance(siValue, units.distance).toInt()}" to units.distance.label
            }
            "fuelAvgConsumptionLPerKm" -> {
                if (siValue == null) "--" to units.consumption.label
                else String.format("%.1f", convertFuelConsumption(siValue, units.consumption)) to units.consumption.label
            }
            "batteryVoltage" -> (if (siValue == null) "--" else String.format("%.1f", siValue)) to "V"
            "cargoMassKg" -> {
                if (siValue == null) "--" to units.mass.label
                else "${convertMass(siValue, units.mass).toInt()}" to units.mass.label
            }
            "navDistanceM" -> {
                if (siValue == null) "--" to units.distance.label
                else "${convertDistance(siValue, units.distance).toInt()}" to units.distance.label
            }
            "truckWearMaxPct", "trailerWearPct" -> {
                (if (siValue == null) "--" else String.format("%.1f", siValue)) to "%"
            }
            else -> (siValue?.toInt()?.toString() ?: "--") to ""
        }
    }
}

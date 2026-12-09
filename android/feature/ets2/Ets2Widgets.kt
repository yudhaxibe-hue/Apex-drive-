package com.apexdrive.feature.ets2

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.haptics.HapticFeedbackController
import com.apexdrive.core.haptics.TactileControlType
import com.apexdrive.core.model.*
import com.apexdrive.core.transport.Ets2TelemetryCatalog
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.Ets2TelemetryState
import com.apexdrive.core.transport.TelemetryOrigin
import com.apexdrive.core.ui.ApexPalette
import com.apexdrive.core.ui.Ets2VectorIcons
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

fun parseHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        fallback
    }
}

fun readSiTelemetryValue(binding: String, t: Ets2TelemetryState): Float? {
    if (!t.sdkActive) return null
    return when (binding) {
        "speedMps" -> t.speedMps
        "speedLimitMps" -> t.speedLimitMps
        "cruiseControlMps" -> t.cruiseControlMps
        "rpm" -> t.rpm
        "rpmMax" -> t.rpmMax
        "airPressureKpa" -> t.airPressureKpa
        "oilPressureKpa" -> t.oilPressureKpa
        "oilTempK" -> t.oilTempK
        "waterTempK" -> t.waterTempK
        "batteryVoltage" -> t.batteryVoltage
        "fuelLiters" -> t.fuelLiters
        "fuelRangeM" -> t.fuelRangeM
        "fuelAvgConsumptionLPerKm" -> t.fuelAvgConsumptionLPerKm
        "adBlueLiters" -> t.adBlueLiters
        "cargoMassKg" -> t.cargoMassKg
        "navDistanceM" -> t.navDistanceM
        "truckWearMaxPct" -> t.truckWearMaxPct
        "trailerWearPct" -> t.trailerWearPct
        "turboBoost", "cabinWindows" -> null
        else -> null
    }
}

@Composable
fun AnalogDialWidget(
    title: String,
    binding: String,
    telemetry: Ets2TelemetryState,
    units: UnitPreferences,
    minVal: Float = 0f,
    maxVal: Float = 140f,
    needleColor: Color = Color(0xFFFF334B),
    accentColor: Color = Color(0xFF00E5FF),
    warnThreshold: Float? = null,
    warnBelow: Boolean = false,
    fillFraction: Float? = null,
    modifier: Modifier = Modifier
) {
    val meta = Ets2TelemetryCatalog.fields[binding]
    val isNotAvail = meta?.origin == TelemetryOrigin.NOT_AVAILABLE
    val siVal = readSiTelemetryValue(binding, telemetry)
    val (dispStr, unitStr) = if (isNotAvail) {
        "NOT AVAILABLE" to "NO SDK"
    } else {
        Ets2Units.formatBinding(binding, siVal, units)
    }

    val dispNum = when {
        isNotAvail || !telemetry.sdkActive || siVal == null -> 0f
        binding == "speedMps" -> Ets2Units.convertSpeed(siVal, units.speed)
        binding == "airPressureKpa" || binding == "oilPressureKpa" -> Ets2Units.convertPressure(siVal, units.pressure)
        binding == "waterTempK" || binding == "oilTempK" -> Ets2Units.convertTemp(siVal, units.temp)
        binding == "fuelLiters" -> Ets2Units.convertVolume(siVal, units.volume)
        else -> siVal
    }
    val effectiveMax = if (binding == "rpm" && telemetry.sdkActive) maxOf(minVal + 1f, telemetry.rpmMax) else maxOf(minVal + 1f, maxVal)
    val ratio = ((dispNum - minVal) / (effectiveMax - minVal)).coerceIn(0f, 1f)

    val isWarn = telemetry.sdkActive && !isNotAvail && (
        (warnThreshold != null && if (warnBelow) dispNum <= warnThreshold else dispNum >= warnThreshold) ||
            (binding == "rpm" && telemetry.rpmRedline) ||
            (binding == "airPressureKpa" && (telemetry.airPressureWarning || telemetry.airPressureEmergency)) ||
            (binding == "fuelLiters" && telemetry.fuelWarning)
        )

    val textMeasurer = rememberTextMeasurer()
    val hasDynamicRpmZones = binding == "rpm" && telemetry.sdkActive && telemetry.rpmMax > 0f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF131720))
            .border(1.5.dp, if (isWarn) Color(0xFFFF334B) else Color(0xFF2B3342), RoundedCornerShape(12.dp))
            .padding(8.dp)
    ) {
        Text(title, color = Color(0xFF8A96A8), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f).fillMaxWidth()) {
            Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
                val radius = min(size.width, size.height) * 0.44f
                val center = Offset(size.width / 2f, size.height / 2f)
                drawArc(
                    color = Color(0xFF232A38),
                    startAngle = 140f,
                    sweepAngle = 260f,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                )

                // Dynamic RPM Eco & Redline zones ONLY when telemetry reports rpmMax > 0
                if (hasDynamicRpmZones) {
                    val ecoStartRatio = 0.40f
                    val ecoSweepRatio = 0.20f
                    drawArc(
                        color = ApexPalette.GreenOk.copy(alpha = 0.55f),
                        startAngle = 140f + 260f * ecoStartRatio,
                        sweepAngle = 260f * ecoSweepRatio,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                        style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Butt)
                    )
                    val redStartRatio = ((warnThreshold ?: (effectiveMax * 0.88f)) - minVal) / (effectiveMax - minVal)
                    val clampedRed = redStartRatio.coerceIn(0.65f, 0.98f)
                    drawArc(
                        color = Color(0xFFFF334B).copy(alpha = 0.72f),
                        startAngle = 140f + 260f * clampedRed,
                        sweepAngle = 260f * (1f - clampedRed),
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                        style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Butt)
                    )
                }

                // Major & minor radial ticks + numeric scale labels
                val majorCount = 6
                val minorPerMajor = 2
                val totalSteps = majorCount * minorPerMajor
                for (i in 0..totalSteps) {
                    val f = i.toFloat() / totalSteps.toFloat()
                    val aDeg = 140f + 260f * f
                    val aRad = Math.toRadians(aDeg.toDouble())
                    val isMajor = i % minorPerMajor == 0
                    val outerR = radius * 0.90f
                    val innerR = radius * (if (isMajor) 0.74f else 0.82f)
                    drawLine(
                        color = if (isMajor) Color(0xFFB7C2D0) else Color(0xFF4B5568),
                        start = Offset(center.x + (cos(aRad) * innerR).toFloat(), center.y + (sin(aRad) * innerR).toFloat()),
                        end = Offset(center.x + (cos(aRad) * outerR).toFloat(), center.y + (sin(aRad) * outerR).toFloat()),
                        strokeWidth = (if (isMajor) 1.6f else 0.9f).dp.toPx()
                    )
                    if (isMajor && radius > 34.dp.toPx()) {
                        val rawVal = minVal + (effectiveMax - minVal) * f
                        val lbl = if (binding == "rpm") "${(rawVal / 100f).toInt()}" else "${rawVal.toInt()}"
                        val measured = textMeasurer.measure(
                            text = lbl,
                            style = TextStyle(color = Color(0xFF94A3B8), fontSize = 7.sp, fontFamily = FontFamily.Monospace)
                        )
                        val lblR = radius * 0.56f
                        val lx = center.x + (cos(aRad) * lblR).toFloat() - measured.size.width / 2f
                        val ly = center.y + (sin(aRad) * lblR).toFloat() - measured.size.height / 2f
                        drawText(measured, topLeft = Offset(lx, ly))
                    }
                }

                drawArc(
                    color = if (isWarn) Color(0xFFFF334B) else accentColor,
                    startAngle = 140f,
                    sweepAngle = 260f * ratio,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                )
                val angleDeg = 140f + 260f * ratio
                val rad = Math.toRadians(angleDeg.toDouble())
                val nx = center.x + (cos(rad) * radius * 0.80f).toFloat()
                val ny = center.y + (sin(rad) * radius * 0.80f).toFloat()
                drawLine(color = needleColor, start = center, end = Offset(nx, ny), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(color = Color(0xFFE2E8F0), radius = 4.dp.toPx(), center = center)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.align(Alignment.BottomCenter)) {
                Text(
                    dispStr,
                    color = if (isNotAvail) Color(0xFFFF9900) else Color.White,
                    fontSize = if (isNotAvail) 9.sp else 17.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                Text(unitStr, color = accentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun DigitalTileWidget(
    title: String,
    binding: String,
    telemetry: Ets2TelemetryState,
    units: UnitPreferences,
    minMax: Pair<Float, Float>? = null,
    accentColor: Color = Color(0xFF00E5FF),
    warnThreshold: Float? = null,
    warnBelow: Boolean = false,
    fillFraction: Float? = null,
    modifier: Modifier = Modifier
) {
    val meta = Ets2TelemetryCatalog.fields[binding]
    val origin = meta?.origin ?: TelemetryOrigin.NOT_AVAILABLE
    val siVal = readSiTelemetryValue(binding, telemetry)
    val (dispStr, unitStr) = Ets2Units.formatBinding(binding, siVal, units)

    val numVal = dispStr.toFloatOrNull()
    val isWarn = telemetry.sdkActive && origin != TelemetryOrigin.NOT_AVAILABLE &&
        warnThreshold != null && numVal != null &&
        (if (warnBelow) numVal <= warnThreshold else numVal >= warnThreshold)

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF131720))
            .border(1.5.dp, if (isWarn) Color(0xFFFF334B) else Color(0xFF283040), RoundedCornerShape(10.dp))
    ) {
        val density = LocalDensity.current
        val pad = (maxHeight * 0.08f).coerceIn(4.dp, 8.dp)
        val headerSp = with(density) { (maxHeight * 0.14f).coerceIn(8.dp, 10.dp).toSp() }
        val valueSp = with(density) {
            if (origin == TelemetryOrigin.NOT_AVAILABLE) 9.sp
            else (maxHeight * 0.28f).coerceIn(13.dp, 20.dp).toSp()
        }
        val unitSp = with(density) { (maxHeight * 0.13f).coerceIn(8.dp, 10.dp).toSp() }
        val subSp = with(density) { (maxHeight * 0.11f).coerceIn(7.dp, 8.dp).toSp() }

        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize().padding(pad)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    color = Color(0xFF8A96A8),
                    fontSize = headerSp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (origin == TelemetryOrigin.NOT_AVAILABLE) {
                    Text("N/A", color = Color(0xFFFF9900), fontSize = subSp, fontFamily = FontFamily.Monospace)
                }
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    dispStr,
                    color = if (origin == TelemetryOrigin.NOT_AVAILABLE) Color(0xFFFF9900) else Color.White,
                    fontSize = valueSp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(unitStr, color = accentColor, fontSize = unitSp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
            if (fillFraction != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFF1F2532))
                ) {
                    if (telemetry.sdkActive) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fillFraction.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(if (isWarn) Color(0xFFFF334B) else accentColor)
                        )
                    }
                }
            } else if (minMax != null && telemetry.sdkActive && origin != TelemetryOrigin.NOT_AVAILABLE) {
                val lo = Ets2Units.formatBinding(binding, minMax.first, units).first
                val hi = Ets2Units.formatBinding(binding, minMax.second, units).first
                Text(
                    "MIN $lo • MAX $hi",
                    color = Color(0xFF6C7789),
                    fontSize = subSp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun RpmLedBarWidget(
    telemetry: Ets2TelemetryState,
    ledCount: Int = 16,
    direction: String = "ltr",
    modifier: Modifier = Modifier
) {
    val count = ledCount.coerceIn(6, 24)
    val ratio = if (telemetry.sdkActive) (telemetry.rpm / telemetry.rpmMax.coerceAtLeast(1500f)).coerceIn(0f, 1f) else 0f
    val litCount = (ratio * count).toInt()
    val limiter = telemetry.sdkActive && (telemetry.rpmRedline || ratio >= 0.92f)

    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF10141C))
            .border(1.dp, if (limiter) Color(0xFFFF334B) else Color(0xFF283040), RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 5.dp)
    ) {
        for (i in 0 until count) {
            val posRatio: Float
            val isLit: Boolean
            when (direction) {
                "rtl" -> {
                    val rev = count - 1 - i
                    isLit = rev < litCount
                    posRatio = rev.toFloat() / (count - 1).coerceAtLeast(1)
                }
                "center-out" -> {
                    val mid = (count - 1) / 2f
                    val dist = kotlin.math.abs(i - mid) / mid.coerceAtLeast(1f)
                    isLit = dist <= ratio
                    posRatio = dist
                }
                else -> {
                    isLit = i < litCount
                    posRatio = i.toFloat() / (count - 1).coerceAtLeast(1)
                }
            }
            val color = when {
                !(telemetry.sdkActive && (isLit || limiter)) -> Color(0xFF1F2633)
                posRatio >= 0.85f -> Color(0xFFFF334B)
                posRatio >= 0.65f -> Color(0xFFFF9900)
                else -> Color(0xFF00E676)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(color)
            )
        }
    }
}

@Composable
fun GearDrivetrainWidget(telemetry: Ets2TelemetryState, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF131720))
            .border(1.dp, Color(0xFF283040), RoundedCornerShape(10.dp))
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Text(
            if (telemetry.sdkActive) telemetry.gearLabel else "--",
            color = Color(0xFFFF9900),
            fontSize = 23.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
        Text(
            when {
                telemetry.sdkActive -> telemetry.rangeText
                telemetry.wsConnected -> "LINKED"
                else -> "OFFLINE"
            },
            color = if (telemetry.wsConnected && !telemetry.sdkActive) ApexPalette.GreenOk else Color(0xFF8A96A8),
            fontSize = 8.5.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            PillTag("RET ${telemetry.retarderLevel}", telemetry.sdkActive && telemetry.retarderLevel > 0, Color(0xFFFF9900), fontSize = 7.sp, hPad = 3.dp, vPad = 1.dp)
            PillTag("E-BRK", telemetry.sdkActive && telemetry.motorBrake, Color(0xFFFF9900), fontSize = 7.sp, hPad = 3.dp, vPad = 1.dp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TelltaleBarWidget(telemetry: Ets2TelemetryState, modifier: Modifier = Modifier) {
    val active = telemetry.sdkActive
    val pills = listOf(
        Triple("L", active && telemetry.blinkerLeftOn, ApexPalette.GreenOk),
        Triple("R", active && telemetry.blinkerRightOn, ApexPalette.GreenOk),
        Triple("HAZ", active && telemetry.lightsHazard, ApexPalette.AmberGlow),
        Triple("PARK", active && telemetry.parkingBrake, ApexPalette.RedAlert),
        Triple("LOW", active && telemetry.lightsBeamLow, ApexPalette.GreenOk),
        Triple("HIGH", active && telemetry.lightsBeamHigh, ApexPalette.CyanTelemetry),
        Triple("BCN", active && telemetry.lightsBeacon, ApexPalette.AmberGlow),
        Triple("DIFF", active && telemetry.differentialLock, ApexPalette.AmberGlow),
        Triple("CC", active && telemetry.cruiseControlOn, ApexPalette.GreenOk),
        Triple("AIR!", active && (telemetry.airPressureWarning || telemetry.airPressureEmergency), ApexPalette.RedAlert),
        Triple("AXL", active && (telemetry.liftAxle || telemetry.trailerLiftAxle), ApexPalette.AmberGlow)
    )

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(ApexPalette.SlateSurface)
            .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(8.dp))
            .padding(horizontal = 5.dp, vertical = 3.dp)
    ) {
        val singleRow = maxHeight < 56.dp
        val density = LocalDensity.current
        val pillSp = with(density) { (if (singleRow) (maxHeight * 0.22f).coerceIn(6.dp, 8.dp) else 8.dp).toSp() }
        val chipVPad = if (singleRow) 1.dp else 2.dp
        val chipHPad = if (singleRow) 4.dp else 5.dp

        if (singleRow) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                pills.forEach { (label, isOn, color) ->
                    PillTag(label, isOn, color, fontSize = pillSp, hPad = chipHPad, vPad = chipVPad)
                }
            }
        } else {
            FlowRow(
                maxItemsInEachRow = 6,
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                modifier = Modifier.fillMaxWidth()
            ) {
                pills.forEach { (label, isOn, color) ->
                    PillTag(label, isOn, color, fontSize = pillSp, hPad = chipHPad, vPad = chipVPad)
                }
            }
        }
    }
}

@Composable
fun TripJobNavWidget(telemetry: Ets2TelemetryState, units: UnitPreferences, modifier: Modifier = Modifier) {
    val (massStr, massUnit) = Ets2Units.formatBinding("cargoMassKg", if (telemetry.sdkActive && telemetry.jobActive) telemetry.cargoMassKg else null, units)
    val (distStr, distUnit) = Ets2Units.formatBinding("navDistanceM", if (telemetry.sdkActive && telemetry.jobActive) telemetry.navDistanceM else null, units)
    val etaMin = telemetry.navEtaMinutes.toInt().coerceAtLeast(0)
    val restMin = telemetry.nextRestStopMinutes.coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF131720))
            .border(1.dp, Color(0xFF283040), RoundedCornerShape(10.dp))
    ) {
        val density = LocalDensity.current
        val pad = (maxHeight * 0.06f).coerceIn(4.dp, 8.dp)
        val titleSp = with(density) { (maxHeight * 0.13f).coerceIn(9.dp, 12.dp).toSp() }
        val routeSp = with(density) { (maxHeight * 0.11f).coerceIn(8.dp, 10.dp).toSp() }
        val metaSp = with(density) { (maxHeight * 0.095f).coerceIn(7.dp, 9.dp).toSp() }

        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize().padding(pad)
        ) {
            Text(
                if (!telemetry.sdkActive) "ETS2 Offline" else if (telemetry.jobActive) telemetry.cargoName else "Free Roam (No Job)",
                color = Color(0xFF00E5FF),
                fontSize = titleSp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (telemetry.sdkActive && telemetry.jobActive) "${telemetry.sourceCity} -> ${telemetry.destCity}" else "-- -> --",
                color = Color.White,
                fontSize = routeSp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "$massStr $massUnit • $distStr $distUnit • ETA ${etaMin / 60}h ${etaMin % 60}m",
                color = Color(0xFF9AA7B8),
                fontSize = metaSp,
                fontFamily = FontFamily.Monospace,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "REST ${restMin / 60}h ${restMin % 60}m • TRK ${String.format("%.1f", telemetry.truckWearMaxPct)}% • TRL ${String.format("%.1f", telemetry.trailerWearPct)}%",
                color = if (telemetry.truckWearMaxPct >= 50f) Color(0xFFFF9900) else Color(0xFF7E8B9B),
                fontSize = metaSp,
                fontFamily = FontFamily.Monospace,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PillTag(
    label: String,
    isOn: Boolean,
    activeColor: Color,
    fontSize: androidx.compose.ui.unit.TextUnit = 8.sp,
    hPad: Dp = 5.dp,
    vPad: Dp = 2.dp
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (isOn) activeColor.copy(alpha = 0.22f) else Color(0xFF171B24))
            .border(1.dp, if (isOn) activeColor else Color(0xFF262E3D), RoundedCornerShape(4.dp))
            .padding(horizontal = hPad, vertical = vPad)
    ) {
        Text(
            label,
            color = if (isOn) activeColor else Color(0xFF566275),
            fontSize = fontSize,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun Ets2ActionButton(
    actionDef: Ets2ActionDef,
    labelOverride: String? = null,
    iconOverride: String? = null,
    telemetry: Ets2TelemetryState,
    isPending: Boolean,
    telemetryClient: Ets2TelemetryClient,
    haptics: HapticFeedbackController,
    onBlockedFeedback: (String) -> Unit = {},
    minTouchSize: Dp = 64.dp,
    modifier: Modifier = Modifier
) {
    var confirmArmedUntil by remember { mutableLongStateOf(0L) }
    var isConfirmArmed by remember { mutableStateOf(false) }

    // Automatically reset safety confirmation after 3 seconds without polling UI frames
    LaunchedEffect(confirmArmedUntil) {
        val remaining = confirmArmedUntil - System.currentTimeMillis()
        if (remaining > 0L) {
            isConfirmArmed = true
            delay(remaining)
        }
        isConfirmArmed = false
    }

    val confirmedActive = telemetry.sdkActive && actionDef.telemetryActive(telemetry)

    val borderColor = when {
        isConfirmArmed -> ApexPalette.RedAlert
        confirmedActive && actionDef.isAlertColor -> ApexPalette.RedAlert
        confirmedActive -> ApexPalette.GreenOk
        else -> ApexPalette.BrushedBezel
    }
    val iconTint = when {
        isConfirmArmed -> ApexPalette.RedAlert
        confirmedActive && actionDef.isAlertColor -> ApexPalette.RedAlert
        confirmedActive -> ApexPalette.GreenOk
        else -> ApexPalette.AmberGlow
    }

    val currentTelemetry by rememberUpdatedState(telemetry)
    val currentIsPending by rememberUpdatedState(isPending)
    val currentOnBlockedFeedback by rememberUpdatedState(onBlockedFeedback)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minWidth = minTouchSize, minHeight = minTouchSize)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isConfirmArmed) Color(0xFF3E131A) else ApexPalette.SlateSurface)
            .border(1.5.dp, borderColor, RoundedCornerShape(10.dp))
            .pointerInput(actionDef.actionId) {
                detectTapGestures(
                    onPress = {
                        if (actionDef.mode == Ets2ButtonMode.MOMENTARY) {
                            haptics.triggerTactileControl(TactileControlType.DPAD)
                            telemetryClient.sendButtonEvent(actionDef.actionId, "press")
                            try {
                                tryAwaitRelease()
                            } finally {
                                telemetryClient.sendButtonEvent(actionDef.actionId, "release")
                            }
                        }
                    },
                    onLongPress = {
                        if (actionDef.mode == Ets2ButtonMode.LONG_PRESS) {
                            haptics.triggerTactileControl(TactileControlType.ENGINE_START)
                            telemetryClient.sendButtonEvent(actionDef.actionId, "tap")
                        }
                    },
                    onTap = {
                        when (actionDef.mode) {
                            Ets2ButtonMode.MOMENTARY -> Unit
                            Ets2ButtonMode.LONG_PRESS -> {
                                haptics.triggerTactileControl(TactileControlType.HEADLIGHTS)
                                telemetryClient.sendButtonEvent("ignition_toggle", "tap")
                            }
                            Ets2ButtonMode.CONFIRM_REQUIRED -> {
                                val latestTelemetry = currentTelemetry
                                val speedKmh = latestTelemetry.speedMps * 3.6f
                                if (actionDef.actionId == "trailer_attach" && latestTelemetry.sdkActive && speedKmh > 1.0f) {
                                    currentOnBlockedFeedback("Stop truck (<= 1 km/h) before detaching trailer")
                                    return@detectTapGestures
                                }
                                if (!isConfirmArmed) {
                                    confirmArmedUntil = System.currentTimeMillis() + 3000L
                                    haptics.triggerTactileControl(TactileControlType.TURN_SIGNAL)
                                } else {
                                    confirmArmedUntil = 0L
                                    isConfirmArmed = false
                                    haptics.triggerTactileControl(TactileControlType.HAZARD)
                                    telemetryClient.sendButtonEvent(actionDef.actionId, "tap")
                                }
                            }
                            Ets2ButtonMode.TOGGLE -> {
                                if (!currentIsPending) {
                                    haptics.triggerTactileControl(TactileControlType.DIFF_LOCK)
                                    telemetryClient.sendButtonEvent(actionDef.actionId, "toggle")
                                }
                            }
                            Ets2ButtonMode.TAP -> {
                                haptics.triggerTactileControl(TactileControlType.HEADLIGHTS)
                                telemetryClient.sendButtonEvent(actionDef.actionId, "tap")
                            }
                        }
                    }
                )
            }
            .padding(horizontal = 2.dp, vertical = 2.dp)
    ) {
        if (isPending) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = ApexPalette.CyanTelemetry,
                modifier = Modifier.size(12.dp).align(Alignment.TopEnd)
            )
        }
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            val density = LocalDensity.current
            val iconSize = (maxHeight * 0.34f).coerceIn(14.dp, 24.dp)
            val labelSp = with(density) { (maxHeight * 0.15f).coerceIn(8.dp, 10.dp).toSp() }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = Ets2VectorIcons.iconFor(iconOverride ?: actionDef.actionId),
                    contentDescription = labelOverride ?: actionDef.label,
                    tint = iconTint,
                    modifier = Modifier.size(iconSize)
                )
                Text(
                    text = if (isConfirmArmed) "TAP AGAIN" else (labelOverride ?: actionDef.label),
                    color = if (confirmedActive) Color.White else ApexPalette.TextPrimary,
                    fontSize = labelSp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

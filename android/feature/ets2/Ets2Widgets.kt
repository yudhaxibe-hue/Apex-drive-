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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
                    fontFamily = FontFamily.Monospace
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

    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF131720))
            .border(1.5.dp, if (isWarn) Color(0xFFFF334B) else Color(0xFF283040), RoundedCornerShape(10.dp))
            .padding(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, color = Color(0xFF8A96A8), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(origin.badge, color = Color(0xFF6B778A), fontSize = 8.sp, fontFamily = FontFamily.Monospace)
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                dispStr,
                color = if (origin == TelemetryOrigin.NOT_AVAILABLE) Color(0xFFFF9900) else Color.White,
                fontSize = if (origin == TelemetryOrigin.NOT_AVAILABLE) 10.sp else 18.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(unitStr, color = accentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        if (minMax != null && telemetry.sdkActive && origin != TelemetryOrigin.NOT_AVAILABLE) {
            val lo = Ets2Units.formatBinding(binding, minMax.first, units).first
            val hi = Ets2Units.formatBinding(binding, minMax.second, units).first
            Text(
                "MIN $lo • MAX $hi",
                color = Color(0xFF6C7789),
                fontSize = 8.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
        verticalArrangement = Arrangement.SpaceEvenly,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF131720))
            .border(1.dp, Color(0xFF283040), RoundedCornerShape(10.dp))
            .padding(6.dp)
    ) {
        Text(
            if (telemetry.sdkActive) telemetry.gearLabel else "--",
            color = Color(0xFFFF9900),
            fontSize = 30.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace
        )
        Text(
            if (telemetry.sdkActive) telemetry.rangeText else "OFFLINE",
            color = Color(0xFF8A96A8),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PillTag("RET ${telemetry.retarderLevel}", telemetry.sdkActive && telemetry.retarderLevel > 0, Color(0xFFFF9900))
            PillTag("ENG BRK", telemetry.sdkActive && telemetry.motorBrake, Color(0xFFFF9900))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TelltaleBarWidget(telemetry: Ets2TelemetryState, modifier: Modifier = Modifier) {
    val active = telemetry.sdkActive
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(ApexPalette.SlateSurface)
            .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 5.dp)
    ) {
        PillTag("L", active && telemetry.blinkerLeftOn, ApexPalette.GreenOk)
        PillTag("R", active && telemetry.blinkerRightOn, ApexPalette.GreenOk)
        PillTag("HAZ", active && telemetry.lightsHazard, ApexPalette.AmberGlow)
        PillTag("PARK", active && telemetry.parkingBrake, ApexPalette.RedAlert)
        PillTag("LOW", active && telemetry.lightsBeamLow, ApexPalette.GreenOk)
        PillTag("HIGH", active && telemetry.lightsBeamHigh, ApexPalette.CyanTelemetry)
        PillTag("BCN", active && telemetry.lightsBeacon, ApexPalette.AmberGlow)
        PillTag("DIFF", active && telemetry.differentialLock, ApexPalette.AmberGlow)
        PillTag("CC", active && telemetry.cruiseControlOn, ApexPalette.GreenOk)
        PillTag("AIR!", active && (telemetry.airPressureWarning || telemetry.airPressureEmergency), ApexPalette.RedAlert)
        PillTag("AXL", active && (telemetry.liftAxle || telemetry.trailerLiftAxle), ApexPalette.AmberGlow)
    }
}

@Composable
fun TripJobNavWidget(telemetry: Ets2TelemetryState, units: UnitPreferences, modifier: Modifier = Modifier) {
    val (massStr, massUnit) = Ets2Units.formatBinding("cargoMassKg", if (telemetry.sdkActive && telemetry.jobActive) telemetry.cargoMassKg else null, units)
    val (distStr, distUnit) = Ets2Units.formatBinding("navDistanceM", if (telemetry.sdkActive && telemetry.jobActive) telemetry.navDistanceM else null, units)
    val etaMin = telemetry.navEtaMinutes.toInt().coerceAtLeast(0)
    val restMin = telemetry.nextRestStopMinutes.coerceAtLeast(0)

    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF131720))
            .border(1.dp, Color(0xFF283040), RoundedCornerShape(10.dp))
            .padding(8.dp)
    ) {
        Text(
            if (!telemetry.sdkActive) "ETS2 Offline" else if (telemetry.jobActive) telemetry.cargoName else "Free Roam (No Job)",
            color = Color(0xFF00E5FF),
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            if (telemetry.sdkActive && telemetry.jobActive) "${telemetry.sourceCity} → ${telemetry.destCity}" else "-- → --",
            color = Color.White,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            "$massStr $massUnit • $distStr $distUnit • ETA ${etaMin / 60}h ${etaMin % 60}m",
            color = Color(0xFF9AA7B8),
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace
        )
        Text(
            "REST ${restMin / 60}h ${restMin % 60}m • TRK ${String.format("%.1f", telemetry.truckWearMaxPct)}% • TRL ${String.format("%.1f", telemetry.trailerWearPct)}%",
            color = if (telemetry.truckWearMaxPct >= 50f) Color(0xFFFF9900) else Color(0xFF7E8B9B),
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
fun PillTag(label: String, isOn: Boolean, activeColor: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (isOn) activeColor.copy(alpha = 0.22f) else Color(0xFF171B24))
            .border(1.dp, if (isOn) activeColor else Color(0xFF262E3D), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp)
    ) {
        Text(label, color = if (isOn) activeColor else Color(0xFF566275), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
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
            .padding(horizontal = 6.dp, vertical = 5.dp)
    ) {
        if (isPending) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = ApexPalette.CyanTelemetry,
                modifier = Modifier.size(12.dp).align(Alignment.TopEnd)
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Ets2VectorIcons.iconFor(iconOverride ?: actionDef.actionId),
                contentDescription = labelOverride ?: actionDef.label,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = if (isConfirmArmed) "TAP AGAIN" else (labelOverride ?: actionDef.label),
                color = if (confirmedActive) Color.White else ApexPalette.TextPrimary,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

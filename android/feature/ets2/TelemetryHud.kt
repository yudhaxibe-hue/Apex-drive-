package com.apexdrive.feature.ets2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.model.Ets2Units
import com.apexdrive.core.model.UnitPreferences
import com.apexdrive.core.transport.Ets2TelemetryState
import com.apexdrive.core.ui.ApexPalette

/**
 * Shared live telemetry HUD bound to :53537 state.
 * Never hardcodes truck limits (max RPM / speed range): reads dynamically from telemetry and units.
 */
@Composable
fun TelemetryHud(
    telemetry: Ets2TelemetryState,
    units: UnitPreferences,
    compact: Boolean = true,
    onPairClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val active = telemetry.sdkActive
    val (speedStr, speedUnit) = Ets2Units.formatBinding(
        "speedMps",
        if (active) telemetry.speedMps else null,
        units
    )
    val (fuelStr, fuelUnit) = Ets2Units.formatBinding(
        "fuelLiters",
        if (active) telemetry.fuelLiters else null,
        units
    )
    val fuelPctStr = if (active && telemetry.fuelCapacityLiters > 0f) {
        "${((telemetry.fuelLiters / telemetry.fuelCapacityLiters).coerceIn(0f, 1f) * 100f).toInt()}%"
    } else {
        "--%"
    }
    val gearStr = if (active && telemetry.gearLabel.isNotBlank()) telemetry.gearLabel else "--"
    val rpmFraction = if (active && telemetry.rpmMax > 0f) {
        (telemetry.rpm / telemetry.rpmMax).coerceIn(0f, 1f)
    } else {
        null
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF12151C))
            .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = if (compact) 4.dp else 7.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = speedStr,
                    color = if (active) Color.White else ApexPalette.TextSecondary,
                    fontSize = if (compact) 15.sp else 24.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1
                )
                Text(
                    text = speedUnit,
                    color = ApexPalette.CyanTelemetry,
                    fontSize = if (compact) 8.sp else 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(ApexPalette.AmberGlow.copy(alpha = 0.16f))
                    .border(1.dp, ApexPalette.AmberGlow.copy(alpha = 0.55f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            ) {
                Text(
                    text = gearStr,
                    color = ApexPalette.AmberGlow,
                    fontSize = if (compact) 10.sp else 13.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1
                )
            }

            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (active) "$fuelStr$fuelUnit ($fuelPctStr)" else "-- $fuelUnit",
                    color = ApexPalette.AmberGlow,
                    fontSize = if (compact) 9.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!active && onPairClick != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(ApexPalette.CyanTelemetry.copy(alpha = 0.14f))
                        .border(1.dp, ApexPalette.CyanTelemetry.copy(alpha = 0.55f), RoundedCornerShape(5.dp))
                        .clickable { onPairClick() }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("Pair", color = ApexPalette.CyanTelemetry, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        // Dynamic RPM bar (only rendered when telemetry provides engineRpmMax > 0)
        if (rpmFraction != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 3.dp else 5.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFF1F2532))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(rpmFraction)
                        .fillMaxHeight()
                        .background(if (telemetry.rpmRedline || rpmFraction >= 0.85f) ApexPalette.RedAlert else ApexPalette.GreenOk)
                )
            }
        }

        // Compact telltale strip
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            PillTag("L", active && telemetry.blinkerLeftOn, ApexPalette.GreenOk, fontSize = 7.sp, hPad = 4.dp, vPad = 1.dp)
            PillTag("R", active && telemetry.blinkerRightOn, ApexPalette.GreenOk, fontSize = 7.sp, hPad = 4.dp, vPad = 1.dp)
            PillTag("HAZ", active && telemetry.lightsHazard, ApexPalette.AmberGlow, fontSize = 7.sp, hPad = 4.dp, vPad = 1.dp)
            PillTag("PARK", active && telemetry.parkingBrake, ApexPalette.RedAlert, fontSize = 7.sp, hPad = 4.dp, vPad = 1.dp)
            PillTag("LOW", active && telemetry.lightsBeamLow, ApexPalette.GreenOk, fontSize = 7.sp, hPad = 4.dp, vPad = 1.dp)
            PillTag("CC", active && telemetry.cruiseControlOn, ApexPalette.GreenOk, fontSize = 7.sp, hPad = 4.dp, vPad = 1.dp)
            PillTag("AIR!", active && (telemetry.airPressureWarning || telemetry.airPressureEmergency), ApexPalette.RedAlert, fontSize = 7.sp, hPad = 4.dp, vPad = 1.dp)
        }
    }
}

@Composable
fun HybridMetricCard(
    title: String,
    binding: String,
    telemetry: Ets2TelemetryState,
    units: UnitPreferences,
    accentColor: Color,
    progressFraction: Float? = null,
    progressColor: Color = accentColor,
    modifier: Modifier = Modifier
) {
    val active = telemetry.sdkActive
    val siVal = readSiTelemetryValue(binding, telemetry)
    val (dispStr, unitStr) = Ets2Units.formatBinding(binding, if (active) siVal else null, units)

    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF131720))
            .border(1.5.dp, Color(0xFF283040), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Text(
            text = title,
            color = Color(0xFF8A96A8),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.align(Alignment.Start)
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = dispStr,
                color = if (active) Color.White else ApexPalette.TextSecondary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = unitStr,
                color = accentColor,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(bottom = 3.dp)
            )
        }
        if (progressFraction != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFF1F2532))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(progressColor)
                )
            }
        } else {
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
fun CruiseControlStrip(
    telemetry: Ets2TelemetryState,
    units: UnitPreferences,
    pendingButtons: Set<String>,
    telemetryClient: com.apexdrive.core.transport.Ets2TelemetryClient?,
    haptics: com.apexdrive.core.haptics.HapticFeedbackController,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val active = telemetry.sdkActive && telemetry.cruiseControlOn
    val targetText = if (active && telemetry.cruiseControlMps > 0.5f) {
        val (spd, _) = Ets2Units.formatBinding("cruiseControlMps", telemetry.cruiseControlMps, units)
        "CC $spd"
    } else {
        "CRUISE"
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        listOf(
            Triple("cruise_speed_down", "CC -", false),
            Triple("cruise_toggle", targetText, active),
            Triple("cruise_speed_up", "CC +", false),
            Triple("cruise_resume", "RES", false)
        ).forEach { (actionId, label, isOn) ->
            val pending = actionId in pendingButtons
            val actionType = if (actionId == "cruise_toggle") "toggle" else "tap"
            val accent = if (isOn) ApexPalette.GreenOk else ApexPalette.CyanTelemetry
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(if (actionId == "cruise_toggle") 1.35f else 1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (isOn) accent.copy(alpha = 0.22f) else Color(0xFF14171F))
                    .border(1.dp, if (isOn) accent else Color(0xFF2B313D), RoundedCornerShape(7.dp))
                    .clickable(enabled = !pending) {
                        haptics.triggerTactileControl(com.apexdrive.core.haptics.TactileControlType.HEADLIGHTS)
                        telemetryClient?.sendButtonEvent(actionId, actionType)
                    }
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = label,
                    color = if (isOn) accent else ApexPalette.TextPrimary,
                    fontSize = if (compact) 8.sp else 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = if (isOn) FontFamily.Monospace else FontFamily.Default,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

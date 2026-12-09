package com.apexdrive.feature.ets2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.model.UnitPreferences
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.Ets2TelemetryState
import com.apexdrive.core.ui.ApexPalette

@Composable
fun Ets2ClusterAndJobView(
    telemetry: Ets2TelemetryState,
    units: UnitPreferences,
    telemetryClient: Ets2TelemetryClient,
    onOpenConnectionAndQr: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxSize()
            .background(ApexPalette.MatteGridBg)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .alpha(if (telemetry.sdkActive) 1f else 0.78f)
    ) {
        if (!telemetry.sdkActive || telemetry.paused) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x28FF9E2C))
                    .border(1.dp, ApexPalette.AmberGlow, RoundedCornerShape(8.dp))
                    .then(if (onOpenConnectionAndQr != null) Modifier.clickable { onOpenConnectionAndQr() } else Modifier)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = if (telemetry.paused) Icons.Rounded.PauseCircle else Icons.Rounded.LinkOff,
                    contentDescription = null,
                    tint = ApexPalette.AmberGlow,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = when {
                        !telemetry.wsConnected -> "Telemetry (:53537) offline — pair Windows or Mac companion"
                        !telemetry.sdkActive -> "Sim offline — launch Euro Truck Simulator 2 / ATS"
                        else -> "SIMULATOR PAUSED"
                    },
                    color = ApexPalette.AmberGlow,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Row 1: Speedometer Dial + Center Gear/Telltales + Tachometer Dial
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1.28f)
                .fillMaxWidth()
        ) {
            AnalogDialWidget(
                title = "SPEED",
                binding = "speedMps",
                telemetry = telemetry,
                units = units,
                minVal = 0f,
                maxVal = if (units.speed.name == "MPH") 90f else 140f,
                needleColor = ApexPalette.RedAlert,
                accentColor = ApexPalette.CyanTelemetry,
                warnThreshold = if (units.speed.name == "MPH") 60f else 95f,
                modifier = Modifier.weight(0.95f).fillMaxHeight()
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1.25f).fillMaxHeight()
            ) {
                GearDrivetrainWidget(telemetry = telemetry, modifier = Modifier.weight(1f).fillMaxWidth())
                TelltaleBarWidget(telemetry = telemetry, modifier = Modifier.fillMaxWidth())
            }

            AnalogDialWidget(
                title = "TACHO",
                binding = "rpm",
                telemetry = telemetry,
                units = units,
                minVal = 0f,
                maxVal = telemetry.rpmMax,
                needleColor = ApexPalette.AmberGlow,
                accentColor = ApexPalette.GreenOk,
                warnThreshold = telemetry.rpmMax * 0.88f,
                modifier = Modifier.weight(0.95f).fillMaxHeight()
            )
        }

        // Row 2: Vitals & Trip/Job Computer
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .weight(0.72f)
                .fillMaxWidth()
        ) {
            DigitalTileWidget("FUEL", "fuelLiters", telemetry, units, telemetryClient.getMinMax("fuelLiters"), accentColor = ApexPalette.AmberGlow, warnThreshold = 80f, warnBelow = true, fillFraction = if (telemetry.fuelCapacityLiters > 0f) telemetry.fuelLiters / telemetry.fuelCapacityLiters else 0f, modifier = Modifier.weight(1f).fillMaxHeight())
            DigitalTileWidget("AIR", "airPressureKpa", telemetry, units, telemetryClient.getMinMax("airPressureKpa"), accentColor = ApexPalette.CyanTelemetry, warnThreshold = 5.5f, warnBelow = true, fillFraction = telemetry.airPressureKpa / 1000f, modifier = Modifier.weight(1f).fillMaxHeight())
            DigitalTileWidget("TEMP", "waterTempK", telemetry, units, telemetryClient.getMinMax("waterTempK"), accentColor = ApexPalette.GreenOk, warnThreshold = 105f, fillFraction = (telemetry.waterTempK - 273.15f) / 120f, modifier = Modifier.weight(1f).fillMaxHeight())
            DigitalTileWidget("VOLT", "batteryVoltage", telemetry, units, telemetryClient.getMinMax("batteryVoltage"), accentColor = ApexPalette.CyanTelemetry, warnThreshold = 23.5f, warnBelow = true, fillFraction = telemetry.batteryVoltage / 30f, modifier = Modifier.weight(1f).fillMaxHeight())
            DigitalTileWidget("CONS", "fuelAvgConsumptionLPerKm", telemetry, units, telemetryClient.getMinMax("fuelAvgConsumptionLPerKm"), accentColor = ApexPalette.AmberGlow, fillFraction = telemetry.fuelAvgConsumptionLPerKm / 0.8f, modifier = Modifier.weight(1f).fillMaxHeight())
            TripJobNavWidget(telemetry = telemetry, units = units, modifier = Modifier.weight(2.1f).fillMaxHeight())
        }
    }
}

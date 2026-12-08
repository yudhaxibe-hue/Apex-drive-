package com.apexdrive.feature.ets2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.model.UnitPreferences
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.Ets2TelemetryState

@Composable
fun Ets2ClusterAndJobView(
    telemetry: Ets2TelemetryState,
    units: UnitPreferences,
    telemetryClient: Ets2TelemetryClient,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0D1016))
            .padding(10.dp)
            .alpha(if (telemetry.sdkActive) 1f else 0.72f)
    ) {
        if (!telemetry.sdkActive || telemetry.paused) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x33FF9900))
                    .border(1.dp, Color(0xFFFF9900), RoundedCornerShape(8.dp))
                    .padding(vertical = 4.dp)
            ) {
                Text(
                    text = when {
                        !telemetry.wsConnected -> "ETS2 Telemetry (:53537) Disconnected — waiting for Windows companion"
                        !telemetry.sdkActive -> "ETS2 not detected — launch Euro Truck Simulator 2 with scs-telemetry.dll"
                        else -> "ETS2 PAUSED"
                    },
                    color = Color(0xFFFFC145),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Row 1: Speedometer Dial + Center Gear/Telltales + Tachometer Dial
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1.25f).fillMaxWidth()
        ) {
            AnalogDialWidget(
                title = "SPEEDOMETER",
                binding = "speedMps",
                telemetry = telemetry,
                units = units,
                minVal = 0f,
                maxVal = if (units.speed.name == "MPH") 90f else 140f,
                warnThreshold = if (units.speed.name == "MPH") 60f else 95f,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1.1f).fillMaxHeight()
            ) {
                GearDrivetrainWidget(telemetry = telemetry, modifier = Modifier.weight(1f).fillMaxWidth())
                TelltaleBarWidget(telemetry = telemetry, modifier = Modifier.fillMaxWidth())
            }

            AnalogDialWidget(
                title = "TACHOMETER",
                binding = "rpm",
                telemetry = telemetry,
                units = units,
                minVal = 0f,
                maxVal = telemetry.rpmMax,
                needleColor = Color(0xFFFF9900),
                accentColor = Color(0xFF00E676),
                warnThreshold = telemetry.rpmMax * 0.88f,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }

        // Row 2: Vitals & Trip/Job Computer
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(0.75f).fillMaxWidth()
        ) {
            DigitalTileWidget("FUEL", "fuelLiters", telemetry, units, telemetryClient.getMinMax("fuelLiters"), warnThreshold = 80f, warnBelow = true, modifier = Modifier.weight(1f).fillMaxHeight())
            DigitalTileWidget("AIR", "airPressureKpa", telemetry, units, telemetryClient.getMinMax("airPressureKpa"), warnThreshold = 5.5f, warnBelow = true, modifier = Modifier.weight(1f).fillMaxHeight())
            DigitalTileWidget("TEMP", "waterTempK", telemetry, units, telemetryClient.getMinMax("waterTempK"), warnThreshold = 105f, modifier = Modifier.weight(1f).fillMaxHeight())
            DigitalTileWidget("VOLT", "batteryVoltage", telemetry, units, telemetryClient.getMinMax("batteryVoltage"), warnThreshold = 23.5f, warnBelow = true, modifier = Modifier.weight(1f).fillMaxHeight())
            DigitalTileWidget("CONS", "fuelAvgConsumptionLPerKm", telemetry, units, telemetryClient.getMinMax("fuelAvgConsumptionLPerKm"), modifier = Modifier.weight(1f).fillMaxHeight())
            TripJobNavWidget(telemetry = telemetry, units = units, modifier = Modifier.weight(2f).fillMaxHeight())
        }
    }
}

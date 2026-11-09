package com.apexdrive.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.steering.ResponseCurveType
import com.apexdrive.core.steering.SteeringSettings

@Composable
fun SteeringSettingsScreen(
    currentSettings: SteeringSettings,
    onSaveSettings: (SteeringSettings) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var maxAngle by remember { mutableFloatStateOf(currentSettings.maxAngleDegrees) }
    var deadZone by remember { mutableFloatStateOf(currentSettings.deadZoneFraction) }
    var curveType by remember { mutableStateOf(currentSettings.responseCurve) }
    var smoothingMs by remember { mutableFloatStateOf(currentSettings.smoothingTimeConstantSeconds * 1000f) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xDD0B0D11))
    ) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF171A21))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "STEERING & PEDAL CALIBRATION",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                TextButton(onClick = onDismiss) {
                    Text("✕ Close", color = Color(0xFF90A4AE))
                }
            }

            // Max Lock Angle
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Max Steering Lock Angle", color = Color(0xFFCFD8DC), fontSize = 12.sp)
                    Text("${maxAngle.toInt()}°", color = Color(0xFF00E5FF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = maxAngle,
                    onValueChange = { maxAngle = it },
                    valueRange = 25f..90f,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFF00E5FF), activeTrackColor = Color(0xFF00B0FF))
                )
            }

            // Dead Zone
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Center Dead Zone", color = Color(0xFFCFD8DC), fontSize = 12.sp)
                    Text("${(deadZone * 100).toInt()}%", color = Color(0xFF00E5FF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = deadZone,
                    onValueChange = { deadZone = it },
                    valueRange = 0.0f..0.20f,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFF00E5FF), activeTrackColor = Color(0xFF00B0FF))
                )
            }

            // Response Curve Type
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Response Curve", color = Color(0xFFCFD8DC), fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { curveType = ResponseCurveType.LINEAR },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (curveType == ResponseCurveType.LINEAR) Color(0xFF00E5FF) else Color(0xFF262C36)
                        ),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text("Linear", color = if (curveType == ResponseCurveType.LINEAR) Color.Black else Color.White, fontSize = 11.sp)
                    }
                    Button(
                        onClick = { curveType = ResponseCurveType.PROGRESSIVE },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (curveType == ResponseCurveType.PROGRESSIVE) Color(0xFF00E5FF) else Color(0xFF262C36)
                        ),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text("Progressive", color = if (curveType == ResponseCurveType.PROGRESSIVE) Color.Black else Color.White, fontSize = 11.sp)
                    }
                }
            }

            // Smoothing filter
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Low-Pass Smoothing Constant", color = Color(0xFFCFD8DC), fontSize = 12.sp)
                    Text("${smoothingMs.toInt()} ms", color = Color(0xFF00E5FF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = smoothingMs,
                    onValueChange = { smoothingMs = it },
                    valueRange = 5f..100f,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFF00E5FF), activeTrackColor = Color(0xFF00B0FF))
                )
            }

            Button(
                onClick = {
                    onSaveSettings(
                        currentSettings.copy(
                            maxAngleDegrees = maxAngle,
                            deadZoneFraction = deadZone,
                            responseCurve = curveType,
                            smoothingTimeConstantSeconds = smoothingMs / 1000f
                        )
                    )
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00C853)),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text("Save & Apply Settings", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

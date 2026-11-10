package com.apexdrive.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.apexdrive.core.haptics.HapticSettings
import com.apexdrive.core.model.PedalCurveType
import com.apexdrive.core.model.PedalSettings
import com.apexdrive.core.steering.ResponseCurveType
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.transport.ConnectionTelemetry

@Composable
fun SteeringSettingsScreen(
    currentSettings: SteeringSettings,
    acceleratorSettings: PedalSettings,
    brakeSettings: PedalSettings,
    hapticSettings: HapticSettings = HapticSettings(),
    showSecondaryControls: Boolean,
    telemetry: ConnectionTelemetry,
    onCalibrateNow: () -> Unit,
    onSaveAll: (
        steeringSettings: SteeringSettings,
        accelSettings: PedalSettings,
        brakeSettings: PedalSettings,
        hapticSettings: HapticSettings,
        showSecondary: Boolean,
        targetHost: String,
        targetPort: Int
    ) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var hostInput by remember { mutableStateOf(telemetry.targetHost) }
    var portInput by remember { mutableStateOf(telemetry.targetPort.toString()) }

    var sensitivity by remember { mutableFloatStateOf(currentSettings.sensitivity) }
    var maxAngle by remember { mutableFloatStateOf(currentSettings.maxAngleDegrees) }
    var visualWheelLock by remember { mutableFloatStateOf(currentSettings.visualMaxWheelDegrees) }
    var deadZoneDeg by remember { mutableFloatStateOf(currentSettings.effectiveDeadZoneDegrees()) }
    var curveType by remember { mutableStateOf(currentSettings.responseCurve) }
    var smoothingMs by remember { mutableFloatStateOf(currentSettings.smoothingTimeConstantSeconds * 1000f) }
    var invertSteering by remember { mutableStateOf(currentSettings.invertDirection) }

    var accelSens by remember { mutableFloatStateOf(acceleratorSettings.sensitivity) }
    var accelCurve by remember { mutableStateOf(acceleratorSettings.responseCurve) }
    var brakeSens by remember { mutableFloatStateOf(brakeSettings.sensitivity) }
    var brakeCurve by remember { mutableStateOf(brakeSettings.responseCurve) }

    var hapticsEnabled by remember { mutableStateOf(hapticSettings.enabled) }
    var hapticIntensity by remember { mutableFloatStateOf(hapticSettings.intensityFraction) }
    var steeringTickInterval by remember { mutableFloatStateOf(hapticSettings.steeringTickIntervalDegrees) }
    var centerNotchEnabled by remember { mutableStateOf(hapticSettings.steeringCenterNotchEnabled) }
    var lockThudEnabled by remember { mutableStateOf(hapticSettings.steeringLockThudEnabled) }
    var pedalHapticsEnabled by remember { mutableStateOf(hapticSettings.pedalHapticsEnabled) }
    var controlsHapticsEnabled by remember { mutableStateOf(hapticSettings.controlsHapticsEnabled) }

    var showSecondary by remember { mutableStateOf(showSecondaryControls) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xE60B0D11))
            .padding(vertical = 12.dp, horizontal = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF17191E))
                .border(1.dp, Color(0xFF2B2F39), RoundedCornerShape(12.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "APEXDRIVE COCKPIT & CONNECTION",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                TextButton(onClick = onDismiss) {
                    Text("✕ Close", color = Color(0xFF90A4AE), fontSize = 12.sp)
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Connection Section
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF111317))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "MAC COMPANION WI-FI UDP (${if (telemetry.isConnected) "CONNECTED ${telemetry.rttMs}ms" else "LISTENING / WAITING"} • TX: ${telemetry.packetsSent})",
                        color = if (telemetry.isConnected) Color(0xFF00E676) else Color(0xFFFFB300),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = hostInput,
                            onValueChange = { hostInput = it },
                            label = { Text("Mac IPv4", fontSize = 10.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color(0xFFD0D6E0),
                                focusedBorderColor = Color(0xFF00E5FF),
                                unfocusedBorderColor = Color(0xFF2F3440)
                            ),
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = portInput,
                            onValueChange = { portInput = it.filter { c -> c.isDigit() } },
                            label = { Text("UDP Port", fontSize = 10.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color(0xFFD0D6E0),
                                focusedBorderColor = Color(0xFF00E5FF),
                                unfocusedBorderColor = Color(0xFF2F3440)
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Steering Section
                SliderRow("Steering Sensitivity", "${(sensitivity * 100).toInt()}%", sensitivity, 0.5f..2.0f) {
                    sensitivity = it
                }
                SliderRow("Physical Tilt Limit (Full Lock)", "±${maxAngle.toInt()}°", maxAngle, 25f..90f) {
                    maxAngle = it
                }
                SliderRow("Visual Wheel Lock", "±${visualWheelLock.toInt()}°", visualWheelLock, 90f..180f) {
                    visualWheelLock = it
                }
                SliderRow("Center Dead Zone", "±${String.format("%.1f", deadZoneDeg)}°", deadZoneDeg, 0.0f..8.0f) {
                    deadZoneDeg = it
                }
                SliderRow("Low-Pass Smoothing", "${smoothingMs.toInt()} ms", smoothingMs, 5f..100f) {
                    smoothingMs = it
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Steering Curve", color = Color(0xFFCFD8DC), fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CurveChip("Linear", curveType == ResponseCurveType.LINEAR) {
                            curveType = ResponseCurveType.LINEAR
                        }
                        CurveChip("Progressive", curveType == ResponseCurveType.PROGRESSIVE) {
                            curveType = ResponseCurveType.PROGRESSIVE
                        }
                    }
                }

                // Independent Pedals (Amendment 1.1 Section C)
                SliderRow("Accelerator Sensitivity", "${(accelSens * 100).toInt()}%", accelSens, 0.5f..1.5f) {
                    accelSens = it
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Accelerator Curve", color = Color(0xFFCFD8DC), fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CurveChip("Linear", accelCurve == PedalCurveType.LINEAR) {
                            accelCurve = PedalCurveType.LINEAR
                        }
                        CurveChip("Progressive", accelCurve == PedalCurveType.PROGRESSIVE) {
                            accelCurve = PedalCurveType.PROGRESSIVE
                        }
                    }
                }

                SliderRow("Brake Sensitivity", "${(brakeSens * 100).toInt()}%", brakeSens, 0.5f..1.5f) {
                    brakeSens = it
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Brake Curve", color = Color(0xFFCFD8DC), fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CurveChip("Linear", brakeCurve == PedalCurveType.LINEAR) {
                            brakeCurve = PedalCurveType.LINEAR
                        }
                        CurveChip("Progressive", brakeCurve == PedalCurveType.PROGRESSIVE) {
                            brakeCurve = PedalCurveType.PROGRESSIVE
                        }
                    }
                }

                // Dashboard Layout & Axis Polarity Options
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Invert Steering Direction", color = Color(0xFFCFD8DC), fontSize = 11.sp)
                    Switch(
                        checked = invertSteering,
                        onCheckedChange = { invertSteering = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF00E5FF))
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Show Secondary Vehicle Controls (Turn/PRND/Aux)", color = Color(0xFFCFD8DC), fontSize = 11.sp)
                    Switch(
                        checked = showSecondary,
                        onCheckedChange = { showSecondary = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF00E676))
                    )
                }

                // Universal DualSense-Inspired Haptics Section
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF111317))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "UNIVERSAL HAPTIC FEEDBACK (ALL GAMES)",
                            color = if (hapticsEnabled) Color(0xFF00E5FF) else Color(0xFF7D8594),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Switch(
                            checked = hapticsEnabled,
                            onCheckedChange = { hapticsEnabled = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF00E5FF))
                        )
                    }

                    if (hapticsEnabled) {
                        SliderRow(
                            label = "Haptic Intensity",
                            valueText = "${(hapticIntensity * 100).toInt()}%",
                            value = hapticIntensity,
                            range = 0.25f..1.0f
                        ) {
                            hapticIntensity = it
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Steering Detent Tick Interval", color = Color(0xFFCFD8DC), fontSize = 11.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(5f, 10f, 15f, 20f).forEach { interval ->
                                    CurveChip(
                                        title = "${interval.toInt()}°",
                                        selected = kotlin.math.abs(steeringTickInterval - interval) < 0.5f
                                    ) {
                                        steeringTickInterval = interval
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("0° Center Notch Tick (8ms)", color = Color(0xFFCFD8DC), fontSize = 11.sp)
                            Switch(
                                checked = centerNotchEnabled,
                                onCheckedChange = { centerNotchEnabled = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF00E5FF))
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("±Lock Double-Pulse Thud (30-40ms)", color = Color(0xFFCFD8DC), fontSize = 11.sp)
                            Switch(
                                checked = lockThudEnabled,
                                onCheckedChange = { lockThudEnabled = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF00E5FF))
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Gas & Brake Progressive Pedals", color = Color(0xFFCFD8DC), fontSize = 11.sp)
                            Switch(
                                checked = pedalHapticsEnabled,
                                onCheckedChange = { pedalHapticsEnabled = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF00E5FF))
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Shifter Clunks & Switch Clicks", color = Color(0xFFCFD8DC), fontSize = 11.sp)
                            Switch(
                                checked = controlsHapticsEnabled,
                                onCheckedChange = { controlsHapticsEnabled = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF00E5FF))
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onCalibrateNow,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("↺ Calibrate Centre", color = Color(0xFF00E676), fontSize = 12.sp)
                }
                Button(
                    onClick = {
                        val parsedPort = portInput.toIntOrNull()?.coerceIn(1024, 65535) ?: 53535
                        onSaveAll(
                            currentSettings.copy(
                                sensitivity = sensitivity,
                                maxAngleDegrees = maxAngle,
                                visualMaxWheelDegrees = visualWheelLock,
                                deadZoneDegrees = deadZoneDeg,
                                deadZoneFraction = null,
                                responseCurve = curveType,
                                smoothingTimeConstantSeconds = smoothingMs / 1000f,
                                invertDirection = invertSteering
                            ),
                            acceleratorSettings.copy(
                                sensitivity = accelSens,
                                responseCurve = accelCurve
                            ),
                            brakeSettings.copy(
                                sensitivity = brakeSens,
                                responseCurve = brakeCurve
                            ),
                            HapticSettings(
                                enabled = hapticsEnabled,
                                intensityFraction = hapticIntensity,
                                steeringTickIntervalDegrees = steeringTickInterval,
                                steeringCenterNotchEnabled = centerNotchEnabled,
                                steeringLockThudEnabled = lockThudEnabled,
                                pedalHapticsEnabled = pedalHapticsEnabled,
                                controlsHapticsEnabled = controlsHapticsEnabled
                            ),
                            showSecondary,
                            hostInput.trim().ifEmpty { telemetry.targetHost },
                            parsedPort
                        )
                        onDismiss()
                    },
                    modifier = Modifier.weight(1.3f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00C853)),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text("Save & Apply", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = Color(0xFFCFD8DC), fontSize = 11.sp)
            Text(valueText, color = Color(0xFF00E5FF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFF00E5FF),
                activeTrackColor = Color(0xFF00B0FF),
                inactiveTrackColor = Color(0xFF282D37)
            )
        )
    }
}

@Composable
private fun CurveChip(
    title: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Color(0xFF00E5FF) else Color(0xFF252A33)
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.height(28.dp)
    ) {
        Text(
            text = title,
            color = if (selected) Color.Black else Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

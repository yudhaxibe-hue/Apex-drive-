package com.apexdrive.feature.controller

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.model.*
import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.ProcessedSteering
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringSettings

/**
 * Main Landscape Racing Dashboard Screen derived from the user's reference image:
 * - Analog Brake Pedal on left
 * - Analog Gas Pedal on right
 * - Rotating sports steering wheel in center
 * - Secondary controls (D-Pad, Gear Selector, E-Brake, Headlights, Camera, Turn indicators)
 * - Calibration status & quick recalibration
 * - Lifecycle-safe pedal & steering neutralization
 */
@Composable
fun DashboardCockpitScreen(
    steeringEngine: SteeringEngine,
    currentRawOrientation: Quaternion,
    isConnectedToMac: Boolean = false,
    latencyMs: Int = 0,
    onStateUpdated: (ControllerState) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Controller state state holders
    var brakeValue by remember { mutableFloatStateOf(0.0f) }
    var gasValue by remember { mutableFloatStateOf(0.0f) }
    var secondaryState by remember { mutableStateOf(SecondaryControlsState()) }
    var isCalibrated by remember { mutableStateOf(steeringEngine.isCalibrated) }

    // Live steering processing
    val processedSteering = remember(currentRawOrientation, isCalibrated) {
        steeringEngine.processOrientation(
            currentOrientation = currentRawOrientation,
            timestampMs = System.currentTimeMillis()
        )
    }

    // Publish combined controller state whenever inputs change
    LaunchedEffect(processedSteering, brakeValue, gasValue, secondaryState) {
        val state = ControllerState(
            sessionId = "local-dev-session",
            sequenceNumber = System.currentTimeMillis(),
            timestampMs = System.currentTimeMillis(),
            steering = processedSteering.normalizedSteering,
            rawAngleDegrees = processedSteering.rawAngleDegrees,
            accelerator = gasValue,
            brake = brakeValue,
            handbrake = secondaryState.eBrakeEngaged,
            calibrationValid = processedSteering.isCalibrationValid,
            sensorValid = true,
            appActive = true
        )
        onStateUpdated(state)
    }

    // Automotive Cockpit Background (Dark carbon / charcoal texture)
    val backgroundBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF14171D),
            Color(0xFF0F1116),
            Color(0xFF0A0C0E)
        )
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundBrush)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // TOP STATUS BAR (Connection, Latency, Calibration, Settings)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Connection & Mac Status
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF181C23))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isConnectedToMac) Color(0xFF00E676) else Color(0xFFFF5252))
                )
                Text(
                    text = if (isConnectedToMac) "CONNECTED TO MAC ($latencyMs ms)" else "MAC SEARCHING...",
                    color = Color(0xFFC0CAD6),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }

            // Calibration Banner
            CalibrationOverlay(
                isCalibrated = isCalibrated,
                onCalibrateClicked = {
                    steeringEngine.calibrate(currentRawOrientation)
                    isCalibrated = true
                }
            )

            // Settings Entry Point
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1E222A))
                    .border(1.dp, Color(0xFF2E3542), CircleShape)
            ) {
                IconButton(onClick = onOpenSettings) {
                    Text(text = "⚙", color = Color(0xFFC4CFDC), fontSize = 14.sp)
                }
            }
        }

        // MAIN COCKPIT CONTROLS ROW
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // LEFT ZONE: Analog Brake Pedal + D-Pad + Aux Toggles
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Analog Brake Pedal (Amendment 1.1)
                AnalogPedalView(
                    pedalType = PedalType.BRAKE,
                    onValueChanged = { brakeValue = it }
                )

                // D-Pad and Aux vehicle toggles (Headlights, Camera)
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    DPadControl(onDirectionChanged = {
                        secondaryState = secondaryState.copy(dPadDirection = it)
                    })

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RoundIconButton(
                            iconSymbol = "💡",
                            isActive = secondaryState.headlightsOn,
                            onTapped = {
                                secondaryState = secondaryState.copy(headlightsOn = !secondaryState.headlightsOn)
                            }
                        )
                        RoundIconButton(
                            iconSymbol = "📷",
                            isActive = secondaryState.cameraViewToggle,
                            onTapped = {
                                secondaryState = secondaryState.copy(cameraViewToggle = !secondaryState.cameraViewToggle)
                            }
                        )
                    }

                    RoundIconButton(
                        iconSymbol = "⬅",
                        isActive = secondaryState.turnIndicatorLeft,
                        onTapped = {
                            secondaryState = secondaryState.copy(turnIndicatorLeft = !secondaryState.turnIndicatorLeft)
                        }
                    )
                }
            }

            // CENTER ZONE: Steering Wheel & Sensitivity Control
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                SteeringWheelView(
                    steeringAngleDegrees = processedSteering.rawAngleDegrees,
                    normalizedSteering = processedSteering.normalizedSteering,
                    isCalibrated = isCalibrated,
                    onHornTapped = {
                        secondaryState = secondaryState.copy(hornActive = !secondaryState.hornActive)
                    }
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Fine Sensitivity Slider Bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF161A20))
                        .padding(horizontal = 12.dp, vertical = 2.dp)
                ) {
                    Text("SENSITIVITY", color = Color(0xFF7E8B9B), fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                    var sens by remember { mutableFloatStateOf(steeringEngine.settings.sensitivity) }
                    Slider(
                        value = sens,
                        onValueChange = {
                            sens = it
                            steeringEngine.settings = steeringEngine.settings.copy(sensitivity = it)
                        },
                        valueRange = 0.5f..2.0f,
                        modifier = Modifier.width(130.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFF00E5FF),
                            activeTrackColor = Color(0xFF00B0FF),
                            inactiveTrackColor = Color(0xFF282F3B)
                        )
                    )
                    Text("${(sens * 100).toInt()}%", color = Color(0xFF00E5FF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }

            // RIGHT ZONE: Secondary Controls (Gear P/R/N/D, E-Brake) + Analog Gas Pedal
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Turn indicator right
                    RoundIconButton(
                        iconSymbol = "➡",
                        isActive = secondaryState.turnIndicatorRight,
                        onTapped = {
                            secondaryState = secondaryState.copy(turnIndicatorRight = !secondaryState.turnIndicatorRight)
                        }
                    )

                    // Gear Selector (P, R, N, D)
                    GearSelector(
                        activeGear = secondaryState.gear,
                        onGearSelected = { secondaryState = secondaryState.copy(gear = it) }
                    )

                    // E-Brake / Handbrake
                    EBrakeControl(
                        isEngaged = secondaryState.eBrakeEngaged,
                        onToggle = {
                            secondaryState = secondaryState.copy(eBrakeEngaged = !secondaryState.eBrakeEngaged)
                        }
                    )
                }

                // Analog Gas Pedal (Amendment 1.1)
                AnalogPedalView(
                    pedalType = PedalType.ACCELERATOR,
                    onValueChanged = { gasValue = it }
                )
            }
        }
    }
}

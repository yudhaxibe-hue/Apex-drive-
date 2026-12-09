package com.apexdrive.feature.controller

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.haptics.HapticFeedbackController
import com.apexdrive.core.haptics.HapticPedalId
import com.apexdrive.core.haptics.MechanicalControlType
import com.apexdrive.core.haptics.NoOpHapticFeedbackController
import com.apexdrive.core.haptics.TactileControlType
import com.apexdrive.core.model.*
import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.CockpitLayoutSettings
import com.apexdrive.core.steering.DriveLayoutStyle
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringInputMode
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.Ets2TelemetryState
import com.apexdrive.core.ui.ApexPalette
import com.apexdrive.feature.ets2.TelemetryHud
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Primary ApexDrive Physical Cockpit Screen.
 * Preserves the exact tactile charcoal grid aesthetic, brushed metal Brake/Gas pedals,
 * leather 3-spoke wheel + paddles, amber PRND selector, D-Pad, Turn indicators, Aux cluster, and E-Brake,
 * while ensuring zero component overlap across compact landscape displays and mutually exclusive steering modes.
 */
@Composable
fun DashboardCockpitScreen(
    steeringEngine: SteeringEngine,
    currentRawOrientation: Quaternion,
    isConnectedToMac: Boolean = false,
    targetHost: String = "",
    latencyMs: Int = 0,
    steeringSettings: SteeringSettings = steeringEngine.settings,
    acceleratorSettings: PedalSettings = PedalSettings(),
    brakeSettings: PedalSettings = PedalSettings(),
    showSecondaryControls: Boolean = true,
    cockpitLayoutSettings: CockpitLayoutSettings = CockpitLayoutSettings(),
    lifecyclePauseToken: Int = 0,
    externalCalibrationTick: Int = 0,
    hapticController: HapticFeedbackController = NoOpHapticFeedbackController,
    vehicleSpeedKmh: Float = 0f,
    ets2Telemetry: Ets2TelemetryState = Ets2TelemetryState(),
    unitPreferences: UnitPreferences = UnitPreferences(),
    ets2Client: Ets2TelemetryClient? = null,
    pendingButtons: Set<String> = emptySet(),
    showStatusPill: Boolean = false,
    secondaryStateOverride: SecondaryControlsState? = null,
    onSecondaryStateChanged: ((SecondaryControlsState) -> Unit)? = null,
    onStateUpdated: (ControllerState, SecondaryControlsState) -> Unit,
    onOpenSettings: () -> Unit,
    onInputModeSelected: ((SteeringInputMode) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var brakeValue by remember { mutableFloatStateOf(0.0f) }
    var gasValue by remember { mutableFloatStateOf(0.0f) }
    var internalSecondaryState by remember { mutableStateOf(SecondaryControlsState()) }
    val secondaryState = secondaryStateOverride ?: internalSecondaryState
    fun updateSecondaryState(next: SecondaryControlsState) {
        if (secondaryStateOverride != null && onSecondaryStateChanged != null) {
            onSecondaryStateChanged(next)
        } else {
            internalSecondaryState = next
            onSecondaryStateChanged?.invoke(next)
        }
    }
    var calibrationTick by remember { mutableIntStateOf(0) }
    var touchWheelNormalized by remember(steeringSettings.inputMode) { mutableFloatStateOf(0.0f) }
    var buttonLeftHeld by remember(steeringSettings.inputMode) { mutableStateOf(false) }
    var buttonRightHeld by remember(steeringSettings.inputMode) { mutableStateOf(false) }
    var buttonSteerNormalized by remember(steeringSettings.inputMode) { mutableFloatStateOf(0.0f) }

    val combinedCalTick = calibrationTick + externalCalibrationTick
    val isCalibrated = remember(combinedCalTick, currentRawOrientation) { steeringEngine.isCalibrated }

    // Ramp steering smoothly when STEER_BUTTONS mode is selected (mutually exclusive from Gyro / Touch Wheel)
    LaunchedEffect(steeringSettings.inputMode, buttonLeftHeld, buttonRightHeld) {
        if (steeringSettings.inputMode != SteeringInputMode.STEER_BUTTONS) {
            buttonSteerNormalized = 0f
            return@LaunchedEffect
        }
        while (isActive) {
            val targetDir = when {
                buttonLeftHeld && !buttonRightHeld -> -1f
                buttonRightHeld && !buttonLeftHeld -> 1f
                else -> 0f
            }
            val step = if (targetDir != 0f) 0.085f else 0.14f
            val delta = targetDir - buttonSteerNormalized
            buttonSteerNormalized = if (kotlin.math.abs(delta) <= step) {
                targetDir
            } else {
                (buttonSteerNormalized + kotlin.math.sign(delta) * step).coerceIn(-1f, 1f)
            }
            if (targetDir == 0f && buttonSteerNormalized == 0f) break
            delay(16L)
        }
    }

    // Lifecycle safety: neutralize pedals & momentary switches on pause
    LaunchedEffect(lifecyclePauseToken) {
        if (lifecyclePauseToken > 0) {
            brakeValue = 0f
            gasValue = 0f
            touchWheelNormalized = 0f
            buttonLeftHeld = false
            buttonRightHeld = false
            buttonSteerNormalized = 0f
            updateSecondaryState(ControllerStateMachine.reduce(secondaryState, ControllerAction.LifecyclePause))
            hapticController.pauseAndCancel()
        }
    }

    // Mutually exclusive steering evaluation
    val processedSteering = remember(
        currentRawOrientation,
        steeringSettings,
        combinedCalTick,
        touchWheelNormalized,
        buttonSteerNormalized,
        vehicleSpeedKmh
    ) {
        when (steeringSettings.inputMode) {
            SteeringInputMode.GYRO ->
                steeringEngine.processOrientation(
                    currentOrientation = currentRawOrientation,
                    timestampMs = System.currentTimeMillis(),
                    axisZ = SteeringEngine.ANDROID_DEVICE_AXIS_Z,
                    vehicleSpeedKmh = vehicleSpeedKmh
                )
            SteeringInputMode.TOUCH_WHEEL ->
                steeringEngine.processManualInput(touchWheelNormalized, vehicleSpeedKmh = vehicleSpeedKmh)
            SteeringInputMode.STEER_BUTTONS ->
                steeringEngine.processManualInput(buttonSteerNormalized, vehicleSpeedKmh = vehicleSpeedKmh)
        }
    }

    LaunchedEffect(
        processedSteering.rawAngleDegrees,
        processedSteering.visualWheelDegrees,
        processedSteering.isCalibrationValid,
        steeringSettings.inputMode
    ) {
        if (steeringSettings.inputMode == SteeringInputMode.GYRO) {
            hapticController.onSteeringUpdated(
                rawAngleDegrees = processedSteering.rawAngleDegrees,
                visualWheelDegrees = processedSteering.visualWheelDegrees,
                maxAngleDegrees = steeringSettings.maxAngleDegrees,
                deadZoneDegrees = steeringSettings.effectiveDeadZoneDegrees(),
                isCalibrated = processedSteering.isCalibrationValid
            )
        }
    }

    var wasAutoCancelArmed by remember { mutableStateOf(false) }
    LaunchedEffect(processedSteering.rawAngleDegrees, secondaryState.turnIndicator) {
        val next = ControllerStateMachine.reduce(
            secondaryState,
            ControllerAction.CheckAutoCancel(processedSteering.rawAngleDegrees)
        )
        if (next != secondaryState) {
            if (secondaryState.turnIndicator != TurnIndicatorState.OFF && next.turnIndicator == TurnIndicatorState.OFF) {
                hapticController.triggerTactileControl(TactileControlType.TURN_SIGNAL)
            }
            updateSecondaryState(next)
        }
        wasAutoCancelArmed = next.autoCancelArmed
    }

    val controllerState = remember(processedSteering, brakeValue, gasValue, secondaryState) {
        ControllerState(
            sessionId = "",
            sequenceNumber = 0L,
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
    }

    LaunchedEffect(controllerState, secondaryState) {
        onStateUpdated(controllerState, secondaryState)
    }

    fun dispatch(action: ControllerAction) {
        val prev = secondaryState
        val next = ControllerStateMachine.reduce(prev, action)
        updateSecondaryState(next)
        when (action) {
            is ControllerAction.SelectGear -> {
                hapticController.triggerMechanicalControl(MechanicalControlType.GEAR_SHIFT, changed = (next.gear != prev.gear))
                val gearCmd = when (action.gear) {
                    GearPosition.PARK -> "gear_park"
                    GearPosition.REVERSE -> "gear_reverse"
                    GearPosition.NEUTRAL -> "gear_neutral"
                    GearPosition.DRIVE -> "gear_drive"
                }
                ets2Client?.sendButtonEvent(gearCmd, "tap")
            }
            ControllerAction.ToggleEBrake ->
                hapticController.triggerMechanicalControl(MechanicalControlType.E_BRAKE, changed = true)
            ControllerAction.PressPaddleMinus, ControllerAction.PressPaddlePlus ->
                hapticController.triggerTactileControl(TactileControlType.PADDLE_SHIFT)
            is ControllerAction.PressDPad ->
                hapticController.triggerTactileControl(TactileControlType.DPAD)
            ControllerAction.PressHorn ->
                hapticController.triggerTactileControl(TactileControlType.HORN)
            ControllerAction.ToggleLeftIndicator, ControllerAction.ToggleRightIndicator ->
                hapticController.triggerTactileControl(TactileControlType.TURN_SIGNAL)
            ControllerAction.ToggleHazard ->
                hapticController.triggerTactileControl(TactileControlType.HAZARD)
            ControllerAction.ToggleHeadlights, ControllerAction.CycleHeadlights ->
                hapticController.triggerTactileControl(TactileControlType.HEADLIGHTS)
            ControllerAction.ToggleCamera ->
                hapticController.triggerTactileControl(TactileControlType.CAMERA)
            ControllerAction.ToggleFrontDiffLock, ControllerAction.ToggleRearDiffLock ->
                hapticController.triggerTactileControl(TactileControlType.DIFF_LOCK)
            ControllerAction.ToggleBonnet ->
                hapticController.triggerMechanicalControl(MechanicalControlType.BONNET_LATCH, changed = true)
            ControllerAction.ToggleEngineStart ->
                hapticController.triggerTactileControl(TactileControlType.ENGINE_START)
            else -> Unit
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(ApexPalette.MatteGridBg)
    ) {
        val w = maxWidth
        val h = maxHeight

        // Responsive proportional scale preserving physical spacing with zero overlap on 760x350 & 820x369dp
        val scaleW = w / 800.dp
        val scaleH = h / 348.dp
        val s = minOf(scaleW, scaleH).coerceIn(0.66f, 1.32f)
        val cx = w / 2f
        val cy = h / 2f

        // Subtle tactile precision calibration grid background matching original dark matte finish
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 28.dp.toPx()
            var x = 0f
            while (x <= size.width) {
                drawLine(Color(0xFF1F2227), Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.6.dp.toPx())
                x += step
            }
            var y = 0f
            while (y <= size.height) {
                drawLine(Color(0xFF1F2227), Offset(0f, y), Offset(size.width, y), strokeWidth = 0.6.dp.toPx())
                y += step
            }
        }

        // Optional standalone status pill (hidden by default inside ApexDriveShellScreen to avoid double header)
        if (showStatusPill) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xEE13161C))
                    .border(1.dp, Color(0xFF282D37), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isConnectedToMac) ApexPalette.GreenOk else ApexPalette.AmberGlow)
                )
                Text(
                    text = if (isConnectedToMac) "$targetHost • ${latencyMs}ms" else "DISCOVERING HOST",
                    color = ApexPalette.TextPrimary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF232730))
                        .clickable { onOpenSettings() }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text("SET", color = ApexPalette.CyanTelemetry, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        if (cockpitLayoutSettings.driveLayoutStyle == DriveLayoutStyle.TWO_THUMB) {
            val isGyroMode = steeringSettings.inputMode == SteeringInputMode.GYRO
            val useSideBySidePedals = !isGyroMode && !(steeringSettings.inputMode == SteeringInputMode.TOUCH_WHEEL && cockpitLayoutSettings.splitPedalsInWheelMode)
            val swapHands = cockpitLayoutSettings.swapHandsLeftHanded

            if (useSideBySidePedals) {
                val sidePedalW = (62.dp * s).coerceIn(52.dp, 68.dp)
                val sidePedalH = (h - 76.dp).coerceIn(110.dp, 200.dp)
                val clusterPad = 10.dp
                val pedalsStartX = if (swapHands) clusterPad else w - (sidePedalW * 2 + 8.dp + clusterPad)
                val steerStartX = if (swapHands) w - (184.dp + clusterPad) else clusterPad

                // Side-by-side BRAKE + GAS with independent PointerId multi-touch
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .offset(x = pedalsStartX, y = h - sidePedalH - 8.dp)
                        .testTag("two_thumb_pedals")
                ) {
                    AnalogPedalView(
                        pedalType = PedalType.BRAKE,
                        pedalSettings = brakeSettings,
                        resetToken = lifecyclePauseToken,
                        onValueChanged = { value -> brakeValue = value },
                        onHapticSample = { value, engaged -> hapticController.onPedalUpdated(HapticPedalId.BRAKE, value, engaged) },
                        modifier = Modifier.width(sidePedalW).height(sidePedalH).testTag("brake_pedal")
                    )
                    AnalogPedalView(
                        pedalType = PedalType.ACCELERATOR,
                        pedalSettings = acceleratorSettings,
                        resetToken = lifecyclePauseToken,
                        onValueChanged = { value -> gasValue = value },
                        onHapticSample = { value, engaged -> hapticController.onPedalUpdated(HapticPedalId.ACCELERATOR, value, engaged) },
                        modifier = Modifier.width(sidePedalW).height(sidePedalH).testTag("gas_pedal")
                    )
                }
                if (showSecondaryControls) {
                    GearSelector(
                        activeGear = secondaryState.gear,
                        onGearSelected = { gear -> dispatch(ControllerAction.SelectGear(gear)) },
                        scale = 0.72f,
                        modifier = Modifier
                            .offset(x = pedalsStartX, y = 8.dp)
                            .testTag("gear_selector")
                    )
                }

                // Bottom-left (or swapped) Touch Wheel or Wide KEYS
                when (steeringSettings.inputMode) {
                    SteeringInputMode.TOUCH_WHEEL -> {
                        val twoThumbWheelSize = (182.dp * s).coerceIn(150.dp, 194.dp)
                        SteeringWheelView(
                            steeringAngleDegrees = processedSteering.visualWheelDegrees,
                            maxVisualLockDegrees = steeringSettings.visualMaxWheelDegrees,
                            isHornActive = secondaryState.hornActive,
                            onHornPress = { dispatch(ControllerAction.PressHorn) },
                            onHornRelease = { dispatch(ControllerAction.ReleaseHorn) },
                            touchWheelEnabled = true,
                            touchSelfCenter = steeringSettings.touchSelfCenterOnRelease,
                            resetTick = combinedCalTick + lifecyclePauseToken,
                            onTouchWheelNormalized = { norm -> touchWheelNormalized = norm },
                            wheelSize = twoThumbWheelSize,
                            modifier = Modifier
                                .offset(x = steerStartX, y = h - twoThumbWheelSize - 26.dp)
                                .testTag("steering_wheel")
                        )
                    }
                    SteeringInputMode.STEER_BUTTONS -> {
                        val keySize = (84.dp * s).coerceAtLeast(76.dp)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .offset(x = steerStartX, y = h - (keySize + 68.dp))
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .width(104.dp)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(if (secondaryState.hornActive) Color(0xFF3E1818) else Color(0xFF21242B))
                                    .border(1.5.dp, if (secondaryState.hornActive) ApexPalette.RedAlert else Color(0xFF424754), RoundedCornerShape(20.dp))
                                    .testTag("horn_pill")
                                    .clickable { dispatch(ControllerAction.PressHorn); dispatch(ControllerAction.ReleaseHorn) }
                            ) {
                                Text("HORN", color = ApexPalette.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Black)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                SteerButtonPad(
                                    isRight = false,
                                    isPressed = buttonLeftHeld,
                                    onPress = { buttonLeftHeld = true },
                                    onRelease = { buttonLeftHeld = false },
                                    modifier = Modifier.size(keySize).testTag("steer_pad_left")
                                )
                                SteerButtonPad(
                                    isRight = true,
                                    isPressed = buttonRightHeld,
                                    onPress = { buttonRightHeld = true },
                                    onRelease = { buttonRightHeld = false },
                                    modifier = Modifier.size(keySize).testTag("steer_pad_right")
                                )
                            }
                        }
                    }
                    SteeringInputMode.GYRO -> Unit
                }

                // Larger Center HUD + Cruise Control + Favorite Toggles + Mode Switch
                val centerHudW = (w - 372.dp * s).coerceIn(250.dp, 340.dp)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier
                        .offset(x = cx - centerHudW / 2f, y = 8.dp)
                        .width(centerHudW)
                ) {
                    TelemetryHud(
                        telemetry = ets2Telemetry,
                        units = unitPreferences,
                        compact = false,
                        onPairClick = onOpenSettings,
                        modifier = Modifier.fillMaxWidth().testTag("drive_telemetry_hud")
                    )
                    com.apexdrive.feature.ets2.CruiseControlStrip(
                        telemetry = ets2Telemetry,
                        units = unitPreferences,
                        pendingButtons = pendingButtons,
                        telemetryClient = ets2Client,
                        haptics = hapticController,
                        compact = false,
                        modifier = Modifier.fillMaxWidth().height(34.dp).testTag("drive_cruise_strip")
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.fillMaxWidth().height(28.dp).testTag("drive_favorite_bar")
                    ) {
                        listOf(
                            Triple("light_mode", "LIGHTS", ets2Telemetry.sdkActive && ets2Telemetry.lightsBeamLow),
                            Triple("cruise_toggle", "CRUISE", ets2Telemetry.sdkActive && ets2Telemetry.cruiseControlOn),
                            Triple("hazard", "HAZARD", ets2Telemetry.sdkActive && ets2Telemetry.lightsHazard),
                            Triple("wipers", "WIPERS", ets2Telemetry.sdkActive && ets2Telemetry.wipersOn)
                        ).forEach { (actionId, label, active) ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (active) ApexPalette.AmberGlow.copy(alpha = 0.22f) else Color(0xFF14171F))
                                    .border(1.dp, if (active) ApexPalette.AmberGlow else Color(0xFF2B313D), RoundedCornerShape(6.dp))
                                    .clickable {
                                        hapticController.triggerTactileControl(TactileControlType.HEADLIGHTS)
                                        ets2Client?.sendButtonEvent(actionId, "toggle")
                                    }
                            ) {
                                Text(label, color = if (active) ApexPalette.AmberGlow else ApexPalette.TextSecondary, fontSize = 7.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier
                            .width(150.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF14161C))
                            .border(1.dp, Color(0xFF2B303B), RoundedCornerShape(8.dp))
                            .padding(3.dp)
                            .testTag("mode_switch_pill")
                    ) {
                        listOf(
                            SteeringInputMode.GYRO to "GYRO",
                            SteeringInputMode.TOUCH_WHEEL to "WHEEL",
                            SteeringInputMode.STEER_BUTTONS to "KEYS"
                        ).forEach { (mode, shortLabel) ->
                            val active = steeringSettings.inputMode == mode
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (active) ApexPalette.AmberGlow.copy(alpha = 0.22f) else Color.Transparent)
                                    .clickable { onInputModeSelected?.invoke(mode) }
                            ) {
                                Text(shortLabel, color = if (active) ApexPalette.AmberGlow else ApexPalette.TextSecondary, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            } else {
                // GYRO or Split-Pedal Two-Thumb: outer split pedals + Gyro Angle Arc above HUD
                val pedalWidth = 74.dp * s
                val minPedalH = 110.dp
                val maxPedalH = (266.dp * s).coerceAtLeast(minPedalH)
                val pedalHeight = (h - (32.dp * s)).coerceIn(minPedalH, maxPedalH)
                val pedalTop = ((h - pedalHeight) / 2f).coerceAtLeast(10.dp)
                val leftPedalX = (cx - 388.dp * s).coerceAtLeast(8.dp)
                val rightPedalX = (cx + 314.dp * s).coerceAtMost(w - pedalWidth - 8.dp)

                AnalogPedalView(
                    pedalType = if (swapHands) PedalType.ACCELERATOR else PedalType.BRAKE,
                    pedalSettings = if (swapHands) acceleratorSettings else brakeSettings,
                    resetToken = lifecyclePauseToken,
                    onValueChanged = { value -> if (swapHands) gasValue = value else brakeValue = value },
                    onHapticSample = { value, engaged -> hapticController.onPedalUpdated(if (swapHands) HapticPedalId.ACCELERATOR else HapticPedalId.BRAKE, value, engaged) },
                    modifier = Modifier.offset(x = leftPedalX, y = pedalTop).width(pedalWidth).height(pedalHeight).testTag(if (swapHands) "gas_pedal" else "brake_pedal")
                )
                AnalogPedalView(
                    pedalType = if (swapHands) PedalType.BRAKE else PedalType.ACCELERATOR,
                    pedalSettings = if (swapHands) brakeSettings else acceleratorSettings,
                    resetToken = lifecyclePauseToken,
                    onValueChanged = { value -> if (swapHands) brakeValue = value else gasValue = value },
                    onHapticSample = { value, engaged -> hapticController.onPedalUpdated(if (swapHands) HapticPedalId.BRAKE else HapticPedalId.ACCELERATOR, value, engaged) },
                    modifier = Modifier.offset(x = rightPedalX, y = pedalTop).width(pedalWidth).height(pedalHeight).testTag(if (swapHands) "brake_pedal" else "gas_pedal")
                )

                val centerHudW = (240.dp * s).coerceIn(190.dp, 260.dp)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.offset(x = cx - centerHudW / 2f, y = 8.dp).width(centerHudW)
                ) {
                    if (isGyroMode) {
                        // Sleek Gyro Angle Arc (-90..0..+90) above TelemetryHud
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF12151C))
                                .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(10.dp))
                                .testTag("gyro_angle_arc")
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 6.dp)) {
                                val r = size.height * 0.95f
                                val arcCenter = Offset(size.width / 2f, size.height * 0.95f)
                                drawArc(
                                    color = Color(0xFF283040),
                                    startAngle = 200f,
                                    sweepAngle = 140f,
                                    useCenter = false,
                                    topLeft = Offset(arcCenter.x - r, arcCenter.y - r),
                                    size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                                )
                                val norm = processedSteering.normalizedSteering.coerceIn(-1f, 1f)
                                drawArc(
                                    color = ApexPalette.AmberGlow,
                                    startAngle = 270f,
                                    sweepAngle = norm * 70f,
                                    useCenter = false,
                                    topLeft = Offset(arcCenter.x - r, arcCenter.y - r),
                                    size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                                )
                            }
                            Text(
                                text = "GYRO • ${String.format("%+.1f°", processedSteering.rawAngleDegrees)}",
                                color = ApexPalette.AmberGlow,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
                            )
                        }
                    }
                    TelemetryHud(
                        telemetry = ets2Telemetry,
                        units = unitPreferences,
                        compact = true,
                        onPairClick = onOpenSettings,
                        modifier = Modifier.fillMaxWidth().testTag("drive_telemetry_hud")
                    )
                    com.apexdrive.feature.ets2.CruiseControlStrip(
                        telemetry = ets2Telemetry,
                        units = unitPreferences,
                        pendingButtons = pendingButtons,
                        telemetryClient = ets2Client,
                        haptics = hapticController,
                        compact = true,
                        modifier = Modifier.fillMaxWidth().height(24.dp).testTag("drive_cruise_strip")
                    )
                }
            }
            return@BoxWithConstraints
        }

        // -----------------------------------------------------------------
        // 1. OUTER FLANK PEDALS (Brushed Metal BRAKE Left & GAS Right)
        // -----------------------------------------------------------------
        val pedalWidth = 74.dp * s
        val minPedalH = 110.dp
        val maxPedalH = (266.dp * s).coerceAtLeast(minPedalH)
        val pedalHeight = (h - (32.dp * s)).coerceIn(minPedalH, maxPedalH)
        val pedalTop = ((h - pedalHeight) / 2f).coerceAtLeast(10.dp)

        AnalogPedalView(
            pedalType = PedalType.BRAKE,
            pedalSettings = brakeSettings,
            resetToken = lifecyclePauseToken,
            onValueChanged = { value -> brakeValue = value },
            onHapticSample = { value, engaged -> hapticController.onPedalUpdated(HapticPedalId.BRAKE, value, engaged) },
            modifier = Modifier
                .offset(x = (cx - 388.dp * s).coerceAtLeast(8.dp), y = pedalTop)
                .width(pedalWidth)
                .height(pedalHeight)
                .testTag("brake_pedal")
        )

        val gasLeft = (cx + 314.dp * s).coerceAtMost(w - pedalWidth - 8.dp)
        AnalogPedalView(
            pedalType = PedalType.ACCELERATOR,
            pedalSettings = acceleratorSettings,
            resetToken = lifecyclePauseToken,
            onValueChanged = { value -> gasValue = value },
            onHapticSample = { value, engaged -> hapticController.onPedalUpdated(HapticPedalId.ACCELERATOR, value, engaged) },
            modifier = Modifier
                .offset(x = gasLeft, y = pedalTop)
                .width(pedalWidth)
                .height(pedalHeight)
                .testTag("gas_pedal")
        )

        // -----------------------------------------------------------------
        // 2. CENTER TELEMETRY HUD + STEERING ASSEMBLY (Mutually Exclusive Mode Switch)
        // -----------------------------------------------------------------
        val hudW = (232.dp * s).coerceIn(180.dp, 250.dp)
        val hudTop = 4.dp
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier
                .offset(x = cx - (hudW / 2f), y = hudTop)
                .width(hudW)
        ) {
            TelemetryHud(
                telemetry = ets2Telemetry,
                units = unitPreferences,
                compact = true,
                onPairClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("drive_telemetry_hud")
            )
            com.apexdrive.feature.ets2.CruiseControlStrip(
                telemetry = ets2Telemetry,
                units = unitPreferences,
                pendingButtons = pendingButtons,
                telemetryClient = ets2Client,
                haptics = hapticController,
                compact = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .testTag("drive_cruise_strip")
            )
        }

        val wheelTop = minOf(maxOf(92.dp, cy - 68.dp), (h - 154.dp).coerceAtLeast(72.dp))
        val availableWheelH = (h - wheelTop - 48.dp).coerceAtLeast(100.dp)
        val wheelSize = minOf((168.dp * s).coerceIn(108.dp, 188.dp), availableWheelH)

        when (steeringSettings.inputMode) {
            SteeringInputMode.GYRO, SteeringInputMode.TOUCH_WHEEL -> {
                SteeringWheelView(
                    steeringAngleDegrees = processedSteering.visualWheelDegrees,
                    maxVisualLockDegrees = steeringSettings.visualMaxWheelDegrees,
                    isHornActive = secondaryState.hornActive,
                    onHornPress = { dispatch(ControllerAction.PressHorn) },
                    onHornRelease = { dispatch(ControllerAction.ReleaseHorn) },
                    touchWheelEnabled = steeringSettings.inputMode == SteeringInputMode.TOUCH_WHEEL,
                    touchSelfCenter = steeringSettings.touchSelfCenterOnRelease,
                    resetTick = combinedCalTick + lifecyclePauseToken,
                    onTouchWheelNormalized = { norm -> touchWheelNormalized = norm },
                    wheelSize = wheelSize,
                    modifier = Modifier
                        .offset(x = cx - (wheelSize / 2f), y = wheelTop)
                        .testTag("steering_wheel")
                )
            }
            SteeringInputMode.STEER_BUTTONS -> {
                // Non-overlapping Column: LEFT + RIGHT steer pads separated by 12.dp above a 56.dp HORN pill
                val padW = (84.dp * s).coerceAtLeast(72.dp)
                val padH = (96.dp * s).coerceAtLeast(72.dp)
                val currentDispatch by rememberUpdatedState<(ControllerAction) -> Unit> { action ->
                    dispatch(action)
                }
                val keysGroupW = padW * 2 + 12.dp
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .offset(x = cx - (keysGroupW / 2f), y = wheelTop)
                        .width(keysGroupW)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SteerButtonPad(
                            isRight = false,
                            isPressed = buttonLeftHeld,
                            onPress = {
                                buttonLeftHeld = true
                                hapticController.triggerTactileControl(TactileControlType.DPAD)
                            },
                            onRelease = { buttonLeftHeld = false },
                            modifier = Modifier
                                .width(padW)
                                .height(padH)
                                .testTag("steer_pad_left")
                        )
                        SteerButtonPad(
                            isRight = true,
                            isPressed = buttonRightHeld,
                            onPress = {
                                buttonRightHeld = true
                                hapticController.triggerTactileControl(TactileControlType.DPAD)
                            },
                            onRelease = { buttonRightHeld = false },
                            modifier = Modifier
                                .width(padW)
                                .height(padH)
                                .testTag("steer_pad_right")
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .width(108.dp)
                                .height(56.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(if (secondaryState.hornActive) Color(0xFF3E1818) else Color(0xFF21242B))
                                .border(1.5.dp, if (secondaryState.hornActive) ApexPalette.RedAlert else Color(0xFF424754), RoundedCornerShape(28.dp))
                                .testTag("horn_pill")
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        down.consume()
                                        currentDispatch(ControllerAction.PressHorn)
                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.find { it.id == down.id }
                                                if (change == null || !change.pressed) break
                                            }
                                        } finally {
                                            currentDispatch(ControllerAction.ReleaseHorn)
                                        }
                                    }
                                }
                        ) {
                            Text("HORN", color = ApexPalette.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Black)
                        }
                        Text(
                            text = "${(processedSteering.normalizedSteering * 100f).toInt()}%",
                            color = ApexPalette.AmberGlow,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Paddle Shifters (- / +) cleanly straddling the center wheel assembly
        val paddleW = 38.dp * s
        val paddleH = 114.dp * s
        val paddleTop = (cy - paddleH / 2f - 10.dp * s).coerceAtLeast(16.dp)

        PaddleShifterView(
            isPlusSide = false,
            isActive = secondaryState.paddleMinusActive,
            onPress = { dispatch(ControllerAction.PressPaddleMinus) },
            onRelease = { dispatch(ControllerAction.ReleasePaddleMinus) },
            modifier = Modifier
                .offset(x = cx - (148.dp * s), y = paddleTop)
                .width(paddleW)
                .height(paddleH)
                .testTag("paddle_minus")
        )

        PaddleShifterView(
            isPlusSide = true,
            isActive = secondaryState.paddlePlusActive,
            onPress = { dispatch(ControllerAction.PressPaddlePlus) },
            onRelease = { dispatch(ControllerAction.ReleasePaddlePlus) },
            modifier = Modifier
                .offset(x = cx + (110.dp * s), y = paddleTop)
                .width(paddleW)
                .height(paddleH)
                .testTag("paddle_plus")
        )

        // -----------------------------------------------------------------
        // 3. INNER SECONDARY COLUMNS (Zero Overlap Guaranteed)
        // Left Inner Span:  [cx - 306s .. cx - 156s]  (150dp*s width)
        // Right Inner Span: [cx + 156s .. cx + 306s]  (150dp*s width)
        // -----------------------------------------------------------------
        if (showSecondaryControls) {
            val turnSize = 48.dp * s
            TurnIndicatorButton(
                isRightArrow = false,
                isActive = secondaryState.turnIndicatorLeft,
                onToggle = { dispatch(ControllerAction.ToggleLeftIndicator) },
                sizeDp = turnSize,
                modifier = Modifier
                    .offset(x = cx - (258.dp * s), y = 10.dp * s)
                    .testTag("turn_left")
            )

            TurnIndicatorButton(
                isRightArrow = true,
                isActive = secondaryState.turnIndicatorRight,
                onToggle = { dispatch(ControllerAction.ToggleRightIndicator) },
                sizeDp = turnSize,
                modifier = Modifier
                    .offset(x = cx + (210.dp * s), y = 10.dp * s)
                    .testTag("turn_right")
            )

            val dPadSize = 106.dp * s
            DPadControl(
                activeDirection = secondaryState.dPadDirection,
                onDirectionPress = { dir -> dispatch(ControllerAction.PressDPad(dir)) },
                onDirectionRelease = { dispatch(ControllerAction.ReleaseDPad) },
                sizeDp = dPadSize,
                modifier = Modifier
                    .offset(x = cx - (284.dp * s), y = 66.dp * s)
                    .testTag("dpad_control")
            )

            // Bottom-left 2x2 Aux Switch Cluster
            val btnSize = 48.dp * s
            val gap = 6.dp * s
            Column(
                verticalArrangement = Arrangement.spacedBy(gap),
                modifier = Modifier
                    .offset(x = cx - (284.dp * s), y = (h - 110.dp * s).coerceAtLeast(182.dp * s))
                    .testTag("aux_cluster")
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    AuxSwitchButton(
                        iconType = AuxIconType.HEADLIGHTS,
                        isActive = secondaryState.headlightsOn,
                        onToggle = { dispatch(ControllerAction.ToggleHeadlights) },
                        isCircular = true,
                        sizeDp = btnSize
                    )
                    AuxSwitchButton(
                        iconType = AuxIconType.CAMERA,
                        isActive = secondaryState.cameraViewToggle,
                        onToggle = { dispatch(ControllerAction.ToggleCamera) },
                        isCircular = true,
                        sizeDp = btnSize
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    AuxSwitchButton(
                        iconType = AuxIconType.FRONT_DIFF_LOCK,
                        isActive = secondaryState.frontDiffLock,
                        onToggle = { dispatch(ControllerAction.ToggleFrontDiffLock) },
                        isCircular = false,
                        sizeDp = btnSize
                    )
                    AuxSwitchButton(
                        iconType = AuxIconType.REAR_DIFF_LOCK,
                        isActive = secondaryState.rearDiffLock,
                        onToggle = { dispatch(ControllerAction.ToggleRearDiffLock) },
                        isCircular = false,
                        sizeDp = btnSize
                    )
                }
            }

            // Right Inner: P | R | N | D Gear Selector Pod (bounded before Gas pedal even at s < 0.85)
            val gearScale = if (s < 0.85f) (s * 0.92f).coerceAtLeast(0.66f) else s
            val gearWidth = (142.dp * gearScale).coerceAtLeast(112.dp)
            val gearX = minOf(cx + (162.dp * s), gasLeft - gearWidth - 8.dp)
            GearSelector(
                activeGear = secondaryState.gear,
                onGearSelected = { gear -> dispatch(ControllerAction.SelectGear(gear)) },
                scale = gearScale,
                modifier = Modifier
                    .offset(x = gearX, y = 70.dp * s)
                    .testTag("gear_selector")
            )

            // Right Inner Middle: Quick Input Mode Selector Pill (Gyro | Wheel | Keys) so driver switches cleanly in 1 tap
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .offset(x = cx + (166.dp * s), y = 148.dp * s)
                    .width(136.dp * s)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF14161C))
                    .border(1.dp, Color(0xFF2B303B), RoundedCornerShape(8.dp))
                    .padding(3.dp)
                    .testTag("mode_switch_pill")
            ) {
                listOf(
                    SteeringInputMode.GYRO to "GYRO",
                    SteeringInputMode.TOUCH_WHEEL to "WHEEL",
                    SteeringInputMode.STEER_BUTTONS to "KEYS"
                ).forEach { (mode, shortLabel) ->
                    val active = steeringSettings.inputMode == mode
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) ApexPalette.AmberGlow.copy(alpha = 0.22f) else Color.Transparent)
                            .border(
                                width = if (active) 1.dp else 0.dp,
                                color = if (active) ApexPalette.AmberGlow else Color.Transparent,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .clickable { onInputModeSelected?.invoke(mode) }
                    ) {
                        Text(
                            text = shortLabel,
                            color = if (active) ApexPalette.AmberGlow else ApexPalette.TextSecondary,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }

            // Right Inner Lower: E-BRAKE Handbrake Lever Module
            EBrakeControl(
                isEngaged = secondaryState.eBrakeEngaged,
                onToggle = { dispatch(ControllerAction.ToggleEBrake) },
                scale = s,
                modifier = Modifier
                    .offset(x = cx + (170.dp * s), y = (h - 78.dp * s).coerceAtLeast(194.dp * s))
                    .testTag("ebrake_control")
            )
        }

        // Bottom-center Steering Trim / Calibration Bar
        val trimWidth = (184.dp * s).coerceIn(146.dp, 224.dp)
        SteeringTrimBar(
            normalizedSteering = processedSteering.normalizedSteering,
            isCalibrated = if (steeringSettings.inputMode == SteeringInputMode.GYRO) isCalibrated else true,
            onRecalibrate = {
                if (steeringSettings.inputMode == SteeringInputMode.GYRO) {
                    steeringEngine.calibrate(currentRawOrientation)
                    hapticController.resetOnCalibration()
                    calibrationTick++
                } else {
                    touchWheelNormalized = 0f
                    buttonSteerNormalized = 0f
                }
            },
            widthDp = trimWidth,
            modifier = Modifier
                .offset(x = cx - trimWidth / 2f, y = h - 42.dp)
                .navigationBarsPadding()
                .testTag("trim_bar")
        )
    }
}

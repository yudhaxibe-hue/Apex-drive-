package com.apexdrive.feature.controller

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.haptics.*
import com.apexdrive.core.model.*
import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.min

/**
 * Reference-Audited Landscape Cockpit Dashboard (Honor 200 5G 820dp x 369dp & tablets).
 * - Matte charcoal canvas (#17181B) with precision engineering square grid (#202226)
 * - Pure deterministic ControllerStateMachine reducer for all buttons & indicators
 * - Continuous ~50 Hz telemetry/heartbeat transmission independent of input deltas
 * - Cutout & gesture-bar safe positioning with zero element overlap
 */
@Composable
fun DashboardCockpitScreen(
    steeringEngine: SteeringEngine,
    currentRawOrientation: Quaternion,
    isConnectedToMac: Boolean = false,
    targetHost: String = "10.167.84.208",
    latencyMs: Int = 0,
    steeringSettings: SteeringSettings = steeringEngine.settings,
    acceleratorSettings: PedalSettings = PedalSettings(),
    brakeSettings: PedalSettings = PedalSettings(),
    showSecondaryControls: Boolean = true,
    lifecyclePauseToken: Int = 0,
    externalCalibrationTick: Int = 0,
    hapticController: HapticFeedbackController = NoOpHapticFeedbackController,
    onStateUpdated: (ControllerState, SecondaryControlsState) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var brakeValue by remember { mutableFloatStateOf(0.0f) }
    var gasValue by remember { mutableFloatStateOf(0.0f) }
    var secondaryState by remember { mutableStateOf(SecondaryControlsState()) }
    var calibrationTick by remember { mutableIntStateOf(0) }
    val combinedCalTick = calibrationTick + externalCalibrationTick
    val isCalibrated = remember(combinedCalTick, currentRawOrientation) { steeringEngine.isCalibrated }

    // Enforce lifecycle neutralization cleanly inside Compose state machine as well
    LaunchedEffect(lifecyclePauseToken) {
        if (lifecyclePauseToken > 0) {
            brakeValue = 0.0f
            gasValue = 0.0f
            secondaryState = ControllerStateMachine.reduce(secondaryState, ControllerAction.LifecyclePause)
            hapticController.pauseAndCancel()
        }
    }

    fun dispatch(action: ControllerAction) {
        val previousState = secondaryState
        val nextState = ControllerStateMachine.reduce(previousState, action)
        secondaryState = nextState

        when (action) {
            is ControllerAction.SelectGear ->
                hapticController.triggerMechanicalControl(
                    control = MechanicalControlType.GEAR_SHIFT,
                    changed = nextState.gear != previousState.gear
                )
            is ControllerAction.ToggleEBrake ->
                hapticController.triggerMechanicalControl(MechanicalControlType.E_BRAKE)
            is ControllerAction.PressDPad ->
                if (action.direction != DPadDirection.NONE && action.direction != previousState.dPadDirection) {
                    hapticController.triggerTactileControl(TactileControlType.DPAD)
                }
            is ControllerAction.PressHorn ->
                if (!previousState.hornActive) {
                    hapticController.triggerTactileControl(TactileControlType.HORN)
                }
            is ControllerAction.ToggleHeadlights ->
                hapticController.triggerTactileControl(TactileControlType.HEADLIGHTS)
            is ControllerAction.ToggleCamera ->
                hapticController.triggerTactileControl(TactileControlType.CAMERA)
            is ControllerAction.ToggleFrontDiffLock,
            is ControllerAction.ToggleRearDiffLock ->
                hapticController.triggerTactileControl(TactileControlType.DIFF_LOCK)
            is ControllerAction.ToggleLeftIndicator,
            is ControllerAction.ToggleRightIndicator ->
                hapticController.triggerTactileControl(TactileControlType.TURN_SIGNAL)
            is ControllerAction.PressPaddleMinus,
            is ControllerAction.PressPaddlePlus ->
                hapticController.triggerTactileControl(TactileControlType.PADDLE_SHIFT)
            is ControllerAction.ToggleHazard ->
                hapticController.triggerTactileControl(TactileControlType.HAZARD)
            is ControllerAction.ToggleBonnet ->
                hapticController.triggerMechanicalControl(MechanicalControlType.BONNET_LATCH)
            is ControllerAction.CycleHeadlights ->
                hapticController.triggerTactileControl(TactileControlType.HEADLIGHTS)
            is ControllerAction.ToggleEngineStart ->
                hapticController.triggerTactileControl(TactileControlType.ENGINE_START)
            is ControllerAction.CheckAutoCancel,
            is ControllerAction.ReleaseDPad,
            is ControllerAction.ReleaseHorn,
            is ControllerAction.ReleasePaddleMinus,
            is ControllerAction.ReleasePaddlePlus,
            is ControllerAction.LifecyclePause,
            is ControllerAction.ResetSafe -> Unit
        }
    }

    val processedSteering = remember(currentRawOrientation, combinedCalTick, steeringSettings) {
        steeringEngine.processOrientation(
            currentOrientation = currentRawOrientation,
            timestampMs = System.currentTimeMillis(),
            axisZ = SteeringEngine.ANDROID_DEVICE_AXIS_Z
        )
    }

    LaunchedEffect(processedSteering) {
        dispatch(ControllerAction.CheckAutoCancel(processedSteering.rawAngleDegrees))
        hapticController.onSteeringUpdated(
            rawAngleDegrees = processedSteering.rawAngleDegrees,
            visualWheelDegrees = processedSteering.visualWheelDegrees,
            maxAngleDegrees = steeringSettings.maxAngleDegrees,
            deadZoneDegrees = steeringSettings.effectiveDeadZoneDegrees(),
            isCalibrated = processedSteering.isCalibrationValid
        )
    }

    fun buildControllerState(): ControllerState = ControllerState(
        sessionId = "local-wifi-session",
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

    // Coordinated ~50 Hz transmission with immediate dispatch for discrete button/gear/indicator edges
    var lastTxTimeMs by remember { mutableLongStateOf(0L) }
    var lastDiscreteSig by remember { mutableStateOf<Triple<SecondaryControlsState, Boolean, Int>?>(null) }

    LaunchedEffect(processedSteering, brakeValue, gasValue, secondaryState, isCalibrated) {
        val now = System.currentTimeMillis()
        val discreteSig = Triple(secondaryState, isCalibrated, combinedCalTick)
        val isDiscreteEdge = discreteSig != lastDiscreteSig
        if (isDiscreteEdge || (now - lastTxTimeMs) >= 16L) {
            lastTxTimeMs = now
            lastDiscreteSig = discreteSig
            onStateUpdated(buildControllerState(), secondaryState)
        }
    }

    // Periodic ~50 Hz state/heartbeat transmitter keeps macOS Watchdog alive during steady hold
    val latestOrientation by rememberUpdatedState(currentRawOrientation)
    val latestBrake by rememberUpdatedState(brakeValue)
    val latestGas by rememberUpdatedState(gasValue)
    val latestSecondary by rememberUpdatedState(secondaryState)
    val latestCalibrated by rememberUpdatedState(isCalibrated)

    LaunchedEffect(Unit) {
        while (isActive) {
            delay(20L)
            val now = System.currentTimeMillis()
            if ((now - lastTxTimeMs) < 15L) {
                continue
            }
            lastTxTimeMs = now
            val liveSteer = steeringEngine.processOrientation(
                currentOrientation = latestOrientation,
                timestampMs = now,
                axisZ = SteeringEngine.ANDROID_DEVICE_AXIS_Z
            )
            val heartbeatState = ControllerState(
                sessionId = "local-wifi-session",
                sequenceNumber = now,
                timestampMs = now,
                steering = liveSteer.normalizedSteering,
                rawAngleDegrees = liveSteer.rawAngleDegrees,
                accelerator = latestGas,
                brake = latestBrake,
                handbrake = latestSecondary.eBrakeEngaged,
                calibrationValid = latestCalibrated && liveSteer.isCalibrationValid,
                sensorValid = true,
                appActive = true
            )
            onStateUpdated(heartbeatState, latestSecondary)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Matte Charcoal Reference Grid Background (Full Edge-to-Edge)
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = Color(0xFF17181B))

            val gridStep = 22.dp.toPx()
            val gridColor = Color(0xFF202226)
            var x = 0f
            while (x <= size.width) {
                drawLine(
                    color = gridColor,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 1f
                )
                x += gridStep
            }
            var y = 0f
            while (y <= size.height) {
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
                y += gridStep
            }

            // Subtle dark perimeter vignette
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color(0x55090A0C)),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = size.maxDimension * 0.68f
                )
            )
        }

        // 2. Cutout-Safe Proportional Control Surface
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            val w = maxWidth
            val h = maxHeight
            val s = min(w / 748.dp, h / 338.dp).coerceIn(0.80f, 1.28f)
            val cx = w / 2f

            // Compact Non-Intrusive Top-Center Telemetry & Settings Pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 2.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xCC111317))
                    .border(1.dp, Color(0xFF262932), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isConnectedToMac) Color(0xFF00E676) else Color(0xFFFFB300))
                )
                Text(
                    text = if (isConnectedToMac) {
                        "MAC READY ${latencyMs}ms"
                    } else {
                        "UDP -> $targetHost"
                    },
                    color = Color(0xFFA7B0BE),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
                if (!isCalibrated) {
                    Text(
                        text = "• TAP ↺ CENTER",
                        color = Color(0xFFFFB300),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(11.dp)
                        .background(Color(0xFF2D313B))
                )
                Text(
                    text = "⚙ CONFIG",
                    color = Color(0xFFCED5E0),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onOpenSettings() }
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }

            // CENTER ANCHOR: 3-Spoke Steering Wheel + Horn (Visual lock mapped smoothly to ±visualMaxWheelDegrees)
            val wheelSize = 232.dp * s
            SteeringWheelView(
                steeringAngleDegrees = processedSteering.visualWheelDegrees,
                maxVisualLockDegrees = steeringSettings.visualMaxWheelDegrees,
                isHornActive = secondaryState.hornActive,
                onHornPress = { dispatch(ControllerAction.PressHorn) },
                onHornRelease = { dispatch(ControllerAction.ReleaseHorn) },
                wheelSize = wheelSize,
                modifier = Modifier.offset(x = cx - wheelSize / 2f, y = 26.dp * s)
            )

            // CENTER BOTTOM: Trim Bar + Green Recalibrate Icon
            val trimW = 190.dp * s
            SteeringTrimBar(
                normalizedSteering = processedSteering.normalizedSteering,
                isCalibrated = isCalibrated,
                onRecalibrate = {
                    steeringEngine.calibrate(currentRawOrientation)
                    hapticController.resetOnCalibration()
                    hapticController.triggerTactileControl(TactileControlType.CALIBRATE)
                    calibrationTick += 1
                },
                modifier = Modifier.offset(x = cx - trimW / 2f, y = 272.dp * s)
            )

            // INNER RING: Paddles Hugging Wheel Left (-) & Right (+)
            val paddleW = 38.dp * s
            val paddleH = 122.dp * s
            PaddleShifterView(
                isPlusSide = false,
                isActive = secondaryState.paddleMinusActive,
                onPress = { dispatch(ControllerAction.PressPaddleMinus) },
                onRelease = { dispatch(ControllerAction.ReleasePaddleMinus) },
                modifier = Modifier
                    .size(paddleW, paddleH)
                    .offset(x = cx - (116.dp * s) - paddleW - (2.dp * s), y = 32.dp * s)
            )
            PaddleShifterView(
                isPlusSide = true,
                isActive = secondaryState.paddlePlusActive,
                onPress = { dispatch(ControllerAction.PressPaddlePlus) },
                onRelease = { dispatch(ControllerAction.ReleasePaddlePlus) },
                modifier = Modifier
                    .size(paddleW, paddleH)
                    .offset(x = cx + (116.dp * s) + (2.dp * s), y = 32.dp * s)
            )

            if (showSecondaryControls) {
                // TURN INDICATORS (Mutually Exclusive)
                val turnSize = 56.dp * s
                TurnIndicatorButton(
                    isRightArrow = false,
                    isActive = secondaryState.turnIndicatorLeft,
                    onToggle = { dispatch(ControllerAction.ToggleLeftIndicator) },
                    sizeDp = turnSize,
                    modifier = Modifier.offset(x = cx - (234.dp * s), y = 8.dp * s)
                )
                TurnIndicatorButton(
                    isRightArrow = true,
                    isActive = secondaryState.turnIndicatorRight,
                    onToggle = { dispatch(ControllerAction.ToggleRightIndicator) },
                    sizeDp = turnSize,
                    modifier = Modifier.offset(x = cx + (178.dp * s), y = 8.dp * s)
                )

                // LEFT TOP: Momentary D-Pad
                val dPadSize = 78.dp * s
                DPadControl(
                    activeDirection = secondaryState.dPadDirection,
                    onDirectionPress = { dir -> dispatch(ControllerAction.PressDPad(dir)) },
                    onDirectionRelease = { dispatch(ControllerAction.ReleaseDPad) },
                    sizeDp = dPadSize,
                    modifier = Modifier.offset(x = cx - (356.dp * s), y = 14.dp * s)
                )

                // INNER LOWER-LEFT: 2x2 Aux Switch Matrix
                val auxBtnSize = 48.dp * s
                val auxGap = 8.dp * s
                Column(
                    verticalArrangement = Arrangement.spacedBy(auxGap),
                    modifier = Modifier.offset(x = cx - (262.dp * s), y = h - (122.dp * s))
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(auxGap)) {
                        AuxSwitchButton(
                            iconType = AuxIconType.HEADLIGHTS,
                            isActive = secondaryState.headlightsOn,
                            onToggle = { dispatch(ControllerAction.ToggleHeadlights) },
                            isCircular = true,
                            sizeDp = auxBtnSize
                        )
                        AuxSwitchButton(
                            iconType = AuxIconType.CAMERA,
                            isActive = secondaryState.cameraViewToggle,
                            onToggle = { dispatch(ControllerAction.ToggleCamera) },
                            isCircular = true,
                            sizeDp = auxBtnSize
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(auxGap)) {
                        AuxSwitchButton(
                            iconType = AuxIconType.FRONT_DIFF_LOCK,
                            isActive = secondaryState.frontDiffLock,
                            onToggle = { dispatch(ControllerAction.ToggleFrontDiffLock) },
                            isCircular = false,
                            sizeDp = auxBtnSize
                        )
                        AuxSwitchButton(
                            iconType = AuxIconType.REAR_DIFF_LOCK,
                            isActive = secondaryState.rearDiffLock,
                            onToggle = { dispatch(ControllerAction.ToggleRearDiffLock) },
                            isCircular = false,
                            sizeDp = auxBtnSize
                        )
                    }
                }

                // INNER UPPER-RIGHT: P | R | N | D Gear Selector Pod
                GearSelector(
                    activeGear = secondaryState.gear,
                    onGearSelected = { gear -> dispatch(ControllerAction.SelectGear(gear)) },
                    modifier = Modifier.offset(x = cx + (206.dp * s), y = 68.dp * s)
                )

                // INNER LOWER-RIGHT: E-Brake Handbrake Module
                EBrakeControl(
                    isEngaged = secondaryState.eBrakeEngaged,
                    onToggle = { dispatch(ControllerAction.ToggleEBrake) },
                    modifier = Modifier.offset(x = cx + (138.dp * s), y = h - (82.dp * s))
                )
            }

            // FAR LEFT BOTTOM: Analog Brake Pedal (Amendment 1.1)
            val pedalW = 86.dp * s
            val pedalH = 204.dp * s
            AnalogPedalView(
                pedalType = PedalType.BRAKE,
                pedalSettings = brakeSettings,
                resetToken = lifecyclePauseToken,
                onValueChanged = { brakeValue = it },
                onHapticSample = { value, touching ->
                    hapticController.onPedalUpdated(HapticPedalId.BRAKE, value, touching)
                },
                modifier = Modifier
                    .size(pedalW, pedalH)
                    .offset(x = cx - (362.dp * s), y = h - pedalH - (6.dp * s))
            )

            // FAR RIGHT BOTTOM: Analog Gas Pedal (Amendment 1.1)
            AnalogPedalView(
                pedalType = PedalType.ACCELERATOR,
                pedalSettings = acceleratorSettings,
                resetToken = lifecyclePauseToken,
                onValueChanged = { gasValue = it },
                onHapticSample = { value, touching ->
                    hapticController.onPedalUpdated(HapticPedalId.ACCELERATOR, value, touching)
                },
                modifier = Modifier
                    .size(pedalW, pedalH)
                    .offset(x = cx + (276.dp * s), y = h - pedalH - (6.dp * s))
            )
        }
    }
}

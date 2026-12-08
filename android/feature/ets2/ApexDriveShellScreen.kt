package com.apexdrive.feature.ets2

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
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.Ets2TelemetryState
import com.apexdrive.feature.controller.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

enum class ApexDriveMode(val label: String) {
    DRIVE("DRIVE"),
    HYBRID("ETS2 HYBRID"),
    CLUSTER("CLUSTER"),
    BUTTONS("49 BTNS"),
    DASHBOARD("SIM DASH")
}

@Composable
fun ApexDriveShellScreen(
    steeringEngine: SteeringEngine,
    currentRawOrientation: Quaternion,
    isConnectedToPc: Boolean,
    targetHost: String,
    latencyMs: Int,
    steeringSettings: SteeringSettings,
    acceleratorSettings: PedalSettings,
    brakeSettings: PedalSettings,
    showSecondaryControls: Boolean,
    lifecyclePauseToken: Int,
    externalCalibrationTick: Int,
    hapticController: HapticFeedbackController,
    ets2Client: Ets2TelemetryClient,
    layoutStore: ApexDashLayoutStore,
    onStateUpdated: (ControllerState, SecondaryControlsState) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val telemetry by ets2Client.telemetry.collectAsState()
    val pendingButtons by ets2Client.pendingButtons.collectAsState()
    val clientBanner by ets2Client.statusBanner.collectAsState()

    var activeMode by remember { mutableStateOf(ApexDriveMode.DRIVE) }
    var autoSwitchedOnce by remember { mutableStateOf(false) }
    var units by remember { mutableStateOf(UnitPreferences()) }
    var localBanner by remember { mutableStateOf<String?>(null) }

    // Auto-switch into ETS2 Hybrid Cockpit the moment Euro Truck Simulator 2 SDK becomes active!
    LaunchedEffect(telemetry.sdkActive) {
        if (telemetry.sdkActive && !autoSwitchedOnce && activeMode == ApexDriveMode.DRIVE) {
            activeMode = ApexDriveMode.HYBRID
            autoSwitchedOnce = true
        } else if (!telemetry.sdkActive) {
            autoSwitchedOnce = false
        }
    }

    LaunchedEffect(clientBanner, localBanner) {
        if (clientBanner != null || localBanner != null) {
            delay(2500L)
            ets2Client.clearBanner()
            localBanner = null
        }
    }

    // Keep :53535 UDP session heartbeat alive even when viewing CLUSTER / BUTTONS / DASHBOARD
    LaunchedEffect(activeMode) {
        if (activeMode != ApexDriveMode.DRIVE && activeMode != ApexDriveMode.HYBRID) {
            while (isActive) {
                onStateUpdated(
                    ControllerState(
                        sessionId = "local-wifi-session",
                        sequenceNumber = System.currentTimeMillis(),
                        timestampMs = System.currentTimeMillis(),
                        steering = 0f,
                        rawAngleDegrees = 0f,
                        accelerator = 0f,
                        brake = 0f,
                        handbrake = telemetry.parkingBrake,
                        calibrationValid = steeringEngine.isCalibrated,
                        sensorValid = true,
                        appActive = true
                    ),
                    SecondaryControlsState()
                )
                delay(40L)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B0E14))
            .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars))
    ) {
        // Unified Persistent Top Bar (Always 1 tap between Driving, ETS2 Hybrid, Cluster, 49 Buttons, Modular Sim-Dash)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF10141D))
                .border(1.dp, Color(0xFF232A38))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isConnectedToPc) Color(0xFF00E676) else Color(0xFFFFB300))
                )
                Text(
                    text = if (isConnectedToPc) "PC ${latencyMs}ms" else targetHost,
                    color = Color(0xFFA7B0BE),
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (telemetry.sdkActive) Color(0x2800E676) else Color(0x227E8B9B))
                        .border(1.dp, if (telemetry.sdkActive) Color(0xFF00E676) else Color(0xFF394254), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (telemetry.sdkActive) "ETS2 LIVE" else if (telemetry.wsConnected) "ETS2 WAIT" else "SDK OFF",
                        color = if (telemetry.sdkActive) Color(0xFF00E676) else Color(0xFF8A96A8),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // 5 Mode Switcher Pills
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ApexDriveMode.entries.forEach { mode ->
                    val active = activeMode == mode
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) Color(0xFF00E5FF) else Color(0xFF1A202B))
                            .border(1.dp, if (active) Color(0xFF33EBFF) else Color(0xFF2E3748), RoundedCornerShape(6.dp))
                            .clickable { activeMode = mode }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            mode.label,
                            color = if (active) Color(0xFF091017) else Color(0xFFB8C2D1),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }

            // Quick Unit Cycle + Release All + Config
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF1A202B))
                        .border(1.dp, Color(0xFF2E3748), RoundedCornerShape(6.dp))
                        .clickable {
                            units = if (units.speed == SpeedUnit.KMH) {
                                UnitPreferences(SpeedUnit.MPH, TempUnit.F, PressureUnit.PSI, VolumeUnit.GAL, MassUnit.LBS, DistanceUnit.MI, ConsumptionUnit.MPG_US)
                            } else {
                                UnitPreferences()
                            }
                        }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                ) {
                    Text(units.speed.label, color = Color(0xFF00E5FF), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF7B1624))
                        .border(1.dp, Color(0xFFFF334B), RoundedCornerShape(6.dp))
                        .clickable { ets2Client.sendReleaseAll() }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                ) {
                    Text("REL ALL", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black)
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF1A202B))
                        .border(1.dp, Color(0xFF2E3748), RoundedCornerShape(6.dp))
                        .clickable { onOpenSettings() }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                ) {
                    Text("⚙ CONFIG", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        val banner = localBanner ?: clientBanner
        if (banner != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xCC9B1628))
                    .padding(vertical = 3.dp)
            ) {
                Text(banner, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Main Content Area
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeMode) {
                ApexDriveMode.DRIVE -> {
                    DashboardCockpitScreen(
                        steeringEngine = steeringEngine,
                        currentRawOrientation = currentRawOrientation,
                        isConnectedToMac = isConnectedToPc,
                        targetHost = targetHost,
                        latencyMs = latencyMs,
                        steeringSettings = steeringSettings,
                        acceleratorSettings = acceleratorSettings,
                        brakeSettings = brakeSettings,
                        showSecondaryControls = showSecondaryControls,
                        lifecyclePauseToken = lifecyclePauseToken,
                        externalCalibrationTick = externalCalibrationTick,
                        hapticController = hapticController,
                        onStateUpdated = onStateUpdated,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                ApexDriveMode.HYBRID -> {
                    Ets2HybridCockpitView(
                        steeringEngine = steeringEngine,
                        currentRawOrientation = currentRawOrientation,
                        steeringSettings = steeringSettings,
                        acceleratorSettings = acceleratorSettings,
                        brakeSettings = brakeSettings,
                        lifecyclePauseToken = lifecyclePauseToken,
                        externalCalibrationTick = externalCalibrationTick,
                        hapticController = hapticController,
                        telemetry = telemetry,
                        pendingButtons = pendingButtons,
                        units = units,
                        ets2Client = ets2Client,
                        onStateUpdated = onStateUpdated,
                        onOpenAllButtons = { activeMode = ApexDriveMode.BUTTONS },
                        onBlockedBanner = { localBanner = it },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                ApexDriveMode.CLUSTER -> {
                    Ets2ClusterAndJobView(
                        telemetry = telemetry,
                        units = units,
                        telemetryClient = ets2Client,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                ApexDriveMode.BUTTONS -> {
                    Ets2ButtonBoxView(
                        telemetry = telemetry,
                        pendingButtons = pendingButtons,
                        telemetryClient = ets2Client,
                        haptics = hapticController,
                        onBannerMessage = { localBanner = it },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                ApexDriveMode.DASHBOARD -> {
                    ModularDashboardView(
                        layoutStore = layoutStore,
                        telemetry = telemetry,
                        pendingButtons = pendingButtons,
                        units = units,
                        telemetryClient = ets2Client,
                        haptics = hapticController,
                        onBannerMessage = { localBanner = it },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
fun Ets2HybridCockpitView(
    steeringEngine: SteeringEngine,
    currentRawOrientation: Quaternion,
    steeringSettings: SteeringSettings,
    acceleratorSettings: PedalSettings,
    brakeSettings: PedalSettings,
    lifecyclePauseToken: Int,
    externalCalibrationTick: Int,
    hapticController: HapticFeedbackController,
    telemetry: Ets2TelemetryState,
    pendingButtons: Set<String>,
    units: UnitPreferences,
    ets2Client: Ets2TelemetryClient,
    onStateUpdated: (ControllerState, SecondaryControlsState) -> Unit,
    onOpenAllButtons: () -> Unit,
    onBlockedBanner: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var brakeValue by remember { mutableFloatStateOf(0.0f) }
    var gasValue by remember { mutableFloatStateOf(0.0f) }
    var secondaryState by remember { mutableStateOf(SecondaryControlsState()) }
    var calibrationTick by remember { mutableIntStateOf(0) }
    val combinedCalTick = calibrationTick + externalCalibrationTick
    val isCalibrated = remember(combinedCalTick, currentRawOrientation) { steeringEngine.isCalibrated }

    LaunchedEffect(lifecyclePauseToken) {
        if (lifecyclePauseToken > 0) {
            brakeValue = 0f
            gasValue = 0f
            secondaryState = ControllerStateMachine.reduce(secondaryState, ControllerAction.LifecyclePause)
            hapticController.pauseAndCancel()
        }
    }

    fun dispatch(action: ControllerAction) {
        val prev = secondaryState
        val next = ControllerStateMachine.reduce(prev, action)
        secondaryState = next
        if (action is ControllerAction.SelectGear) {
            hapticController.triggerMechanicalControl(MechanicalControlType.GEAR_SHIFT, next.gear != prev.gear)
        } else if (action is ControllerAction.ToggleEBrake) {
            hapticController.triggerMechanicalControl(MechanicalControlType.E_BRAKE)
        }
    }

    val processedSteering = remember(currentRawOrientation, combinedCalTick, steeringSettings) {
        steeringEngine.processOrientation(currentRawOrientation, System.currentTimeMillis(), SteeringEngine.ANDROID_DEVICE_AXIS_Z)
    }

    LaunchedEffect(processedSteering) {
        dispatch(ControllerAction.CheckAutoCancel(processedSteering.rawAngleDegrees))
        hapticController.onSteeringUpdated(
            processedSteering.rawAngleDegrees,
            processedSteering.visualWheelDegrees,
            steeringSettings.maxAngleDegrees,
            steeringSettings.effectiveDeadZoneDegrees(),
            processedSteering.isCalibrationValid
        )
    }

    var lastTxMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(processedSteering, brakeValue, gasValue, secondaryState, isCalibrated) {
        val now = System.currentTimeMillis()
        if ((now - lastTxMs) >= 16L) {
            lastTxMs = now
            onStateUpdated(
                ControllerState(
                    sessionId = "local-wifi-session",
                    sequenceNumber = now,
                    timestampMs = now,
                    steering = processedSteering.normalizedSteering,
                    rawAngleDegrees = processedSteering.rawAngleDegrees,
                    accelerator = gasValue,
                    brake = brakeValue,
                    handbrake = secondaryState.eBrakeEngaged,
                    calibrationValid = processedSteering.isCalibrationValid,
                    sensorValid = true,
                    appActive = true
                ),
                secondaryState
            )
        }
    }

    val latestOrientation by rememberUpdatedState(currentRawOrientation)
    val latestBrake by rememberUpdatedState(brakeValue)
    val latestGas by rememberUpdatedState(gasValue)
    val latestSecondary by rememberUpdatedState(secondaryState)
    val latestCal by rememberUpdatedState(isCalibrated)

    LaunchedEffect(Unit) {
        while (isActive) {
            delay(20L)
            val now = System.currentTimeMillis()
            if ((now - lastTxMs) < 15L) continue
            lastTxMs = now
            val liveSteer = steeringEngine.processOrientation(latestOrientation, now, SteeringEngine.ANDROID_DEVICE_AXIS_Z)
            onStateUpdated(
                ControllerState(
                    sessionId = "local-wifi-session",
                    sequenceNumber = now,
                    timestampMs = now,
                    steering = liveSteer.normalizedSteering,
                    rawAngleDegrees = liveSteer.rawAngleDegrees,
                    accelerator = latestGas,
                    brake = latestBrake,
                    handbrake = latestSecondary.eBrakeEngaged,
                    calibrationValid = latestCal && liveSteer.isCalibrationValid,
                    sensorValid = true,
                    appActive = true
                ),
                latestSecondary
            )
        }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF101319))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        // LEFT COLUMN: Quick Cab Switches + Blinker L + Analog Brake Pedal
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(142.dp).fillMaxHeight()
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Ets2ActionButton(Ets2KeymapCatalog.byId.getValue("light_mode"), telemetry = telemetry, isPending = "light_mode" in pendingButtons, telemetryClient = ets2Client, haptics = hapticController, modifier = Modifier.weight(1f).height(58.dp))
                Ets2ActionButton(Ets2KeymapCatalog.byId.getValue("wipers"), telemetry = telemetry, isPending = "wipers" in pendingButtons, telemetryClient = ets2Client, haptics = hapticController, modifier = Modifier.weight(1f).height(58.dp))
            }
            TurnIndicatorButton(
                isRightArrow = false,
                isActive = if (telemetry.sdkActive) telemetry.blinkerLeftActive else secondaryState.turnIndicatorLeft,
                onToggle = { dispatch(ControllerAction.ToggleLeftIndicator) },
                sizeDp = 44.dp
            )
            AnalogPedalView(
                pedalType = PedalType.BRAKE,
                pedalSettings = brakeSettings,
                resetToken = lifecyclePauseToken,
                onValueChanged = { brakeValue = it },
                onHapticSample = { v, t -> hapticController.onPedalUpdated(HapticPedalId.BRAKE, v, t) },
                modifier = Modifier.width(88.dp).weight(1f)
            )
        }

        // CENTER COLUMN: Live ETS2 RPM Bar + Speed/Gear Telemetry HUD + Gyroscope Steering Wheel + Tell-Tales
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.weight(1f).fillMaxHeight()
        ) {
            RpmLedBarWidget(telemetry = telemetry, ledCount = 16, direction = "center-out", modifier = Modifier.fillMaxWidth().height(26.dp))

            // Compact Live ETS2 Readout Strip
            val (spdStr, spdUnit) = Ets2Units.formatBinding("speedMps", if (telemetry.sdkActive) telemetry.speedMps else null, units)
            val (airStr, airUnit) = Ets2Units.formatBinding("airPressureKpa", if (telemetry.sdkActive) telemetry.airPressureKpa else null, units)
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF151923))
                    .border(1.dp, Color(0xFF283040), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("$spdStr $spdUnit", color = Color(0xFF00E5FF), fontSize = 18.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
                Text(if (telemetry.sdkActive) telemetry.gearLabel else "N", color = Color(0xFFFF9900), fontSize = 18.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
                Text(if (telemetry.sdkActive) "${telemetry.rpm.toInt()} RPM" else "-- RPM", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text("AIR $airStr $airUnit", color = if (telemetry.airPressureWarning) Color(0xFFFF334B) else Color(0xFF9AA7B8), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }

            // Gyroscope Steering Wheel + Left/Right Paddles
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                PaddleShifterView(
                    isPlusSide = false,
                    isActive = secondaryState.paddleMinusActive,
                    onPress = { dispatch(ControllerAction.PressPaddleMinus) },
                    onRelease = { dispatch(ControllerAction.ReleasePaddleMinus) },
                    modifier = Modifier.size(34.dp, 96.dp)
                )
                SteeringWheelView(
                    steeringAngleDegrees = processedSteering.visualWheelDegrees,
                    maxVisualLockDegrees = steeringSettings.visualMaxWheelDegrees,
                    isHornActive = secondaryState.hornActive,
                    onHornPress = { dispatch(ControllerAction.PressHorn) },
                    onHornRelease = { dispatch(ControllerAction.ReleaseHorn) },
                    wheelSize = 172.dp
                )
                PaddleShifterView(
                    isPlusSide = true,
                    isActive = secondaryState.paddlePlusActive,
                    onPress = { dispatch(ControllerAction.PressPaddlePlus) },
                    onRelease = { dispatch(ControllerAction.ReleasePaddlePlus) },
                    modifier = Modifier.size(34.dp, 96.dp)
                )
            }

            SteeringTrimBar(
                normalizedSteering = processedSteering.normalizedSteering,
                isCalibrated = isCalibrated,
                onRecalibrate = {
                    steeringEngine.calibrate(currentRawOrientation)
                    hapticController.resetOnCalibration()
                    hapticController.triggerTactileControl(TactileControlType.CALIBRATE)
                    calibrationTick++
                }
            )
            TelltaleBarWidget(telemetry = telemetry, modifier = Modifier.fillMaxWidth())
        }

        // RIGHT COLUMN: Engine Crank + Cruise + Eng Brake + P/R/N/D + Analog Gas Pedal
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(156.dp).fillMaxHeight()
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                Ets2ActionButton(Ets2KeymapCatalog.byId.getValue("engine_crank"), telemetry = telemetry, isPending = "engine_crank" in pendingButtons, telemetryClient = ets2Client, haptics = hapticController, modifier = Modifier.weight(1f).height(58.dp))
                Ets2ActionButton(Ets2KeymapCatalog.byId.getValue("engine_brake_toggle"), telemetry = telemetry, isPending = "engine_brake_toggle" in pendingButtons, telemetryClient = ets2Client, haptics = hapticController, modifier = Modifier.weight(1f).height(58.dp))
                Ets2ActionButton(Ets2KeymapCatalog.byId.getValue("cruise_toggle"), telemetry = telemetry, isPending = "cruise_toggle" in pendingButtons, telemetryClient = ets2Client, haptics = hapticController, modifier = Modifier.weight(1f).height(58.dp))
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                TurnIndicatorButton(
                    isRightArrow = true,
                    isActive = if (telemetry.sdkActive) telemetry.blinkerRightActive else secondaryState.turnIndicatorRight,
                    onToggle = { dispatch(ControllerAction.ToggleRightIndicator) },
                    sizeDp = 42.dp
                )
                GearSelector(
                    activeGear = secondaryState.gear,
                    onGearSelected = { dispatch(ControllerAction.SelectGear(it)) },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Ets2ActionButton(Ets2KeymapCatalog.byId.getValue("parking_brake"), telemetry = telemetry, isPending = "parking_brake" in pendingButtons, telemetryClient = ets2Client, haptics = hapticController, onBlockedFeedback = onBlockedBanner, modifier = Modifier.fillMaxWidth().height(56.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1A2230))
                            .border(1.dp, Color(0xFF00E5FF), RoundedCornerShape(8.dp))
                            .clickable { onOpenAllButtons() }
                    ) {
                        Text("49 BTNS →", color = Color(0xFF00E5FF), fontSize = 9.sp, fontWeight = FontWeight.Black)
                    }
                }
                AnalogPedalView(
                    pedalType = PedalType.ACCELERATOR,
                    pedalSettings = acceleratorSettings,
                    resetToken = lifecyclePauseToken,
                    onValueChanged = { gasValue = it },
                    onHapticSample = { v, t -> hapticController.onPedalUpdated(HapticPedalId.ACCELERATOR, v, t) },
                    modifier = Modifier.width(82.dp).fillMaxHeight()
                )
            }
        }
    }
}

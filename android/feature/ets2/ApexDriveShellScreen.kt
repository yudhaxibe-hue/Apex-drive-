package com.apexdrive.feature.ets2

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.haptics.HapticFeedbackController
import com.apexdrive.core.haptics.HapticPedalId
import com.apexdrive.core.haptics.MechanicalControlType
import com.apexdrive.core.haptics.TactileControlType
import com.apexdrive.core.model.*
import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringInputMode
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.steering.ThemeMode
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.Ets2TelemetryState
import com.apexdrive.core.ui.ApexPalette
import com.apexdrive.feature.controller.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ApexDriveMode(val label: String, val icon: ImageVector) {
    DRIVE("DRIVE", Icons.Rounded.DirectionsCar),
    HYBRID("HYBRID", Icons.Rounded.ViewQuilt),
    CLUSTER("CLUSTER", Icons.Rounded.Speed),
    BUTTONS("CAB KEYS", Icons.Rounded.GridView),
    DASHBOARD("SIM DASH", Icons.Rounded.Tune),
    TRACKPAD("TRACKPAD", Icons.Rounded.TouchApp)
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
    cockpitLayoutSettings: com.apexdrive.core.steering.CockpitLayoutSettings = com.apexdrive.core.steering.CockpitLayoutSettings(),
    lifecyclePauseToken: Int,
    externalCalibrationTick: Int,
    hapticController: HapticFeedbackController,
    ets2Client: Ets2TelemetryClient,
    layoutStore: ApexDashLayoutStore,
    unitPreferences: UnitPreferences = UnitPreferences(),
    initialMode: ApexDriveMode = ApexDriveMode.DRIVE,
    initialBanner: String? = null,
    secondaryStateOverride: SecondaryControlsState? = null,
    onSecondaryStateChanged: ((SecondaryControlsState) -> Unit)? = null,
    onUnitsChanged: (UnitPreferences) -> Unit = {},
    onQuickCalibrate: () -> Unit = {},
    onInputModeSelected: (SteeringInputMode) -> Unit = {},
    onPresetSelected: ((com.apexdrive.core.steering.SimSteeringPreset) -> Unit)? = null,
    onStateUpdated: (ControllerState, SecondaryControlsState) -> Unit,
    onOpenSettings: () -> Unit,
    themeMode: ThemeMode = ThemeMode.DARK,
    onThemeModeChanged: (ThemeMode) -> Unit = {},
    onOpenKeymapping: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val telemetry by ets2Client.telemetry.collectAsState()
    val pendingButtons by ets2Client.pendingButtons.collectAsState()
    val clientBanner by ets2Client.statusBanner.collectAsState()
    val incomingDash by ets2Client.incomingDashJson.collectAsState()

    var activeMode by remember { mutableStateOf(initialMode) }
    var autoSwitchedOnce by remember { mutableStateOf(false) }
    var localBanner by remember { mutableStateOf(initialBanner) }
    var centerToastVisible by remember { mutableStateOf(false) }

    LaunchedEffect(centerToastVisible) {
        if (centerToastVisible) {
            delay(1500L)
            centerToastVisible = false
        }
    }
    var internalSecondaryState by remember { mutableStateOf(SecondaryControlsState()) }
    val activeSecondaryState = secondaryStateOverride ?: internalSecondaryState
    fun updateSecondaryState(next: SecondaryControlsState) {
        if (secondaryStateOverride != null && onSecondaryStateChanged != null) {
            onSecondaryStateChanged(next)
        } else {
            internalSecondaryState = next
            onSecondaryStateChanged?.invoke(next)
        }
    }

    LaunchedEffect(activeMode) {
        if (activeMode != ApexDriveMode.DRIVE && activeMode != ApexDriveMode.HYBRID) {
            val pausedSecondary = ControllerStateMachine.reduce(activeSecondaryState, ControllerAction.LifecyclePause)
            updateSecondaryState(pausedSecondary)
            hapticController.pauseAndCancel()
            onStateUpdated(
                ControllerState.neutral().copy(calibrationValid = steeringEngine.isCalibrated),
                pausedSecondary
            )
        }
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    LaunchedEffect(telemetry.sdkActive, telemetry.gameName) {
        if (telemetry.sdkActive && !autoSwitchedOnce && activeMode == ApexDriveMode.DRIVE) {
            autoSwitchedOnce = true
            val isGta = telemetry.gameName.contains("GTA", ignoreCase = true)
            localBanner = if (isGta) {
                "GTA V Active — DRIVE mode ready"
            } else {
                "ETS2 Telemetry Active — switch to HYBRID or CLUSTER in the Cab Menu anytime"
            }
        }
    }

    LaunchedEffect(incomingDash) {
        val raw = incomingDash ?: return@LaunchedEffect
        val res = layoutStore.importJson(raw)
        if (res.ok) {
            localBanner = "Loaded pushed .apexdash layout: ${res.profile?.name ?: "Custom"}"
            activeMode = ApexDriveMode.DASHBOARD
        } else {
            localBanner = "Rejected pushed .apexdash: ${res.errors.firstOrNull() ?: "invalid"}"
        }
        ets2Client.clearIncomingDash()
    }

    LaunchedEffect(localBanner) {
        if (localBanner != null) {
            delay(3600L)
            localBanner = null
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        scrimColor = Color.Black.copy(alpha = 0.72f),
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = ApexPalette.MatteGridBg,
                drawerContentColor = ApexPalette.TextPrimary,
                modifier = Modifier.width(284.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("QUICK CONTROLS", color = ApexPalette.AmberGlow, fontSize = 12.sp, fontWeight = FontWeight.Black)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(ApexPalette.SlateSurface)
                                .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isConnectedToPc) ApexPalette.GreenOk else ApexPalette.AmberGlow)
                            )
                            Text(
                                text = if (isConnectedToPc) "$targetHost • ${latencyMs}ms" else "Host not paired",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text("STEERING SOURCE", color = ApexPalette.CyanTelemetry, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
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
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) ApexPalette.CyanTelemetry.copy(alpha = 0.18f) else ApexPalette.SlateSurface)
                                        .border(1.dp, if (active) ApexPalette.CyanTelemetry else ApexPalette.BrushedBezel, RoundedCornerShape(8.dp))
                                        .clickable { onInputModeSelected(mode) }
                                ) {
                                    Text(shortLabel, color = if (active) ApexPalette.CyanTelemetry else ApexPalette.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Text("SIM PRESET", color = ApexPalette.AmberGlow, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                            com.apexdrive.core.steering.SimSteeringPresets.all.forEach { preset ->
                                val shortName = when (preset.id) {
                                    "ets2_180" -> "ETS2"
                                    "ats_highway" -> "ATS"
                                    "ac_track" -> "AC"
                                    else -> "Rally"
                                }
                                val active = steeringSettings.maxAngleDegrees == preset.settings.maxAngleDegrees &&
                                    steeringSettings.responseCurve == preset.settings.responseCurve
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (active) ApexPalette.AmberGlow.copy(alpha = 0.2f) else ApexPalette.SlateSurface)
                                        .border(1.dp, if (active) ApexPalette.AmberGlow else ApexPalette.BrushedBezel, RoundedCornerShape(7.dp))
                                        .clickable {
                                            onPresetSelected?.invoke(preset)
                                            scope.launch { drawerState.close() }
                                        }
                                ) {
                                    Text(shortName, color = if (active) ApexPalette.AmberGlow else ApexPalette.TextSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Text("THEME", color = ApexPalette.CyanTelemetry, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                            ThemeMode.entries.forEach { tm ->
                                val active = themeMode == tm
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(30.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (active) ApexPalette.CyanTelemetry.copy(alpha = 0.2f) else ApexPalette.SlateSurface)
                                        .border(1.dp, if (active) ApexPalette.CyanTelemetry else ApexPalette.BrushedBezel, RoundedCornerShape(7.dp))
                                        .clickable { onThemeModeChanged(tm) }
                                ) {
                                    Text(tm.label, color = if (active) ApexPalette.CyanTelemetry else ApexPalette.TextSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                scope.launch { drawerState.close() }
                                onOpenKeymapping()
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().height(34.dp)
                        ) {
                            Text("58-Key Keymapping", color = ApexPalette.AmberGlow, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                if (steeringSettings.inputMode != SteeringInputMode.STEER_BUTTONS) {
                                    onQuickCalibrate()
                                    hapticController.triggerMechanicalControl(MechanicalControlType.GEAR_SHIFT, true)
                                    centerToastVisible = true
                                }
                                scope.launch { drawerState.close() }
                            },
                            enabled = steeringSettings.inputMode != SteeringInputMode.STEER_BUTTONS,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f).height(36.dp)
                        ) {
                            Text("Recalibrate Gyro", color = ApexPalette.GreenOk, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        Button(
                            onClick = {
                                scope.launch { drawerState.close() }
                                onOpenSettings()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ApexPalette.AmberGlow),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(0.8f).height(36.dp)
                        ) {
                            Text("Settings", color = ApexPalette.DeepCharcoal, fontSize = 10.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
            }
        }
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(ApexPalette.MatteGridBg)
        ) {
            val cutoutInsets = WindowInsets.displayCutout.asPaddingValues()
            val layoutDir = androidx.compose.ui.platform.LocalLayoutDirection.current
            val symHorizontalSafe = maxOf(
                cutoutInsets.calculateLeftPadding(layoutDir),
                cutoutInsets.calculateRightPadding(layoutDir)
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = symHorizontalSafe)
            ) {
            // Single clean 42dp Top Cab Header Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .testTag("shell_top_bar")
                    .fillMaxWidth()
                    .height(42.dp)
                    .background(Color(0xFF13151B))
                    .border(0.8.dp, ApexPalette.BrushedBezel)
                    .padding(horizontal = 8.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ApexPalette.SlateSurface)
                        .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(8.dp))
                        .clickable { scope.launch { drawerState.open() } }
                ) {
                    Icon(Icons.Rounded.Menu, contentDescription = "Menu", tint = ApexPalette.AmberGlow, modifier = Modifier.size(18.dp))
                }

                // Live Connection Pill (fixed min width + tnum prevents 1->2->3 digit ms horizontal jitter)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .widthIn(min = 104.dp)
                        .height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ApexPalette.SlateSurface)
                        .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(8.dp))
                        .clickable { onOpenSettings() }
                        .padding(horizontal = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isConnectedToPc) ApexPalette.GreenOk else ApexPalette.AmberGlow)
                    )
                    Text(
                        text = if (isConnectedToPc) "PC • ${latencyMs} ms" else "PAIR HOST",
                        color = ApexPalette.TextPrimary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // Mode Switcher Pills (horizontally scrollable for zero overflow at fontScale=1.3)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                ) {
                    ApexDriveMode.entries.forEach { mode ->
                        val active = activeMode == mode
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) ApexPalette.AmberGlow.copy(alpha = 0.22f) else ApexPalette.SlateSurface)
                                .border(1.dp, if (active) ApexPalette.AmberGlow else ApexPalette.BrushedBezel, RoundedCornerShape(8.dp))
                                .clickable { activeMode = mode }
                                .padding(horizontal = 10.dp)
                        ) {
                            Text(
                                text = mode.label,
                                color = if (active) ApexPalette.AmberGlow else ApexPalette.TextSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                        }
                    }

                    if (isConnectedToPc || telemetry.wsConnected || telemetry.sdkActive) {
                        val upperGame = telemetry.gameName.uppercase()
                        val gameLabel = when {
                            upperGame.contains("GTA") -> "GTA V"
                            upperGame.contains("ATS") -> "ATS"
                            upperGame.contains("ETS") || upperGame.contains("EURO TRUCK") -> "ETS2"
                            else -> telemetry.gameName.ifBlank { "ETS2" }.take(8)
                        }
                        val gameColor = if (gameLabel == "GTA V") ApexPalette.GreenOk else ApexPalette.CyanTelemetry
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(gameColor.copy(alpha = 0.14f))
                                .border(1.dp, gameColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 7.dp)
                                .testTag("active_game_badge")
                        ) {
                            Text(
                                text = gameLabel,
                                color = gameColor,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (telemetry.sdkActive) {
                        val (spdStr, spdUnit) = Ets2Units.formatBinding("speedMps", telemetry.speedMps, unitPreferences)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF13222A))
                                .border(1.dp, ApexPalette.CyanTelemetry.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp)
                        ) {
                            Text(
                                text = "$spdStr $spdUnit • ${telemetry.gearLabel}",
                                color = ApexPalette.CyanTelemetry,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }

                // 1-Tap Center Calibration + Settings
                val centerEnabled = steeringSettings.inputMode != SteeringInputMode.STEER_BUTTONS
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ApexPalette.SlateSurface.copy(alpha = if (centerEnabled) 1f else 0.45f))
                        .border(
                            1.dp,
                            if (centerEnabled) ApexPalette.GreenOk.copy(alpha = 0.6f) else ApexPalette.BrushedBezel.copy(alpha = 0.5f),
                            RoundedCornerShape(8.dp)
                        )
                        .then(
                            if (centerEnabled) {
                                Modifier.clickable {
                                    onQuickCalibrate()
                                    hapticController.triggerMechanicalControl(MechanicalControlType.GEAR_SHIFT, true)
                                    centerToastVisible = true
                                }
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 9.dp)
                ) {
                    Text(
                        "CENTER",
                        color = if (centerEnabled) ApexPalette.GreenOk else ApexPalette.TextSecondary.copy(alpha = 0.45f),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ApexPalette.SlateSurface)
                        .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(8.dp))
                        .clickable { onOpenSettings() }
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = ApexPalette.CyanTelemetry, modifier = Modifier.size(17.dp))
                }
            }

            AnimatedVisibility(visible = centerToastVisible) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(ApexPalette.GreenOk.copy(alpha = 0.22f))
                            .border(1.dp, ApexPalette.GreenOk, RoundedCornerShape(999.dp))
                            .padding(horizontal = 14.dp, vertical = 3.dp)
                    ) {
                        Text(
                            "Steering Centered",
                            color = ApexPalette.GreenOk,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            // Ephemeral feedback / error banner
            val bannerText = localBanner ?: clientBanner
            AnimatedVisibility(visible = bannerText != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF281911))
                        .border(0.6.dp, ApexPalette.AmberGlow)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        bannerText.orEmpty(),
                        color = ApexPalette.AmberGlow,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Active Tab Content (Full Quality preserved cockpit & ETS2 modules)
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val speedKmh = telemetry.speedMps * 3.6f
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
                            cockpitLayoutSettings = cockpitLayoutSettings,
                            lifecyclePauseToken = lifecyclePauseToken,
                            externalCalibrationTick = externalCalibrationTick,
                            hapticController = hapticController,
                            vehicleSpeedKmh = speedKmh,
                            ets2Telemetry = telemetry,
                            unitPreferences = unitPreferences,
                            ets2Client = ets2Client,
                            pendingButtons = pendingButtons,
                            showStatusPill = false,
                            secondaryStateOverride = activeSecondaryState,
                            onSecondaryStateChanged = ::updateSecondaryState,
                            onStateUpdated = onStateUpdated,
                            onOpenSettings = onOpenSettings,
                            onInputModeSelected = onInputModeSelected,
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
                            units = unitPreferences,
                            ets2Client = ets2Client,
                            secondaryStateOverride = activeSecondaryState,
                            onSecondaryStateChanged = ::updateSecondaryState,
                            onStateUpdated = onStateUpdated,
                            onOpenAllButtons = { activeMode = ApexDriveMode.BUTTONS },
                            onBlockedBanner = { localBanner = it },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    ApexDriveMode.CLUSTER -> {
                        Ets2ClusterAndJobView(
                            telemetry = telemetry,
                            units = unitPreferences,
                            telemetryClient = ets2Client,
                            onOpenConnectionAndQr = onOpenSettings,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    ApexDriveMode.BUTTONS -> {
                        Ets2ButtonBoxView(
                            telemetry = telemetry,
                            pendingButtons = pendingButtons,
                            telemetryClient = ets2Client,
                            haptics = hapticController,
                            onBlockedFeedback = { localBanner = it },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    ApexDriveMode.DASHBOARD -> {
                        ModularDashboardView(
                            layoutStore = layoutStore,
                            telemetry = telemetry,
                            pendingButtons = pendingButtons,
                            units = unitPreferences,
                            telemetryClient = ets2Client,
                            haptics = hapticController,
                            onBannerMessage = { localBanner = it },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    ApexDriveMode.TRACKPAD -> {
                        TrackpadScreen(
                            ets2Client = ets2Client,
                            haptics = hapticController,
                            isConnected = isConnectedToPc || telemetry.wsConnected,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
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
    secondaryStateOverride: SecondaryControlsState? = null,
    onSecondaryStateChanged: ((SecondaryControlsState) -> Unit)? = null,
    onStateUpdated: (ControllerState, SecondaryControlsState) -> Unit,
    onOpenAllButtons: () -> Unit,
    onBlockedBanner: (String) -> Unit,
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
    var touchWheelNormalized by remember(steeringSettings.inputMode) { mutableFloatStateOf(0.0f) }
    var buttonLeftHeld by remember(steeringSettings.inputMode) { mutableStateOf(false) }
    var buttonRightHeld by remember(steeringSettings.inputMode) { mutableStateOf(false) }
    var buttonSteerNormalized by remember(steeringSettings.inputMode) { mutableFloatStateOf(0.0f) }
    var calibrationTick by remember { mutableIntStateOf(0) }
    val combinedCalTick = calibrationTick + externalCalibrationTick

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
            buttonSteerNormalized = if (kotlin.math.abs(delta) <= step) targetDir else (buttonSteerNormalized + kotlin.math.sign(delta) * step).coerceIn(-1f, 1f)
            if (targetDir == 0f && buttonSteerNormalized == 0f) break
            delay(16L)
        }
    }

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

    val processedSteering = remember(
        currentRawOrientation,
        steeringSettings,
        combinedCalTick,
        touchWheelNormalized,
        buttonSteerNormalized,
        telemetry.speedMps
    ) {
        val speedKmh = telemetry.speedMps * 3.6f
        when (steeringSettings.inputMode) {
            SteeringInputMode.GYRO -> steeringEngine.processOrientation(
                currentOrientation = currentRawOrientation,
                axisZ = SteeringEngine.ANDROID_DEVICE_AXIS_Z,
                vehicleSpeedKmh = speedKmh
            )
            SteeringInputMode.TOUCH_WHEEL -> steeringEngine.processManualInput(touchWheelNormalized, vehicleSpeedKmh = speedKmh)
            SteeringInputMode.STEER_BUTTONS -> steeringEngine.processManualInput(buttonSteerNormalized, vehicleSpeedKmh = speedKmh)
        }
    }

    LaunchedEffect(
        processedSteering.rawAngleDegrees,
        processedSteering.visualWheelDegrees,
        processedSteering.isCalibrationValid,
        steeringSettings.inputMode
    ) {
        if (steeringSettings.inputMode == SteeringInputMode.GYRO || steeringSettings.inputMode == SteeringInputMode.TOUCH_WHEEL) {
            hapticController.onSteeringUpdated(
                rawAngleDegrees = processedSteering.rawAngleDegrees,
                visualWheelDegrees = processedSteering.visualWheelDegrees,
                maxAngleDegrees = if (steeringSettings.inputMode == SteeringInputMode.TOUCH_WHEEL) steeringSettings.touchWheelMaxDegrees else steeringSettings.maxAngleDegrees,
                deadZoneDegrees = steeringSettings.effectiveDeadZoneDegrees(),
                isCalibrated = processedSteering.isCalibrationValid
            )
        }
    }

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

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxSize()
            .background(ApexPalette.MatteGridBg)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        // Left: Brake Pedal + Turn L + Paddle -
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxHeight()
        ) {
            AnalogPedalView(
                pedalType = PedalType.BRAKE,
                pedalSettings = brakeSettings,
                resetToken = lifecyclePauseToken,
                onValueChanged = { v -> brakeValue = v },
                onHapticSample = { v, eng -> hapticController.onPedalUpdated(HapticPedalId.BRAKE, v, eng) },
                modifier = Modifier.width(52.dp).fillMaxHeight(0.84f).testTag("hybrid_brake_pedal")
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxHeight()
            ) {
                TurnIndicatorButton(
                    isRightArrow = false,
                    isActive = secondaryState.turnIndicatorLeft,
                    onToggle = { updateSecondaryState(ControllerStateMachine.reduce(secondaryState, ControllerAction.ToggleLeftIndicator)) },
                    sizeDp = 48.dp
                )
                PaddleShifterView(
                    isPlusSide = false,
                    isActive = secondaryState.paddleMinusActive,
                    onPress = { updateSecondaryState(ControllerStateMachine.reduce(secondaryState, ControllerAction.PressPaddleMinus)) },
                    onRelease = { updateSecondaryState(ControllerStateMachine.reduce(secondaryState, ControllerAction.ReleasePaddleMinus)) },
                    modifier = Modifier.width(34.dp).height(88.dp)
                )
            }
        }

        // Center-Left: Steering Wheel / Touch Wheel / Steer Keys
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.width(134.dp).fillMaxHeight()
        ) {
            if (steeringSettings.inputMode == SteeringInputMode.STEER_BUTTONS) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SteerButtonPad(
                            isRight = false,
                            isPressed = buttonLeftHeld,
                            onPress = { buttonLeftHeld = true },
                            onRelease = { buttonLeftHeld = false },
                            modifier = Modifier.width(64.dp).height(92.dp)
                        )
                        SteerButtonPad(
                            isRight = true,
                            isPressed = buttonRightHeld,
                            onPress = { buttonRightHeld = true },
                            onRelease = { buttonRightHeld = false },
                            modifier = Modifier.width(64.dp).height(92.dp)
                        )
                    }
                    val currentSecondaryState by rememberUpdatedState(secondaryState)
                    val currentUpdateSecondaryState by rememberUpdatedState<(SecondaryControlsState) -> Unit> { next ->
                        updateSecondaryState(next)
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (secondaryState.hornActive) Color(0xFF3E1818) else ApexPalette.SlateSurface)
                            .border(1.2.dp, if (secondaryState.hornActive) ApexPalette.RedAlert else ApexPalette.BrushedBezel, RoundedCornerShape(10.dp))
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    hapticController.triggerTactileControl(TactileControlType.HORN)
                                    currentUpdateSecondaryState(ControllerStateMachine.reduce(currentSecondaryState, ControllerAction.PressHorn))
                                    try {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.find { it.id == down.id }
                                            if (change == null || !change.pressed) break
                                        }
                                    } finally {
                                        currentUpdateSecondaryState(ControllerStateMachine.reduce(currentSecondaryState, ControllerAction.ReleaseHorn))
                                    }
                                }
                            }
                    ) {
                        Text("HORN", color = ApexPalette.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Black)
                    }
                    SteeringTrimBar(
                        normalizedSteering = processedSteering.normalizedSteering,
                        isCalibrated = true,
                        onRecalibrate = { buttonSteerNormalized = 0f },
                        widthDp = 132.dp
                    )
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SteeringWheelView(
                        steeringAngleDegrees = processedSteering.visualWheelDegrees,
                        maxVisualLockDegrees = if (steeringSettings.inputMode == SteeringInputMode.TOUCH_WHEEL) {
                            steeringSettings.touchWheelMaxDegrees
                        } else {
                            steeringSettings.visualMaxWheelDegrees
                        },
                        isHornActive = secondaryState.hornActive,
                        onHornPress = {
                            hapticController.triggerTactileControl(TactileControlType.HORN)
                            updateSecondaryState(ControllerStateMachine.reduce(secondaryState, ControllerAction.PressHorn))
                        },
                        onHornRelease = { updateSecondaryState(ControllerStateMachine.reduce(secondaryState, ControllerAction.ReleaseHorn)) },
                        touchWheelEnabled = steeringSettings.inputMode == SteeringInputMode.TOUCH_WHEEL,
                        touchSelfCenter = steeringSettings.touchSelfCenterOnRelease,
                        resetTick = combinedCalTick + lifecyclePauseToken,
                        onTouchWheelNormalized = { touchWheelNormalized = it },
                        wheelSize = 146.dp
                    )
                    SteeringTrimBar(
                        normalizedSteering = processedSteering.normalizedSteering,
                        isCalibrated = if (steeringSettings.inputMode == SteeringInputMode.GYRO) remember(combinedCalTick) { steeringEngine.isCalibrated } else true,
                        onRecalibrate = {
                            if (steeringSettings.inputMode == SteeringInputMode.GYRO) {
                                steeringEngine.calibrate(currentRawOrientation)
                                calibrationTick++
                            } else {
                                touchWheelNormalized = 0f
                            }
                        },
                        widthDp = 132.dp
                    )
                }
            }
        }

        // Center Telemetry & Quick Cab Keys Column (compacted telemetry frees space for Cruise + Aux controls)
        Column(
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.weight(1f).fillMaxHeight().testTag("hybrid_center_col")
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.height(88.dp).fillMaxWidth()) {
                GearDrivetrainWidget(telemetry = telemetry, modifier = Modifier.weight(0.95f).fillMaxHeight().testTag("hybrid_gear_tile"))
                HybridMetricCard(
                    title = "SPEED",
                    binding = "speedMps",
                    telemetry = telemetry,
                    units = units,
                    accentColor = ApexPalette.CyanTelemetry,
                    progressFraction = if (telemetry.sdkActive && telemetry.rpmMax > 0f) (telemetry.rpm / telemetry.rpmMax).coerceIn(0f, 1f) else null,
                    progressColor = if (telemetry.rpmRedline) ApexPalette.RedAlert else ApexPalette.GreenOk,
                    modifier = Modifier.weight(1f).fillMaxHeight().testTag("hybrid_speed_tile")
                )
                HybridMetricCard(
                    title = "FUEL",
                    binding = "fuelLiters",
                    telemetry = telemetry,
                    units = units,
                    accentColor = ApexPalette.AmberGlow,
                    progressFraction = if (telemetry.sdkActive && telemetry.fuelCapacityLiters > 0f) (telemetry.fuelLiters / telemetry.fuelCapacityLiters).coerceIn(0f, 1f) else null,
                    progressColor = if (telemetry.fuelWarning) ApexPalette.RedAlert else ApexPalette.AmberGlow,
                    modifier = Modifier.weight(1f).fillMaxHeight().testTag("hybrid_fuel_tile")
                )
            }

            // Reclaimed space: Dedicated 4-button Cruise Control strip + Retarder/EngBrake/Wipers strip
            CruiseControlStrip(
                telemetry = telemetry,
                units = units,
                pendingButtons = pendingButtons,
                telemetryClient = ets2Client,
                haptics = hapticController,
                compact = false,
                modifier = Modifier.fillMaxWidth().height(42.dp).testTag("hybrid_cruise_strip")
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("hybrid_aux_strip")
            ) {
                listOf(
                    "engine_brake_toggle" to "E-BRK",
                    "retarder_down" to "RET -",
                    "retarder_up" to "RET +",
                    "wipers" to "WIPER"
                ).forEach { (aid, shortLbl) ->
                    Ets2KeymapCatalog.byId[aid]?.let { def ->
                        Ets2ActionButton(
                            actionDef = def,
                            labelOverride = shortLbl,
                            telemetry = telemetry,
                            isPending = aid in pendingButtons,
                            telemetryClient = ets2Client,
                            haptics = hapticController,
                            onBlockedFeedback = onBlockedBanner,
                            minTouchSize = 44.dp,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                }
            }

            TelltaleBarWidget(telemetry = telemetry, modifier = Modifier.fillMaxWidth().height(32.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.height(50.dp).fillMaxWidth().testTag("hybrid_quick_row")) {
                val quickIds = listOf("light_mode", "hazard", "cruise_toggle", "engine_crank")
                quickIds.forEach { aid ->
                    Ets2KeymapCatalog.byId[aid]?.let { def ->
                        Ets2ActionButton(
                            actionDef = def,
                            telemetry = telemetry,
                            isPending = aid in pendingButtons,
                            telemetryClient = ets2Client,
                            haptics = hapticController,
                            onBlockedFeedback = onBlockedBanner,
                            minTouchSize = 48.dp,
                            modifier = Modifier.weight(1f).fillMaxHeight().testTag("hybrid_quick_$aid")
                        )
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ApexPalette.SlateSurface)
                        .border(1.5.dp, ApexPalette.CyanTelemetry, RoundedCornerShape(10.dp))
                        .clickable { onOpenAllButtons() }
                        .padding(horizontal = 4.dp, vertical = 3.dp)
                        .testTag("hybrid_all_keys_btn")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Rounded.GridView, contentDescription = "All 58 Cab Keys", tint = ApexPalette.CyanTelemetry, modifier = Modifier.size(13.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(ApexPalette.CyanTelemetry.copy(alpha = 0.22f))
                                    .padding(horizontal = 3.dp, vertical = 0.5.dp)
                            ) {
                                Text("58", color = ApexPalette.CyanTelemetry, fontSize = 7.sp, fontWeight = FontWeight.Black, maxLines = 1)
                            }
                        }
                        Text("KEYS", color = ApexPalette.CyanTelemetry, fontSize = 8.sp, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // Right: Turn R (top symmetric) + Gear / Paddle + + Gas Pedal
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxHeight()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxHeight().padding(vertical = 4.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    GearSelector(
                        activeGear = secondaryState.gear,
                        onGearSelected = { g ->
                            val prev = secondaryState
                            val next = ControllerStateMachine.reduce(prev, ControllerAction.SelectGear(g))
                            updateSecondaryState(next)
                            hapticController.triggerMechanicalControl(MechanicalControlType.GEAR_SHIFT, changed = (next.gear != prev.gear))
                            val gearCmd = when (g) {
                                GearPosition.PARK -> "gear_park"
                                GearPosition.REVERSE -> "gear_reverse"
                                GearPosition.NEUTRAL -> "gear_neutral"
                                GearPosition.DRIVE -> "gear_drive"
                            }
                            ets2Client.sendButtonEvent(gearCmd, "tap")
                        },
                        scale = 0.68f,
                        modifier = Modifier.testTag("hybrid_gear_selector")
                    )
                    TurnIndicatorButton(
                        isRightArrow = true,
                        isActive = secondaryState.turnIndicatorRight,
                        onToggle = { updateSecondaryState(ControllerStateMachine.reduce(secondaryState, ControllerAction.ToggleRightIndicator)) },
                        sizeDp = 48.dp
                    )
                }
                PaddleShifterView(
                    isPlusSide = true,
                    isActive = secondaryState.paddlePlusActive,
                    onPress = { updateSecondaryState(ControllerStateMachine.reduce(secondaryState, ControllerAction.PressPaddlePlus)) },
                    onRelease = { updateSecondaryState(ControllerStateMachine.reduce(secondaryState, ControllerAction.ReleasePaddlePlus)) },
                    modifier = Modifier.width(34.dp).height(84.dp)
                )
            }
            AnalogPedalView(
                pedalType = PedalType.ACCELERATOR,
                pedalSettings = acceleratorSettings,
                resetToken = lifecyclePauseToken,
                onValueChanged = { v -> gasValue = v },
                onHapticSample = { v, eng -> hapticController.onPedalUpdated(HapticPedalId.ACCELERATOR, v, eng) },
                modifier = Modifier.width(52.dp).fillMaxHeight(0.84f).testTag("hybrid_gas_pedal")
            )
        }
    }
}

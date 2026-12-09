package com.apexdrive.feature.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexdrive.core.haptics.HapticSettings
import com.apexdrive.core.model.MassUnit
import com.apexdrive.core.model.PedalCurveType
import com.apexdrive.core.model.PedalSettings
import com.apexdrive.core.model.PressureUnit
import com.apexdrive.core.model.SpeedUnit
import com.apexdrive.core.model.TempUnit
import com.apexdrive.core.model.UnitPreferences
import com.apexdrive.core.steering.CockpitLayoutSettings
import com.apexdrive.core.steering.DriveLayoutStyle
import com.apexdrive.core.steering.ResponseCurveType
import com.apexdrive.core.steering.SimSteeringPresets
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringInputMode
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.steering.ThemeMode
import com.apexdrive.core.steering.TransportMode
import com.apexdrive.core.transport.ConnectionTelemetry
import com.apexdrive.core.transport.DiscoveredHost
import com.apexdrive.core.ui.ApexPalette
import com.apexdrive.core.update.UpdateState
import kotlin.math.roundToInt

private enum class SettingsTab(val title: String, val icon: ImageVector) {
    CONNECTION("Connection & QR", Icons.Rounded.Wifi),
    STEERING("Steering & 180° Adapt", Icons.Rounded.DirectionsCar),
    PEDALS_HAPTICS("Pedals & Haptics", Icons.Rounded.Tune),
    UPDATES_ETS2("Updates & ETS2", Icons.Rounded.SystemUpdateAlt)
}

@Composable
fun SteeringSettingsScreen(
    currentSettings: SteeringSettings,
    acceleratorSettings: PedalSettings,
    brakeSettings: PedalSettings,
    hapticSettings: HapticSettings = HapticSettings(),
    showSecondaryControls: Boolean,
    cockpitLayoutSettings: CockpitLayoutSettings = CockpitLayoutSettings(),
    onLayoutSettingsChanged: (CockpitLayoutSettings) -> Unit = {},
    telemetry: ConnectionTelemetry,
    discoveredHosts: List<DiscoveredHost> = emptyList(),
    isScanningHosts: Boolean = false,
    updateState: UpdateState = UpdateState.Idle,
    currentAppVersion: String = "2.0.0",
    unitPreferences: UnitPreferences = UnitPreferences(),
    onUnitsChanged: (UnitPreferences) -> Unit = {},
    onScanHosts: () -> Unit = {},
    onLaunchQrScanner: () -> Unit = {},
    onCheckUpdates: () -> Unit = {},
    onInstallUpdate: () -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
    transportMode: TransportMode = TransportMode.AUTO,
    onTransportModeChanged: (TransportMode) -> Unit = {},
    onConnectUsbAdb: () -> Unit = {},
    transmissionMode: String = "simple_auto",
    onTransmissionModeChanged: (String) -> Unit = {},
    themeMode: ThemeMode = ThemeMode.DARK,
    onThemeModeChanged: (ThemeMode) -> Unit = {},
    onOpenKeymapping: () -> Unit = {},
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
    var activeTab by remember { mutableStateOf(SettingsTab.CONNECTION) }
    var hostInput by remember(telemetry.targetHost) { mutableStateOf(telemetry.targetHost) }
    var portInput by remember(telemetry.targetPort) { mutableStateOf(telemetry.targetPort.toString()) }

    var inputMode by remember { mutableStateOf(currentSettings.inputMode) }
    var maxAngle by remember { mutableFloatStateOf(currentSettings.maxAngleDegrees) }
    var visualWheelLock by remember { mutableFloatStateOf(currentSettings.visualMaxWheelDegrees) }
    var touchWheelMax by remember { mutableFloatStateOf(currentSettings.touchWheelMaxDegrees) }
    var deadZoneDeg by remember { mutableFloatStateOf(currentSettings.deadZoneDegrees) }
    var sensitivity by remember { mutableFloatStateOf(currentSettings.sensitivity) }
    var curveType by remember { mutableStateOf(currentSettings.responseCurve) }
    var adaptRatio20 by remember { mutableFloatStateOf(currentSettings.adaptRatioAt20Percent) }
    var speedAdaptiveDamping by remember { mutableStateOf(currentSettings.speedAdaptiveDamping) }
    var touchSelfCenter by remember { mutableStateOf(currentSettings.touchSelfCenterOnRelease) }
    var smoothingMs by remember { mutableFloatStateOf(currentSettings.smoothingTimeConstantSeconds * 1000f) }
    var invertAxis by remember { mutableStateOf(currentSettings.invertDirection) }

    var accelSens by remember { mutableFloatStateOf(acceleratorSettings.sensitivity) }
    var accelCurve by remember { mutableStateOf(acceleratorSettings.responseCurve) }
    var brakeSens by remember { mutableFloatStateOf(brakeSettings.sensitivity) }
    var brakeCurve by remember { mutableStateOf(brakeSettings.responseCurve) }
    var secondaryVisible by remember { mutableStateOf(showSecondaryControls) }
    var draftLayout by remember(cockpitLayoutSettings) { mutableStateOf(cockpitLayoutSettings) }

    var hapticsEnabled by remember { mutableStateOf(hapticSettings.enabled) }
    var hapticIntensity by remember { mutableFloatStateOf(hapticSettings.intensityFraction) }
    var hapticSteerInterval by remember { mutableFloatStateOf(hapticSettings.steeringTickIntervalDegrees) }
    var hapticCenterNotch by remember { mutableStateOf(hapticSettings.steeringCenterNotchEnabled) }
    var hapticLockThud by remember { mutableStateOf(hapticSettings.steeringLockThudEnabled) }
    var hapticPedals by remember { mutableStateOf(hapticSettings.pedalHapticsEnabled) }
    var hapticControls by remember { mutableStateOf(hapticSettings.controlsHapticsEnabled) }
    var hapticRoadRumble by remember { mutableStateOf(hapticSettings.roadRumbleHapticsEnabled) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xD80A0C10))
            .padding(10.dp)
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.94f)
                .clip(RoundedCornerShape(14.dp))
                .background(ApexPalette.SlateSurface)
                .border(1.5.dp, ApexPalette.BrushedBezel, RoundedCornerShape(14.dp))
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ApexPalette.MatteGridBg)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, tint = ApexPalette.AmberGlow, modifier = Modifier.size(18.dp))
                    Text("APEXDRIVE CAB SETTINGS", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
                    val statusText = when {
                        telemetry.isConnected -> "LINKED • ${telemetry.rttMs}ms"
                        isScanningHosts -> "DISCOVERING"
                        discoveredHosts.isEmpty() -> "0 HOSTS"
                        else -> "OFFLINE"
                    }
                    val statusBg = when {
                        telemetry.isConnected -> ApexPalette.GreenOk.copy(alpha = 0.2f)
                        isScanningHosts -> ApexPalette.AmberGlow.copy(alpha = 0.2f)
                        else -> ApexPalette.BrushedBezel.copy(alpha = 0.35f)
                    }
                    val statusFg = when {
                        telemetry.isConnected -> ApexPalette.GreenOk
                        isScanningHosts -> ApexPalette.AmberGlow
                        else -> ApexPalette.TextSecondary
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(statusBg)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = statusText,
                            color = statusFg,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(8.dp), modifier = Modifier.height(32.dp)) {
                        Text("Cancel", color = ApexPalette.TextSecondary, fontSize = 11.sp)
                    }
                    Button(
                        onClick = {
                            val parsedPort = portInput.toIntOrNull()?.coerceIn(1024, 65535) ?: 53535
                            onSaveAll(
                                SteeringSettings(
                                    inputMode = inputMode,
                                    maxAngleDegrees = maxAngle.coerceIn(30f, 180f),
                                    visualMaxWheelDegrees = visualWheelLock.coerceIn(60f, 180f),
                                    touchWheelMaxDegrees = touchWheelMax.coerceIn(180f, 360f),
                                    deadZoneDegrees = deadZoneDeg.coerceIn(0f, 12f),
                                    deadZoneFraction = null,
                                    sensitivity = sensitivity.coerceIn(0.4f, 2.2f),
                                    responseCurve = curveType,
                                    progressiveExponent = currentSettings.progressiveExponent,
                                    adaptRatioAt20Percent = adaptRatio20.coerceIn(0.20f, 0.60f),
                                    speedAdaptiveDamping = speedAdaptiveDamping,
                                    touchSelfCenterOnRelease = touchSelfCenter,
                                    smoothingTimeConstantSeconds = (smoothingMs / 1000f).coerceIn(0.0f, 0.25f),
                                    invertDirection = invertAxis
                                ),
                                acceleratorSettings.copy(sensitivity = accelSens, responseCurve = accelCurve),
                                brakeSettings.copy(sensitivity = brakeSens, responseCurve = brakeCurve),
                                HapticSettings(
                                    enabled = hapticsEnabled,
                                    intensityFraction = hapticIntensity,
                                    steeringTickIntervalDegrees = hapticSteerInterval,
                                    steeringCenterNotchEnabled = hapticCenterNotch,
                                    steeringLockThudEnabled = hapticLockThud,
                                    pedalHapticsEnabled = hapticPedals,
                                    controlsHapticsEnabled = hapticControls,
                                    roadRumbleHapticsEnabled = hapticRoadRumble
                                ),
                                secondaryVisible,
                                hostInput.trim(),
                                parsedPort
                            )
                            onLayoutSettingsChanged(draftLayout)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ApexPalette.AmberGlow),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Save & Apply", color = ApexPalette.DeepCharcoal, fontSize = 11.sp, fontWeight = FontWeight.Black)
                    }
                }
            }

            // Tab Strip + Content Split
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // Left Vertical Menu Rail
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .width(232.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF121419))
                        .padding(8.dp)
                ) {
                    SettingsTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) ApexPalette.AmberGlow.copy(alpha = 0.18f) else Color.Transparent)
                                .border(
                                    width = if (selected) 1.dp else 0.dp,
                                    color = if (selected) ApexPalette.AmberGlow else Color.Transparent,
                                    shape = RoundedCornerShape(9.dp)
                                )
                                .clickable { activeTab = tab }
                                .padding(horizontal = 10.dp)
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = null,
                                tint = if (selected) ApexPalette.AmberGlow else ApexPalette.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = tab.title,
                                color = if (selected) Color.White else ApexPalette.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Right Scrollable Pane (isolated scroll state per tab)
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    key(activeTab) {
                        val tabScroll = rememberScrollState()
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(tabScroll)
                                .padding(14.dp)
                        ) {
                    when (activeTab) {
                        SettingsTab.CONNECTION -> {
                            SettingsCard("Windows / Mac Companion Pairing") {
                                Text(
                                    "Auto-discover Windows PC or Mac companions on Wi-Fi, scan the companion QR code, or enter the host IPv4 manually.",
                                    color = ApexPalette.TextSecondary,
                                    fontSize = 10.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ActionChipButton(
                                        label = if (isScanningHosts) "Scanning Wi-Fi..." else "Scan Hosts (:53538)",
                                        icon = Icons.Rounded.WifiFind,
                                        accent = ApexPalette.CyanTelemetry,
                                        onClick = onScanHosts
                                    )
                                    ActionChipButton(
                                        label = "Scan QR Code",
                                        icon = Icons.Rounded.QrCodeScanner,
                                        accent = ApexPalette.AmberGlow,
                                        onClick = onLaunchQrScanner
                                    )
                                    ActionChipButton(
                                        label = "Connect via USB (127.0.0.1)",
                                        icon = Icons.Rounded.Usb,
                                        accent = ApexPalette.GreenOk,
                                        onClick = {
                                            hostInput = "127.0.0.1"
                                            onConnectUsbAdb()
                                        }
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    TransportMode.entries.forEach { tm ->
                                        SelectablePill(tm.label, transportMode == tm, Modifier.weight(1f)) {
                                            onTransportModeChanged(tm)
                                        }
                                    }
                                }
                                if (discoveredHosts.isNotEmpty()) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        discoveredHosts.forEach { host ->
                                            val chosen = hostInput == host.bestIp
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(if (chosen) ApexPalette.GreenOk.copy(alpha = 0.2f) else ApexPalette.MatteGridBg)
                                                    .border(1.dp, if (chosen) ApexPalette.GreenOk else ApexPalette.BrushedBezel, RoundedCornerShape(8.dp))
                                                    .clickable {
                                                        hostInput = host.bestIp
                                                        portInput = host.udpPort.toString()
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Box(Modifier.size(7.dp).clip(CircleShape).background(ApexPalette.GreenOk))
                                                Text("${host.platform.uppercase()} • ${host.name} (${host.bestIp})", color = Color.White, fontSize = 10.sp)
                                            }
                                        }
                                    }
                                } else if (!isScanningHosts && !telemetry.isConnected) {
                                    Text(
                                        "0 hosts found. Check Windows Private Network firewall, scan QR code, or connect via USB adb reverse.",
                                        color = ApexPalette.TextSecondary,
                                        fontSize = 10.sp
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = hostInput,
                                        onValueChange = { hostInput = it },
                                        label = { Text("Companion IPv4", fontSize = 10.sp) },
                                        placeholder = { Text("192.168.x.x", fontSize = 10.sp) },
                                        singleLine = true,
                                        modifier = Modifier.weight(2f)
                                    )
                                    OutlinedTextField(
                                        value = portInput,
                                        onValueChange = { portInput = it.filter { c -> c.isDigit() } },
                                        label = { Text("UDP Port", fontSize = 10.sp) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Text(
                                    "Packets sent: ${telemetry.packetsSent} • Status: ${if (telemetry.isConnected) "Connected" else "Waiting for host"}",
                                    color = ApexPalette.TextSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        SettingsTab.STEERING -> {
                            SettingsCard("Steering Source (Mutually Exclusive)") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    listOf(
                                        SteeringInputMode.GYRO to "Gyro Tilt (Wheel Locked)",
                                        SteeringInputMode.TOUCH_WHEEL to "Touch Wheel (Gyro Off)",
                                        SteeringInputMode.STEER_BUTTONS to "Steer Keys (Gyro Off)"
                                    ).forEach { (mode, title) ->
                                        SelectablePill(title, inputMode == mode, modifier = Modifier.weight(1f)) {
                                            inputMode = mode
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = onCalibrateNow,
                                        colors = ButtonDefaults.buttonColors(containerColor = ApexPalette.CyanTelemetry.copy(alpha = 0.2f)),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        Text("Recalibrate Gyro Center", color = ApexPalette.CyanTelemetry, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            SettingsCard("Simulator Steering Presets") {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                ) {
                                    SimSteeringPresets.all.forEach { preset ->
                                        val isCurrent = curveType == preset.settings.responseCurve &&
                                            kotlin.math.abs(maxAngle - preset.settings.maxAngleDegrees) < 1f
                                        SelectablePill(preset.title, isCurrent) {
                                            maxAngle = preset.settings.maxAngleDegrees
                                            curveType = preset.settings.responseCurve
                                            adaptRatio20 = preset.settings.adaptRatioAt20Percent
                                            speedAdaptiveDamping = preset.settings.speedAdaptiveDamping
                                            smoothingMs = preset.settings.smoothingTimeConstantSeconds * 1000f
                                        }
                                    }
                                }
                            }

                            SettingsCard("180° ETS2 Adaptive Steering Curve") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    SelectablePill("ETS2 180° Adapt", curveType == ResponseCurveType.ETS2_ADAPT, Modifier.weight(1f)) {
                                        curveType = ResponseCurveType.ETS2_ADAPT
                                    }
                                    SelectablePill("Progressive", curveType == ResponseCurveType.PROGRESSIVE, Modifier.weight(1f)) {
                                        curveType = ResponseCurveType.PROGRESSIVE
                                    }
                                    SelectablePill("Linear 1:1", curveType == ResponseCurveType.LINEAR, Modifier.weight(1f)) {
                                        curveType = ResponseCurveType.LINEAR
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.weight(1.3f)) {
                                        SliderSetting("Handheld Lock (±deg -> ${(maxAngle * 2).roundToInt()}° total)", maxAngle, 45f..180f) { maxAngle = it }
                                        SliderSetting("Touch Wheel Lock (±${touchWheelMax.roundToInt()}°)", touchWheelMax, 180f..360f) { touchWheelMax = it }
                                        if (curveType == ResponseCurveType.ETS2_ADAPT) {
                                            SliderSetting(
                                                "20% Turn Boost -> ${(adaptRatio20 * 100).roundToInt()}% ETS2 Output",
                                                adaptRatio20,
                                                0.20f..0.55f
                                            ) { adaptRatio20 = it }
                                        }
                                        SliderSetting("Sensitivity (${String.format("%.2f", sensitivity)}x)", sensitivity, 0.5f..2.0f) { sensitivity = it }
                                        SliderSetting("Dead-Zone (${String.format("%.1f", deadZoneDeg)}°)", deadZoneDeg, 0f..8f) { deadZoneDeg = it }
                                        SliderSetting("Filter Smoothing (${smoothingMs.roundToInt()} ms)", smoothingMs, 0f..80f) { smoothingMs = it }
                                    }

                                    // Live ETS2 Response Curve Visualizer (Shows 20% -> 40% dot clearly)
                                    Canvas(
                                        modifier = Modifier
                                            .weight(0.7f)
                                            .height(144.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(ApexPalette.MatteGridBg)
                                            .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(10.dp))
                                            .padding(10.dp)
                                    ) {
                                        // Grid & Linear diagonal reference
                                        drawLine(Color(0xFF2D3340), Offset(0f, size.height), Offset(size.width, 0f), strokeWidth = 1.dp.toPx())
                                        val curveSettings = SteeringSettings(
                                            responseCurve = curveType,
                                            sensitivity = sensitivity,
                                            adaptRatioAt20Percent = adaptRatio20,
                                            speedAdaptiveDamping = false
                                        )
                                        val path = Path()
                                        for (step in 0..40) {
                                            val x = step / 40f
                                            val y = SteeringEngine.evaluateCurve(x, curveSettings)
                                            val px = x * size.width
                                            val py = (1f - y) * size.height
                                            if (step == 0) path.moveTo(px, py) else path.lineTo(px, py)
                                        }
                                        drawPath(path, color = ApexPalette.AmberGlow, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))
                                        // Highlight 20% input marker
                                        val y20 = SteeringEngine.evaluateCurve(0.20f, curveSettings)
                                        drawCircle(
                                            color = ApexPalette.CyanTelemetry,
                                            radius = 4.dp.toPx(),
                                            center = Offset(0.20f * size.width, (1f - y20) * size.height)
                                        )
                                    }
                                }

                                ToggleSetting("Highway Speed-Adaptive Damping", speedAdaptiveDamping) { speedAdaptiveDamping = it }
                                ToggleSetting("Auto-Center Touch Wheel on Release", touchSelfCenter) { touchSelfCenter = it }
                                ToggleSetting("Invert Steering Direction", invertAxis) { invertAxis = it }
                            }
                        }

                        SettingsTab.PEDALS_HAPTICS -> {
                            SettingsCard("DRIVE Layout & Handedness") {
                                Text("Layout Style", color = ApexPalette.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DriveLayoutStyle.entries.forEach { style ->
                                        SelectablePill(style.label, draftLayout.driveLayoutStyle == style, Modifier.weight(1f)) {
                                            draftLayout = draftLayout.copy(driveLayoutStyle = style)
                                        }
                                    }
                                }
                                ToggleSetting("Swap hands (left-handed)", draftLayout.swapHandsLeftHanded) {
                                    draftLayout = draftLayout.copy(swapHandsLeftHanded = it)
                                }
                                ToggleSetting("Split pedals in wheel mode", draftLayout.splitPedalsInWheelMode) {
                                    draftLayout = draftLayout.copy(splitPedalsInWheelMode = it)
                                }
                            }
                            SettingsCard("Pedals & Cockpit Switches") {
                                ToggleSetting("Show Gear / D-Pad / E-Brake / Aux Controls", secondaryVisible) { secondaryVisible = it }
                                SliderSetting("Accelerator Sensitivity (${String.format("%.2f", accelSens)}x)", accelSens, 0.5f..1.8f) { accelSens = it }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SelectablePill("Accel Progressive", accelCurve == PedalCurveType.PROGRESSIVE, Modifier.weight(1f)) { accelCurve = PedalCurveType.PROGRESSIVE }
                                    SelectablePill("Accel Linear", accelCurve == PedalCurveType.LINEAR, Modifier.weight(1f)) { accelCurve = PedalCurveType.LINEAR }
                                }
                                SliderSetting("Brake Sensitivity (${String.format("%.2f", brakeSens)}x)", brakeSens, 0.5f..1.8f) { brakeSens = it }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SelectablePill("Brake Progressive", brakeCurve == PedalCurveType.PROGRESSIVE, Modifier.weight(1f)) { brakeCurve = PedalCurveType.PROGRESSIVE }
                                    SelectablePill("Brake Linear", brakeCurve == PedalCurveType.LINEAR, Modifier.weight(1f)) { brakeCurve = PedalCurveType.LINEAR }
                                }
                            }
                            SettingsCard("Tactile Haptic Feedback") {
                                ToggleSetting("Master Haptic Vibration", hapticsEnabled) { hapticsEnabled = it }
                                SliderSetting("Haptic Intensity (${(hapticIntensity * 100).roundToInt()}%)", hapticIntensity, 0.1f..1.0f) { hapticIntensity = it }
                                SliderSetting("Steering Tick Step (${hapticSteerInterval.roundToInt()}°)", hapticSteerInterval, 5f..25f) { hapticSteerInterval = it }
                                ToggleSetting("Center Detent Notch", hapticCenterNotch) { hapticCenterNotch = it }
                                ToggleSetting("Full-Lock Bumper Thud", hapticLockThud) { hapticLockThud = it }
                                ToggleSetting("Pedal Micro-Rumble", hapticPedals) { hapticPedals = it }
                                ToggleSetting("Switch & Paddle Detent", hapticControls) { hapticControls = it }
                                ToggleSetting("Road Speed & Redline Rumble", hapticRoadRumble) { hapticRoadRumble = it }
                            }
                        }

                        SettingsTab.UPDATES_ETS2 -> {
                            SettingsCard("OTA App Updates (v$currentAppVersion)") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    ActionChipButton(
                                        label = if (updateState is UpdateState.Checking) "Checking..." else "Check for Update",
                                        icon = Icons.Rounded.Refresh,
                                        accent = ApexPalette.CyanTelemetry,
                                        onClick = onCheckUpdates
                                    )
                                    ActionChipButton(
                                        label = "Replay Setup Wizard",
                                        icon = Icons.Rounded.AutoFixHigh,
                                        accent = ApexPalette.AmberGlow,
                                        onClick = {
                                            onDismiss()
                                            onReplayOnboarding()
                                        }
                                    )
                                }
                                when (updateState) {
                                    is UpdateState.Available -> {
                                        Text(
                                            "New update v${updateState.info.versionName} (${updateState.info.releaseNotes})",
                                            color = ApexPalette.GreenOk,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Button(
                                            onClick = onInstallUpdate,
                                            colors = ButtonDefaults.buttonColors(containerColor = ApexPalette.GreenOk),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Download & Install APK", color = ApexPalette.DeepCharcoal, fontSize = 11.sp, fontWeight = FontWeight.Black)
                                        }
                                    }
                                    is UpdateState.Downloading -> {
                                        LinearProgressIndicator(
                                            progress = { (updateState.progressPct / 100f).coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().height(6.dp)
                                        )
                                        Text("Downloading APK ${updateState.progressPct}%", color = ApexPalette.CyanTelemetry, fontSize = 10.sp)
                                    }
                                    is UpdateState.ReadyToInstall -> {
                                        Text("Update v${updateState.versionName} ready!", color = ApexPalette.GreenOk, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        Button(
                                            onClick = onInstallUpdate,
                                            colors = ButtonDefaults.buttonColors(containerColor = ApexPalette.GreenOk),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Install Downloaded APK", color = ApexPalette.DeepCharcoal, fontSize = 11.sp, fontWeight = FontWeight.Black)
                                        }
                                    }
                                    is UpdateState.UpToDate -> Text("You are running the latest version (v$currentAppVersion).", color = ApexPalette.GreenOk, fontSize = 10.sp)
                                    is UpdateState.Error -> Text("Update note: ${updateState.message}", color = ApexPalette.AmberGlow, fontSize = 10.sp)
                                    else -> Unit
                                }
                            }

                            SettingsCard("Transmission, Theme & 58-Key Mapping") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SelectablePill("Simple Auto / GTA V", transmissionMode == "simple_auto", Modifier.weight(1f)) {
                                        onTransmissionModeChanged("simple_auto")
                                    }
                                    SelectablePill("Real Auto (ETS2)", transmissionMode == "real_auto", Modifier.weight(1f)) {
                                        onTransmissionModeChanged("real_auto")
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ThemeMode.entries.forEach { tm ->
                                        SelectablePill("${tm.label} Theme", themeMode == tm, Modifier.weight(1f)) {
                                            onThemeModeChanged(tm)
                                        }
                                    }
                                }
                                ActionChipButton(
                                    label = "Open 58-Key Companion Keymapping",
                                    icon = Icons.Rounded.Keyboard,
                                    accent = ApexPalette.AmberGlow,
                                    onClick = {
                                        onDismiss()
                                        onOpenKeymapping()
                                    }
                                )
                            }

                            SettingsCard("ETS2 Telemetry Units & Custom Key Setup") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SelectablePill("KM/H • °C • BAR", unitPreferences.speed == SpeedUnit.KMH, Modifier.weight(1f)) {
                                        onUnitsChanged(unitPreferences.copy(speed = SpeedUnit.KMH, temp = TempUnit.C, pressure = PressureUnit.BAR, mass = MassUnit.KG))
                                    }
                                    SelectablePill("MPH • °F • PSI", unitPreferences.speed == SpeedUnit.MPH, Modifier.weight(1f)) {
                                        onUnitsChanged(unitPreferences.copy(speed = SpeedUnit.MPH, temp = TempUnit.F, pressure = PressureUnit.PSI, mass = MassUnit.LBS))
                                    }
                                }
                                Text(
                                    "ETS2 Cruise Adjust, Axle Lift, Suspension & Rear/Aux Light shortcuts require the Windows/Mac companion controls.sii check or in-game Secondary keybinds (PgUp/PgDn/Home/End/F4).",
                                    color = ApexPalette.TextSecondary,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
                }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ApexPalette.MatteGridBg)
            .border(1.dp, ApexPalette.BrushedBezel, RoundedCornerShape(10.dp))
            .padding(12.dp)
    ) {
        Text(title, color = ApexPalette.AmberGlow, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
        content()
    }
}

@Composable
private fun SelectablePill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) ApexPalette.AmberGlow.copy(alpha = 0.22f) else ApexPalette.SlateSurface)
            .border(1.dp, if (selected) ApexPalette.AmberGlow else ApexPalette.BrushedBezel, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp)
    ) {
        Text(label, color = if (selected) ApexPalette.AmberGlow else ApexPalette.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ActionChipButton(label: String, icon: ImageVector, accent: Color, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.16f))
            .border(1.dp, accent, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
        Text(label, color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun SliderSetting(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onValueChange: (Float) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, color = ApexPalette.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = ApexPalette.AmberGlow,
                activeTrackColor = ApexPalette.AmberGlow,
                inactiveTrackColor = ApexPalette.BrushedBezel
            ),
            modifier = Modifier.height(26.dp)
        )
    }
}

@Composable
private fun ToggleSetting(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, color = ApexPalette.TextPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

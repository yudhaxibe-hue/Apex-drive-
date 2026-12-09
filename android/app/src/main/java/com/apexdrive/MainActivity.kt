package com.apexdrive

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.apexdrive.core.haptics.AndroidHapticFeedbackManager
import com.apexdrive.core.haptics.HapticSettings
import com.apexdrive.core.model.*
import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.ResponseCurveType
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringInputMode
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.steering.ThemeMode
import com.apexdrive.core.steering.TransportMode
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.HostDiscoveryClient
import com.apexdrive.core.transport.UdpSender
import com.apexdrive.core.transport.WsDrivingClient
import com.apexdrive.core.ui.ApexDriveTheme
import com.apexdrive.core.update.AppUpdateManager
import com.apexdrive.core.update.UpdateState
import com.apexdrive.feature.ets2.ApexDriveShellScreen
import com.apexdrive.feature.ets2.KeymappingModal
import com.apexdrive.feature.onboarding.OnboardingOverlay
import com.apexdrive.feature.settings.SteeringSettingsScreen
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

class MainActivity : ComponentActivity(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private var rotationSensor: Sensor? = null

    private val steeringEngine = SteeringEngine()
    private lateinit var udpSender: UdpSender
    private lateinit var wsDrivingClient: WsDrivingClient
    private lateinit var ets2Client: Ets2TelemetryClient
    private var wifiLock: WifiManager.WifiLock? = null
    private var sendExecutor: java.util.concurrent.ScheduledExecutorService? = null
    private val latestControllerRef = java.util.concurrent.atomic.AtomicReference(ControllerState.neutral())
    private lateinit var dashLayoutStore: ApexDashLayoutStore
    private lateinit var hapticManager: AndroidHapticFeedbackManager
    private lateinit var hostDiscovery: HostDiscoveryClient
    private lateinit var updateManager: AppUpdateManager

    private val rawOrientationState = mutableStateOf(Quaternion.IDENTITY)
    private val acceleratorSettingsState = mutableStateOf(PedalSettings())
    private val brakeSettingsState = mutableStateOf(PedalSettings())
    private val hapticSettingsState = mutableStateOf(HapticSettings())
    private val showSecondaryControlsState = mutableStateOf(true)
    private val cockpitLayoutSettingsState = mutableStateOf(com.apexdrive.core.steering.CockpitLayoutSettings())
    private val unitPreferencesState = mutableStateOf(UnitPreferences())
    private val lifecyclePauseTokenState = mutableIntStateOf(0)
    private val externalCalibrationTickState = mutableIntStateOf(0)
    private val showOnboardingState = mutableStateOf(false)
    private val currentHostState = mutableStateOf("")
    private val secondaryControlsState = mutableStateOf(SecondaryControlsState())
    private val transportModeState = mutableStateOf(TransportMode.AUTO)
    private val themeModeState = mutableStateOf(ThemeMode.DARK)
    private val transmissionModeState = mutableStateOf("simple_auto")

    private val qrLauncher = registerForActivityResult(ScanContract()) { result ->
        val raw = result.contents ?: return@registerForActivityResult
        val parsed = HostDiscoveryClient.parsePairUri(raw) ?: return@registerForActivityResult
        connectFromPairUri(parsed)
        getSharedPreferences("apexdrive_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean("onboarding_done_v2", true).apply()
        showOnboardingState.value = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val prefs = getSharedPreferences("apexdrive_prefs", Context.MODE_PRIVATE)
        val initialHost = (prefs.getString("target_host", "") ?: "").let { saved ->
            if (saved == "10.167.84.208") "" else saved
        }
        val initialPort = prefs.getInt("target_port", 53535).coerceIn(1024, 65535)
        currentHostState.value = initialHost

        udpSender = UdpSender(initialHost, initialPort)
        wsDrivingClient = WsDrivingClient(initialHost, 53536) { udpSender.getSessionId() }
        ets2Client = Ets2TelemetryClient(initialHost, 53537) { udpSender.getSessionId() }
        dashLayoutStore = ApexDashLayoutStore(this)
        hostDiscovery = HostDiscoveryClient(this)
        updateManager = AppUpdateManager(this)

        transportModeState.value = prefs.getString("transport_mode", TransportMode.AUTO.name)
            ?.let { runCatching { TransportMode.valueOf(it) }.getOrNull() }
            ?: TransportMode.AUTO
        themeModeState.value = prefs.getString("theme_mode", ThemeMode.DARK.name)
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.DARK
        transmissionModeState.value = prefs.getString("transmission_mode", "simple_auto") ?: "simple_auto"
        updateWsDrivingTarget(initialHost)

        val wifiMgr = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifiMgr != null) {
            val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wifiMgr.createWifiLock(lockMode, "ApexDrive:LowLatency").apply {
                setReferenceCounted(false)
            }
        }

        val savedMode = prefs.getString("steer_input_mode", SteeringInputMode.GYRO.name)
            ?.let { runCatching { SteeringInputMode.valueOf(it) }.getOrNull() }
            ?: SteeringInputMode.GYRO

        val savedCurve = when (prefs.getString("steer_curve", "ETS2_ADAPT")) {
            "LINEAR" -> ResponseCurveType.LINEAR
            "PROGRESSIVE" -> ResponseCurveType.PROGRESSIVE
            else -> ResponseCurveType.ETS2_ADAPT
        }

        steeringEngine.settings = SteeringSettings(
            inputMode = savedMode,
            maxAngleDegrees = prefs.getFloat("steer_max_angle", 90.0f),
            visualMaxWheelDegrees = prefs.getFloat("steer_visual_max", 135.0f),
            touchWheelMaxDegrees = prefs.getFloat("steer_touch_max", 360.0f),
            deadZoneDegrees = prefs.getFloat("steer_deadzone_deg", 2.0f),
            deadZoneFraction = null,
            sensitivity = prefs.getFloat("steer_sensitivity", 1.0f),
            responseCurve = savedCurve,
            adaptRatioAt20Percent = prefs.getFloat("steer_adapt_20", 0.40f),
            speedAdaptiveDamping = prefs.getBoolean("steer_speed_damping", true),
            touchSelfCenterOnRelease = prefs.getBoolean("steer_touch_self_center", true),
            smoothingTimeConstantSeconds = prefs.getFloat("steer_smoothing_sec", 0.015f),
            invertDirection = prefs.getBoolean("steer_invert", false)
        )

        acceleratorSettingsState.value = PedalSettings(
            sensitivity = prefs.getFloat("accel_sens", 1.0f),
            responseCurve = if (prefs.getString("accel_curve", "PROGRESSIVE") == "LINEAR") {
                PedalCurveType.LINEAR
            } else {
                PedalCurveType.PROGRESSIVE
            }
        )
        brakeSettingsState.value = PedalSettings(
            sensitivity = prefs.getFloat("brake_sens", 1.0f),
            responseCurve = if (prefs.getString("brake_curve", "PROGRESSIVE") == "LINEAR") {
                PedalCurveType.LINEAR
            } else {
                PedalCurveType.PROGRESSIVE
            }
        )
        hapticSettingsState.value = HapticSettings(
            enabled = prefs.getBoolean("haptic_enabled", true),
            intensityFraction = prefs.getFloat("haptic_intensity", 0.85f),
            steeringTickIntervalDegrees = prefs.getFloat("haptic_steer_interval", 10.0f),
            steeringCenterNotchEnabled = prefs.getBoolean("haptic_center_notch", true),
            steeringLockThudEnabled = prefs.getBoolean("haptic_lock_thud", true),
            pedalHapticsEnabled = prefs.getBoolean("haptic_pedals", true),
            controlsHapticsEnabled = prefs.getBoolean("haptic_controls", true),
            roadRumbleHapticsEnabled = prefs.getBoolean("haptic_road_rumble", true)
        )
        showSecondaryControlsState.value = prefs.getBoolean("show_secondary", true)
        val savedLayoutStyle = runCatching {
            com.apexdrive.core.steering.DriveLayoutStyle.valueOf(
                prefs.getString("drive_layout_style", "CLASSIC") ?: "CLASSIC"
            )
        }.getOrDefault(com.apexdrive.core.steering.DriveLayoutStyle.CLASSIC)
        cockpitLayoutSettingsState.value = com.apexdrive.core.steering.CockpitLayoutSettings(
            driveLayoutStyle = savedLayoutStyle,
            swapHandsLeftHanded = prefs.getBoolean("swap_hands_left_handed", false),
            splitPedalsInWheelMode = prefs.getBoolean("split_pedals_wheel_mode", false)
        )
        showOnboardingState.value = !prefs.getBoolean("onboarding_done_v2", false)

        if (prefs.getBoolean("units_imperial", false)) {
            unitPreferencesState.value = UnitPreferences(
                speed = SpeedUnit.MPH,
                temp = TempUnit.F,
                pressure = PressureUnit.PSI,
                mass = MassUnit.LBS
            )
        }

        hapticManager = AndroidHapticFeedbackManager(this, hapticSettingsState.value)

        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

        handlePairIntent(intent)

        if (currentHostState.value.isBlank()) {
            hostDiscovery.scanNow(timeoutMs = 2000L) { single ->
                applyHostConnection(single.bestIp, single.udpPort)
            }
        } else {
            val cached = currentHostState.value
            lifecycleScope.launch {
                val reachable = withContext(Dispatchers.IO) {
                    runCatching {
                        Socket().use { s ->
                            s.connect(InetSocketAddress(cached, 53537), 500)
                        }
                        true
                    }.getOrDefault(false)
                }
                if (!reachable) {
                    hostDiscovery.scanNow(timeoutMs = 2000L) { single ->
                        applyHostConnection(single.bestIp, single.udpPort)
                    }
                }
            }
        }
        updateManager.checkForUpdates(silentIfUpToDate = true)

        setContent {
            val activeThemeMode by remember { themeModeState }
            val activeTransportMode by remember { transportModeState }
            val activeTransmissionMode by remember { transmissionModeState }
            ApexDriveTheme(themeMode = activeThemeMode) {
                val rawOrientation by remember { rawOrientationState }
                var settingsVisible by remember { mutableStateOf(false) }
                var keymappingVisible by remember { mutableStateOf(false) }
                val udpTelemetry by udpSender.telemetry.collectAsState()
                val wsTelemetry by wsDrivingClient.telemetry.collectAsState()
                val telemetry = remember(udpTelemetry, wsTelemetry, activeTransportMode) {
                    if (wsTelemetry.isConnected && (!udpTelemetry.isConnected || activeTransportMode == TransportMode.USB_ADB || udpTelemetry.targetHost == "127.0.0.1")) {
                        wsTelemetry
                    } else {
                        udpTelemetry
                    }
                }
                val discoveredHosts by hostDiscovery.hosts.collectAsState()
                val isScanningHosts by hostDiscovery.isScanning.collectAsState()
                val updateState by updateManager.state.collectAsState()
                val accelSettings by remember { acceleratorSettingsState }
                val brakeSettings by remember { brakeSettingsState }
                val hapticSettings by remember { hapticSettingsState }
                val showSecondary by remember { showSecondaryControlsState }
                val cockpitLayout by remember { cockpitLayoutSettingsState }
                val units by remember { unitPreferencesState }
                val pauseToken by remember { lifecyclePauseTokenState }
                val extCalTick by remember { externalCalibrationTickState }
                val onboardingVisible by remember { showOnboardingState }

                val latestSecondaryState by remember { secondaryControlsState }
                var activeSteeringSettings by remember { mutableStateOf(steeringEngine.settings) }

                // 100 Hz background ScheduledExecutorService handles packet transmission without Compose main-thread hops

                val ets2Telemetry by ets2Client.telemetry.collectAsState()
                LaunchedEffect(ets2Telemetry.speedMps, ets2Telemetry.rpm, ets2Telemetry.sdkActive) {
                    if (ets2Telemetry.sdkActive && !ets2Telemetry.paused) {
                        hapticManager.onTelemetryPulse(
                            speedKmh = ets2Telemetry.speedMps * 3.6f,
                            rpm = ets2Telemetry.rpm,
                            rpmMax = ets2Telemetry.rpmMax
                        )
                    }
                }

                ApexDriveShellScreen(
                    steeringEngine = steeringEngine,
                    currentRawOrientation = rawOrientation,
                    isConnectedToPc = telemetry.isConnected,
                    targetHost = telemetry.targetHost,
                    latencyMs = telemetry.rttMs,
                    steeringSettings = activeSteeringSettings,
                    acceleratorSettings = accelSettings,
                    brakeSettings = brakeSettings,
                    showSecondaryControls = showSecondary,
                    cockpitLayoutSettings = cockpitLayout,
                    lifecyclePauseToken = pauseToken,
                    externalCalibrationTick = extCalTick,
                    hapticController = hapticManager,
                    ets2Client = ets2Client,
                    layoutStore = dashLayoutStore,
                    unitPreferences = units,
                    secondaryStateOverride = latestSecondaryState,
                    onSecondaryStateChanged = { secondaryControlsState.value = it },
                    onUnitsChanged = { nextUnits ->
                        unitPreferencesState.value = nextUnits
                        prefs.edit().putBoolean("units_imperial", nextUnits.speed == SpeedUnit.MPH).apply()
                    },
                    onQuickCalibrate = {
                        steeringEngine.calibrate(rawOrientation)
                        hapticManager.resetOnCalibration()
                        externalCalibrationTickState.intValue += 1
                    },
                    onInputModeSelected = { nextMode ->
                        val updated = activeSteeringSettings.copy(inputMode = nextMode)
                        activeSteeringSettings = updated
                        steeringEngine.settings = updated
                        prefs.edit().putString("steer_input_mode", nextMode.name).apply()
                    },
                    onPresetSelected = { preset ->
                        val updated = preset.settings.copy(inputMode = activeSteeringSettings.inputMode)
                        activeSteeringSettings = updated
                        steeringEngine.settings = updated
                        prefs.edit()
                            .putFloat("steer_max_angle", updated.maxAngleDegrees)
                            .putString("steer_curve", updated.responseCurve.name)
                            .putFloat("steer_adapt_20", updated.adaptRatioAt20Percent)
                            .putBoolean("steer_speed_damping", updated.speedAdaptiveDamping)
                            .putFloat("steer_smoothing_sec", updated.smoothingTimeConstantSeconds)
                            .apply()
                    },
                    onStateUpdated = { state, secondary ->
                        latestControllerRef.set(state)
                        secondaryControlsState.value = secondary
                        dispatchControllerPacket(state, secondary)
                    },
                    onOpenSettings = {
                        hostDiscovery.scanNow(timeoutMs = 1800L)
                        settingsVisible = true
                    },
                    themeMode = activeThemeMode,
                    onThemeModeChanged = { nextTheme ->
                        themeModeState.value = nextTheme
                        prefs.edit().putString("theme_mode", nextTheme.name).apply()
                    },
                    onOpenKeymapping = { keymappingVisible = true },
                    modifier = Modifier.fillMaxSize()
                )

                if (settingsVisible) {
                    SteeringSettingsScreen(
                        currentSettings = activeSteeringSettings,
                        acceleratorSettings = accelSettings,
                        brakeSettings = brakeSettings,
                        hapticSettings = hapticSettings,
                        showSecondaryControls = showSecondary,
                        cockpitLayoutSettings = cockpitLayout,
                        onLayoutSettingsChanged = { nextLayout ->
                            cockpitLayoutSettingsState.value = nextLayout
                            prefs.edit()
                                .putString("drive_layout_style", nextLayout.driveLayoutStyle.name)
                                .putBoolean("swap_hands_left_handed", nextLayout.swapHandsLeftHanded)
                                .putBoolean("split_pedals_wheel_mode", nextLayout.splitPedalsInWheelMode)
                                .apply()
                        },
                        telemetry = telemetry,
                        discoveredHosts = discoveredHosts,
                        isScanningHosts = isScanningHosts,
                        updateState = updateState,
                        currentAppVersion = BuildConfig.VERSION_NAME,
                        unitPreferences = units,
                        onUnitsChanged = { nextUnits ->
                            unitPreferencesState.value = nextUnits
                            prefs.edit().putBoolean("units_imperial", nextUnits.speed == SpeedUnit.MPH).apply()
                        },
                        onScanHosts = { hostDiscovery.scanNow(timeoutMs = 2200L) },
                        onLaunchQrScanner = { launchQrScanner() },
                        onCheckUpdates = { updateManager.checkForUpdates(silentIfUpToDate = false) },
                        onInstallUpdate = {
                            when (val st = updateState) {
                                is UpdateState.Available -> updateManager.downloadAndPrepare(st.info) {
                                    neutralizeInputs()
                                }
                                is UpdateState.ReadyToInstall -> {
                                    neutralizeInputs()
                                    updateManager.launchInstallerIntent(st.apkFile)
                                }
                                else -> Unit
                            }
                        },
                        onReplayOnboarding = {
                            prefs.edit().putBoolean("onboarding_done_v2", false).apply()
                            settingsVisible = false
                            showOnboardingState.value = true
                        },
                        transportMode = activeTransportMode,
                        onTransportModeChanged = { nextTransport ->
                            transportModeState.value = nextTransport
                            prefs.edit().putString("transport_mode", nextTransport.name).apply()
                            updateWsDrivingTarget(currentHostState.value)
                        },
                        onConnectUsbAdb = {
                            transportModeState.value = TransportMode.USB_ADB
                            prefs.edit().putString("transport_mode", TransportMode.USB_ADB.name).apply()
                            applyHostConnection("127.0.0.1", 53535)
                        },
                        transmissionMode = activeTransmissionMode,
                        onTransmissionModeChanged = { nextTx ->
                            transmissionModeState.value = nextTx
                            prefs.edit().putString("transmission_mode", nextTx).apply()
                            ets2Client.sendTransmissionMode(nextTx)
                        },
                        themeMode = activeThemeMode,
                        onThemeModeChanged = { nextTheme ->
                            themeModeState.value = nextTheme
                            prefs.edit().putString("theme_mode", nextTheme.name).apply()
                        },
                        onOpenKeymapping = { keymappingVisible = true },
                        onCalibrateNow = {
                            steeringEngine.calibrate(rawOrientation)
                            hapticManager.resetOnCalibration()
                            externalCalibrationTickState.intValue += 1
                        },
                        onSaveAll = { newSteer, newAccel, newBrake, newHaptic, newShowSecondary, targetHost, targetPort ->
                            activeSteeringSettings = newSteer
                            steeringEngine.settings = newSteer
                            acceleratorSettingsState.value = newAccel
                            brakeSettingsState.value = newBrake
                            hapticSettingsState.value = newHaptic
                            hapticManager.updateSettings(newHaptic)
                            showSecondaryControlsState.value = newShowSecondary

                            prefs.edit()
                                .putString("steer_input_mode", newSteer.inputMode.name)
                                .putFloat("steer_max_angle", newSteer.maxAngleDegrees)
                                .putFloat("steer_visual_max", newSteer.visualMaxWheelDegrees)
                                .putFloat("steer_touch_max", newSteer.touchWheelMaxDegrees)
                                .putFloat("steer_deadzone_deg", newSteer.deadZoneDegrees)
                                .putFloat("steer_sensitivity", newSteer.sensitivity)
                                .putString("steer_curve", newSteer.responseCurve.name)
                                .putFloat("steer_adapt_20", newSteer.adaptRatioAt20Percent)
                                .putBoolean("steer_speed_damping", newSteer.speedAdaptiveDamping)
                                .putBoolean("steer_touch_self_center", newSteer.touchSelfCenterOnRelease)
                                .putFloat("steer_smoothing_sec", newSteer.smoothingTimeConstantSeconds)
                                .putBoolean("steer_invert", newSteer.invertDirection)
                                .putFloat("accel_sens", newAccel.sensitivity)
                                .putString("accel_curve", newAccel.responseCurve.name)
                                .putFloat("brake_sens", newBrake.sensitivity)
                                .putString("brake_curve", newBrake.responseCurve.name)
                                .putBoolean("haptic_enabled", newHaptic.enabled)
                                .putFloat("haptic_intensity", newHaptic.intensityFraction)
                                .putFloat("haptic_steer_interval", newHaptic.steeringTickIntervalDegrees)
                                .putBoolean("haptic_center_notch", newHaptic.steeringCenterNotchEnabled)
                                .putBoolean("haptic_lock_thud", newHaptic.steeringLockThudEnabled)
                                .putBoolean("haptic_pedals", newHaptic.pedalHapticsEnabled)
                                .putBoolean("haptic_controls", newHaptic.controlsHapticsEnabled)
                                .putBoolean("haptic_road_rumble", newHaptic.roadRumbleHapticsEnabled)
                                .putBoolean("show_secondary", newShowSecondary)
                                .apply()

                            if (targetHost != udpSender.getTargetHost() || targetPort != udpSender.getTargetPort()) {
                                applyHostConnection(targetHost, targetPort)
                            }
                        },
                        onDismiss = { settingsVisible = false }
                    )
                }

                if (keymappingVisible) {
                    KeymappingModal(
                        ets2Client = ets2Client,
                        onDismiss = { keymappingVisible = false }
                    )
                }

                if (onboardingVisible) {
                    OnboardingOverlay(
                        initialHost = telemetry.targetHost,
                        discoveredHosts = discoveredHosts,
                        isScanning = isScanningHosts,
                        steeringSettings = activeSteeringSettings,
                        onScanNetwork = { hostDiscovery.scanNow(timeoutMs = 2200L) },
                        onLaunchQrScanner = { launchQrScanner() },
                        onSelectHostAndSave = { host, port, steer ->
                            activeSteeringSettings = steer
                            steeringEngine.settings = steer
                            prefs.edit()
                                .putString("steer_input_mode", steer.inputMode.name)
                                .putFloat("steer_max_angle", steer.maxAngleDegrees)
                                .putString("steer_curve", steer.responseCurve.name)
                                .putFloat("steer_adapt_20", steer.adaptRatioAt20Percent)
                                .putBoolean("onboarding_done_v2", true)
                                .apply()
                            if (host.isNotBlank()) applyHostConnection(host, port)
                        },
                        onCalibrateCenter = {
                            steeringEngine.calibrate(rawOrientation)
                            hapticManager.resetOnCalibration()
                            externalCalibrationTickState.intValue += 1
                        },
                        onDismiss = {
                            prefs.edit().putBoolean("onboarding_done_v2", true).apply()
                            showOnboardingState.value = false
                        }
                    )
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        window.decorView.post { configureFullscreenEdgeToEdge() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePairIntent(intent)
    }

    private fun handlePairIntent(intent: Intent?) {
        val uriStr = intent?.dataString ?: return
        val parsed = HostDiscoveryClient.parsePairUri(uriStr) ?: return
        connectFromPairUri(parsed)
        getSharedPreferences("apexdrive_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean("onboarding_done_v2", true).apply()
        showOnboardingState.value = false
    }

    private fun connectFromPairUri(parsed: com.apexdrive.core.transport.DiscoveredHost) {
        applyHostConnection(parsed.bestIp, parsed.udpPort)
        if (parsed.ips.size > 1) {
            lifecycleScope.launch {
                val fastest = hostDiscovery.probeFastestReachableIp(parsed.ips, parsed.telemetryPort)
                if (!fastest.isNullOrBlank() && fastest != currentHostState.value) {
                    applyHostConnection(fastest, parsed.udpPort)
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        window.decorView.post { configureFullscreenEdgeToEdge() }
    }

    private fun applyHostConnection(host: String, udpPort: Int) {
        val clean = host.trim()
        currentHostState.value = clean
        getSharedPreferences("apexdrive_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("target_host", clean)
            .putInt("target_port", udpPort.coerceIn(1024, 65535))
            .apply()
        udpSender.reconnect(clean, udpPort)
        ets2Client.setHost(clean)
        updateWsDrivingTarget(clean)
    }

    private fun updateWsDrivingTarget(host: String) {
        val tm = transportModeState.value
        val useWs = host.isNotBlank() && (tm == TransportMode.USB_ADB || tm == TransportMode.AUTO || host == "127.0.0.1")
        wsDrivingClient.setTarget(host, useWs)
    }

    private fun dispatchControllerPacket(state: ControllerState, secondary: SecondaryControlsState) {
        val tm = transportModeState.value
        val host = currentHostState.value
        val preferWs = host == "127.0.0.1" || tm == TransportMode.USB_ADB || (tm == TransportMode.AUTO && wsDrivingClient.telemetry.value.isConnected)
        if (preferWs) {
            wsDrivingClient.sendState(state, secondary)
        }
        if (tm != TransportMode.USB_ADB && host != "127.0.0.1") {
            udpSender.sendState(state, secondary)
        }
    }

    private fun launchQrScanner() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("Scan Windows or Mac Companion QR Code")
            setBeepEnabled(false)
            setOrientationLocked(false)
        }
        qrLauncher.launch(options)
    }

    private fun configureFullscreenEdgeToEdge() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val decor = window.peekDecorView() ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.insetsController?.let { controller ->
                    controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                    controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                @Suppress("DEPRECATION")
                decor.systemUiVisibility = (
                    android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                        android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
                        android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) configureFullscreenEdgeToEdge()
    }

    override fun onResume() {
        super.onResume()
        configureFullscreenEdgeToEdge()
        runCatching { wifiLock?.acquire() }
        rotationSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        if (sendExecutor == null) {
            sendExecutor = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r ->
                Thread(r, "ApexDrive-100Hz-Tx").apply { priority = Thread.MAX_PRIORITY }
            }.also { exec ->
                exec.scheduleAtFixedRate({
                    dispatchControllerPacket(latestControllerRef.get(), secondaryControlsState.value)
                }, 0L, 10L, java.util.concurrent.TimeUnit.MILLISECONDS)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
        sendExecutor?.shutdownNow()
        sendExecutor = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        neutralizeInputs()
    }

    override fun onStop() {
        super.onStop()
        neutralizeInputs()
    }

    override fun onDestroy() {
        super.onDestroy()
        hostDiscovery.close()
        updateManager.close()
        ets2Client.close()
        wsDrivingClient.close()
        udpSender.close()
        hapticManager.release()
    }

    private fun neutralizeInputs() {
        lifecyclePauseTokenState.intValue += 1
        hapticManager.pauseAndCancel()
        val neutral = ControllerState.neutral().copy(calibrationValid = steeringEngine.isCalibrated)
        val pausedSecondary = ControllerStateMachine.reduce(
            secondaryControlsState.value,
            ControllerAction.LifecyclePause
        )
        secondaryControlsState.value = pausedSecondary
        dispatchControllerPacket(neutral, pausedSecondary)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_GAME_ROTATION_VECTOR ||
            event?.sensor?.type == Sensor.TYPE_ROTATION_VECTOR
        ) {
            rawOrientationState.value = Quaternion.fromAndroidRotationVector(event.values)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

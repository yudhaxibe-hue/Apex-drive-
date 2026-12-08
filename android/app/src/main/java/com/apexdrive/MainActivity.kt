package com.apexdrive

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.apexdrive.core.haptics.AndroidHapticFeedbackManager
import com.apexdrive.core.haptics.HapticSettings
import com.apexdrive.core.haptics.TactileControlType
import com.apexdrive.core.model.*
import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.ResponseCurveType
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.UdpSender
import com.apexdrive.feature.ets2.ApexDriveShellScreen
import com.apexdrive.feature.settings.SteeringSettingsScreen

class MainActivity : ComponentActivity(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private lateinit var hapticManager: AndroidHapticFeedbackManager
    private var rotationSensor: Sensor? = null
    private val steeringEngine = SteeringEngine()
    private lateinit var udpSender: UdpSender
    private lateinit var ets2Client: Ets2TelemetryClient
    private lateinit var dashLayoutStore: ApexDashLayoutStore

    // Live sensor & cockpit UI states observed by Compose
    private val rawOrientationState = mutableStateOf(Quaternion.IDENTITY)
    private val isSettingsOpenState = mutableStateOf(false)
    private val acceleratorSettingsState = mutableStateOf(PedalSettings())
    private val brakeSettingsState = mutableStateOf(PedalSettings())
    private val hapticSettingsState = mutableStateOf(HapticSettings())
    private val showSecondaryControlsState = mutableStateOf(true)
    private val lifecyclePauseTokenState = mutableIntStateOf(0)

    private var lastTransmittedState: ControllerState = ControllerState.neutral()
    private var lastSecondaryState: SecondaryControlsState = SecondaryControlsState()
    private var lastSensorUiPushMs: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        configureFullscreenEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Restore persisted user sensitivity/deadzone/haptic/host preferences cleanly
        val prefs = getSharedPreferences("apexdrive_prefs", Context.MODE_PRIVATE)
        val initialHost = prefs.getString("target_host", "10.167.84.208") ?: "10.167.84.208"
        val initialPort = prefs.getInt("target_port", 53535).coerceIn(1024, 65535)
        udpSender = UdpSender(initialHost, initialPort)
        ets2Client = Ets2TelemetryClient(initialHost, 53537) { udpSender.getSessionId() }
        dashLayoutStore = ApexDashLayoutStore(this)

        steeringEngine.settings = SteeringSettings(
            maxAngleDegrees = prefs.getFloat("steer_max_angle", 45.0f),
            visualMaxWheelDegrees = prefs.getFloat("steer_visual_max", 135.0f),
            deadZoneDegrees = prefs.getFloat("steer_deadzone_deg", 2.0f),
            deadZoneFraction = null,
            sensitivity = prefs.getFloat("steer_sensitivity", 1.0f),
            responseCurve = if (prefs.getString("steer_curve", "PROGRESSIVE") == "LINEAR") {
                ResponseCurveType.LINEAR
            } else {
                ResponseCurveType.PROGRESSIVE
            },
            smoothingTimeConstantSeconds = prefs.getFloat("steer_smoothing_sec", 0.035f),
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
            controlsHapticsEnabled = prefs.getBoolean("haptic_controls", true)
        )
        showSecondaryControlsState.value = prefs.getBoolean("show_secondary", true)

        hapticManager = AndroidHapticFeedbackManager(this, hapticSettingsState.value)

        // Initialize Android SensorManager (prefer QTI Game Rotation Vector Type 15 on Honor 200)
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

        setContent {
            val rawOrientation by remember { rawOrientationState }
            var isSettingsOpen by remember { isSettingsOpenState }
            val telemetry by udpSender.telemetry.collectAsState()
            var steeringSettingsState by remember { mutableStateOf(steeringEngine.settings) }
            var accelSettings by remember { acceleratorSettingsState }
            var brakeSettings by remember { brakeSettingsState }
            var hapticSettings by remember { hapticSettingsState }
            var showSecondary by remember { showSecondaryControlsState }
            val pauseToken by remember { lifecyclePauseTokenState }
            var settingsCalTick by remember { mutableIntStateOf(0) }

            ApexDriveShellScreen(
                steeringEngine = steeringEngine,
                currentRawOrientation = rawOrientation,
                isConnectedToPc = telemetry.isConnected,
                targetHost = telemetry.targetHost,
                latencyMs = telemetry.rttMs,
                steeringSettings = steeringSettingsState,
                acceleratorSettings = accelSettings,
                brakeSettings = brakeSettings,
                showSecondaryControls = showSecondary,
                lifecyclePauseToken = pauseToken,
                externalCalibrationTick = settingsCalTick,
                hapticController = hapticManager,
                ets2Client = ets2Client,
                layoutStore = dashLayoutStore,
                onStateUpdated = { state, secondary ->
                    lastTransmittedState = state
                    lastSecondaryState = secondary
                    udpSender.sendState(state, secondary)
                },
                onOpenSettings = { isSettingsOpen = true },
                modifier = Modifier.fillMaxSize()
            )

            if (isSettingsOpen) {
                SteeringSettingsScreen(
                    currentSettings = steeringSettingsState,
                    acceleratorSettings = accelSettings,
                    brakeSettings = brakeSettings,
                    hapticSettings = hapticSettings,
                    showSecondaryControls = showSecondary,
                    telemetry = telemetry,
                    onCalibrateNow = {
                        steeringEngine.calibrate(rawOrientation)
                        hapticManager.resetOnCalibration()
                        hapticManager.triggerTactileControl(TactileControlType.CALIBRATE)
                        settingsCalTick += 1
                    },
                    onSaveAll = { updatedSteering, updatedAccel, updatedBrake, updatedHaptics, updatedShowSec, targetHost, targetPort ->
                        steeringEngine.settings = updatedSteering
                        steeringSettingsState = updatedSteering
                        accelSettings = updatedAccel
                        brakeSettings = updatedBrake
                        hapticSettings = updatedHaptics
                        hapticManager.updateSettings(updatedHaptics)
                        showSecondary = updatedShowSec

                        prefs.edit()
                            .putString("target_host", targetHost)
                            .putInt("target_port", targetPort)
                            .putFloat("steer_max_angle", updatedSteering.maxAngleDegrees)
                            .putFloat("steer_visual_max", updatedSteering.visualMaxWheelDegrees)
                            .putFloat("steer_deadzone_deg", updatedSteering.effectiveDeadZoneDegrees())
                            .putFloat("steer_sensitivity", updatedSteering.sensitivity)
                            .putString("steer_curve", updatedSteering.responseCurve.name)
                            .putFloat("steer_smoothing_sec", updatedSteering.smoothingTimeConstantSeconds)
                            .putBoolean("steer_invert", updatedSteering.invertDirection)
                            .putFloat("accel_sens", updatedAccel.sensitivity)
                            .putString("accel_curve", updatedAccel.responseCurve.name)
                            .putFloat("brake_sens", updatedBrake.sensitivity)
                            .putString("brake_curve", updatedBrake.responseCurve.name)
                            .putBoolean("haptic_enabled", updatedHaptics.enabled)
                            .putFloat("haptic_intensity", updatedHaptics.intensityFraction)
                            .putFloat("haptic_steer_interval", updatedHaptics.steeringTickIntervalDegrees)
                            .putBoolean("haptic_center_notch", updatedHaptics.steeringCenterNotchEnabled)
                            .putBoolean("haptic_lock_thud", updatedHaptics.steeringLockThudEnabled)
                            .putBoolean("haptic_pedals", updatedHaptics.pedalHapticsEnabled)
                            .putBoolean("haptic_controls", updatedHaptics.controlsHapticsEnabled)
                            .putBoolean("show_secondary", updatedShowSec)
                            .apply()

                        if (targetHost != udpSender.getTargetHost() || targetPort != udpSender.getTargetPort()) {
                            udpSender.reconnect(targetHost, targetPort)
                            ets2Client.setHost(targetHost)
                        }
                    },
                    onDismiss = { isSettingsOpen = false }
                )
            }
        }
    }

    private fun configureFullscreenEdgeToEdge() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            configureFullscreenEdgeToEdge()
        }
    }

    override fun onResume() {
        super.onResume()
        configureFullscreenEdgeToEdge()
        rotationSensor?.let {
            // Register at GAME delay (up to 200 Hz on Honor 200 hardware)
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
        neutralizeInputs()
    }

    override fun onStop() {
        super.onStop()
        neutralizeInputs()
    }

    override fun onDestroy() {
        super.onDestroy()
        hapticManager.release()
        ets2Client.close()
        udpSender.close()
    }

    private fun neutralizeInputs() {
        lifecyclePauseTokenState.intValue += 1
        hapticManager.pauseAndCancel()
        val neutralSecondary = ControllerStateMachine.reduce(lastSecondaryState, ControllerAction.LifecyclePause)
        lastSecondaryState = neutralSecondary
        val neutral = ControllerState.neutral()
        lastTransmittedState = neutral
        udpSender.sendState(neutral, neutralSecondary)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.values == null) return
        if (event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR ||
            event.sensor.type == Sensor.TYPE_ROTATION_VECTOR
        ) {
            val nowMs = android.os.SystemClock.elapsedRealtime()
            if ((nowMs - lastSensorUiPushMs) < 15L) {
                return
            }
            lastSensorUiPushMs = nowMs
            val q = Quaternion.fromAndroidRotationVector(event.values)
            rawOrientationState.value = q
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // No-op for orientation vector
    }
}

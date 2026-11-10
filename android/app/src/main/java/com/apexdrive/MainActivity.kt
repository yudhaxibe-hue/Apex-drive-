package com.apexdrive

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
import com.apexdrive.core.model.*
import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.transport.UdpSender
import com.apexdrive.feature.controller.DashboardCockpitScreen
import com.apexdrive.feature.settings.SteeringSettingsScreen

class MainActivity : ComponentActivity(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private var rotationSensor: Sensor? = null
    private val steeringEngine = SteeringEngine()
    private val udpSender = UdpSender("10.167.84.208", 53535)

    // Live sensor & cockpit UI states observed by Compose
    private val rawOrientationState = mutableStateOf(Quaternion.IDENTITY)
    private val isSettingsOpenState = mutableStateOf(false)
    private val acceleratorSettingsState = mutableStateOf(PedalSettings())
    private val brakeSettingsState = mutableStateOf(PedalSettings())
    private val showSecondaryControlsState = mutableStateOf(true)
    private val lifecyclePauseTokenState = mutableIntStateOf(0)

    private var lastTransmittedState: ControllerState = ControllerState.neutral()
    private var lastSecondaryState: SecondaryControlsState = SecondaryControlsState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        configureFullscreenEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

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
            var showSecondary by remember { showSecondaryControlsState }
            val pauseToken by remember { lifecyclePauseTokenState }
            var settingsCalTick by remember { mutableIntStateOf(0) }

            DashboardCockpitScreen(
                steeringEngine = steeringEngine,
                currentRawOrientation = rawOrientation,
                isConnectedToMac = telemetry.isConnected,
                targetHost = telemetry.targetHost,
                latencyMs = telemetry.rttMs,
                steeringSettings = steeringSettingsState,
                acceleratorSettings = accelSettings,
                brakeSettings = brakeSettings,
                showSecondaryControls = showSecondary,
                lifecyclePauseToken = pauseToken,
                externalCalibrationTick = settingsCalTick,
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
                    showSecondaryControls = showSecondary,
                    telemetry = telemetry,
                    onCalibrateNow = {
                        steeringEngine.calibrate(rawOrientation)
                        settingsCalTick += 1
                    },
                    onSaveAll = { updatedSteering, updatedAccel, updatedBrake, updatedShowSec, targetHost, targetPort ->
                        steeringEngine.settings = updatedSteering
                        steeringSettingsState = updatedSteering
                        accelSettings = updatedAccel
                        brakeSettings = updatedBrake
                        showSecondary = updatedShowSec
                        if (targetHost != udpSender.getTargetHost() || targetPort != udpSender.getTargetPort()) {
                            udpSender.reconnect(targetHost, targetPort)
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
        udpSender.close()
    }

    private fun neutralizeInputs() {
        lifecyclePauseTokenState.intValue += 1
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
            val q = Quaternion.fromAndroidRotationVector(event.values)
            rawOrientationState.value = q
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // No-op for orientation vector
    }
}

package com.apexdrive

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.apexdrive.core.model.ControllerState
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

    // Live raw sensor orientation state observed by Compose
    private val rawOrientationState = mutableStateOf(Quaternion.IDENTITY)
    private val isSettingsOpenState = mutableStateOf(false)
    private var lastTransmittedState: ControllerState? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Keep screen awake while driving
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Initialize Android SensorManager
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager

        // Prefer Qualcomm Game Rotation Vector (Type 15) on Honor 200 for lower magnetic jitter
        rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

        setContent {
            val rawOrientation by remember { rawOrientationState }
            var isSettingsOpen by remember { isSettingsOpenState }

            DashboardCockpitScreen(
                steeringEngine = steeringEngine,
                currentRawOrientation = rawOrientation,
                isConnectedToMac = false,
                latencyMs = 4,
                onStateUpdated = { state ->
                    lastTransmittedState = state
                    udpSender.sendState(state)
                },
                onOpenSettings = { isSettingsOpen = true },
                modifier = Modifier.fillMaxSize()
            )

            if (isSettingsOpen) {
                SteeringSettingsScreen(
                    currentSettings = steeringEngine.settings,
                    onSaveSettings = { updated ->
                        steeringEngine.settings = updated
                    },
                    onDismiss = { isSettingsOpen = false }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        rotationSensor?.let {
            // Register at GAME delay (up to 200 Hz on Honor 200 hardware)
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
        // Mandatory fail-safe neutralization on pause / screen-lock / interruption
        neutralizeInputs()
    }

    override fun onStop() {
        super.onStop()
        neutralizeInputs()
    }

    private fun neutralizeInputs() {
        // Immediately reset steering and pedal outputs to neutral center
        val neutral = ControllerState.neutral()
        lastTransmittedState = neutral
        udpSender.sendState(neutral)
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

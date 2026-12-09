package com.apexdrive

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.apexdrive.core.haptics.NoOpHapticFeedbackController
import com.apexdrive.core.model.ApexDashLayoutStore
import com.apexdrive.core.model.PedalSettings
import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.CockpitLayoutSettings
import com.apexdrive.core.steering.DriveLayoutStyle
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringInputMode
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.ui.ApexDriveTheme
import com.apexdrive.feature.controller.DashboardCockpitScreen
import com.apexdrive.feature.ets2.ApexDriveMode
import com.apexdrive.feature.ets2.ApexDriveShellScreen
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w900dp-h450dp-xxhdpi")
class V220ZeroOverlapAndRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun assertZeroOverlap(tags: List<String>, label: String) {
        val bounds: Map<String, Rect> = tags.associateWith { tag ->
            composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        for (i in tags.indices) {
            for (j in i + 1 until tags.size) {
                val a = bounds[tags[i]]!!
                val b = bounds[tags[j]]!!
                val xOverlap = minOf(a.right, b.right) - maxOf(a.left, b.left)
                val yOverlap = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                assertFalse(
                    "$label overlap between ${tags[i]} $a and ${tags[j]} $b",
                    xOverlap > 1.5f && yOverlap > 1.5f
                )
            }
        }
    }

    private fun checkClassicDriveWithCruise(widthDp: Dp, heightDp: Dp, mode: SteeringInputMode) {
        val engine = SteeringEngine(SteeringSettings(inputMode = mode))
        engine.calibrate(Quaternion.IDENTITY)
        composeRule.setContent {
            ApexDriveTheme {
                Box(modifier = Modifier.size(widthDp, heightDp)) {
                    DashboardCockpitScreen(
                        steeringEngine = engine,
                        currentRawOrientation = Quaternion.IDENTITY,
                        steeringSettings = engine.settings,
                        hapticController = NoOpHapticFeedbackController,
                        onStateUpdated = { _, _ -> },
                        onOpenSettings = {},
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        val steerTags = if (mode == SteeringInputMode.STEER_BUTTONS) {
            listOf("steer_pad_left", "steer_pad_right", "horn_pill")
        } else {
            listOf("steering_wheel")
        }
        assertZeroOverlap(
            listOf(
                "drive_telemetry_hud",
                "drive_cruise_strip",
                "brake_pedal",
                "gas_pedal",
                "dpad_control",
                "aux_cluster",
                "gear_selector",
                "mode_switch_pill",
                "ebrake_control",
                "trim_bar"
            ) + steerTags,
            "Classic DRIVE $mode ${widthDp}x${heightDp}"
        )
    }

    @Test
    fun classicDriveGyroZeroOverlap760x350() = checkClassicDriveWithCruise(760.dp, 350.dp, SteeringInputMode.GYRO)

    @Test
    fun classicDriveWheelZeroOverlap820x369() = checkClassicDriveWithCruise(820.dp, 369.dp, SteeringInputMode.TOUCH_WHEEL)

    @Test
    fun classicDriveKeysZeroOverlap760x350() = checkClassicDriveWithCruise(760.dp, 350.dp, SteeringInputMode.STEER_BUTTONS)

    @Test
    fun twoThumbKeysZeroOverlap820x324() {
        val engine = SteeringEngine(SteeringSettings(inputMode = SteeringInputMode.STEER_BUTTONS))
        engine.calibrate(Quaternion.IDENTITY)
        composeRule.setContent {
            ApexDriveTheme {
                Box(modifier = Modifier.size(820.dp, 324.dp)) {
                    DashboardCockpitScreen(
                        steeringEngine = engine,
                        currentRawOrientation = Quaternion.IDENTITY,
                        steeringSettings = engine.settings,
                        cockpitLayoutSettings = CockpitLayoutSettings(driveLayoutStyle = DriveLayoutStyle.TWO_THUMB),
                        hapticController = NoOpHapticFeedbackController,
                        onStateUpdated = { _, _ -> },
                        onOpenSettings = {},
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        assertZeroOverlap(
            listOf("steer_pad_left", "steer_pad_right", "horn_pill", "brake_pedal", "gas_pedal", "drive_telemetry_hud", "drive_cruise_strip", "drive_favorite_bar", "gear_selector", "mode_switch_pill"),
            "Two-thumb KEYS 820x324"
        )
    }

    @Test
    fun hybridWithCruiseAndAuxZeroOverlap760x350() {
        val engine = SteeringEngine(SteeringSettings(inputMode = SteeringInputMode.GYRO))
        engine.calibrate(Quaternion.IDENTITY)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val ets2Client = Ets2TelemetryClient("", 53537) { 1L }
        val layoutStore = ApexDashLayoutStore(ctx)
        composeRule.setContent {
            ApexDriveTheme {
                Box(modifier = Modifier.size(760.dp, 350.dp)) {
                    ApexDriveShellScreen(
                        steeringEngine = engine,
                        currentRawOrientation = Quaternion.IDENTITY,
                        isConnectedToPc = true,
                        targetHost = "192.168.1.42",
                        latencyMs = 4,
                        steeringSettings = engine.settings,
                        acceleratorSettings = PedalSettings(),
                        brakeSettings = PedalSettings(),
                        showSecondaryControls = true,
                        lifecyclePauseToken = 0,
                        externalCalibrationTick = 0,
                        hapticController = NoOpHapticFeedbackController,
                        ets2Client = ets2Client,
                        layoutStore = layoutStore,
                        initialMode = ApexDriveMode.HYBRID,
                        onStateUpdated = { _, _ -> },
                        onOpenSettings = {},
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        assertZeroOverlap(
            listOf("hybrid_gear_tile", "hybrid_speed_tile", "hybrid_fuel_tile", "hybrid_cruise_strip", "hybrid_aux_strip", "hybrid_quick_row", "hybrid_brake_pedal", "hybrid_gas_pedal", "hybrid_gear_selector"),
            "HYBRID 760x350"
        )
    }
}

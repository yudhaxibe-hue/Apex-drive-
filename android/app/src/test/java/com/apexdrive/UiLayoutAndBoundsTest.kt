package com.apexdrive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.apexdrive.core.model.ApexDashLayoutStore
import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringInputMode
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.transport.ConnectionTelemetry
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.ui.ApexDriveTheme
import com.apexdrive.feature.controller.DashboardCockpitScreen
import com.apexdrive.feature.ets2.ApexDriveMode
import com.apexdrive.feature.ets2.ApexDriveShellScreen
import com.apexdrive.feature.settings.SteeringSettingsScreen
import com.apexdrive.core.model.PedalSettings
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w900dp-h450dp-xxhdpi")
class UiLayoutAndBoundsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun checkNonOverlappingCockpit(widthDp: Dp, heightDp: Dp, fontScale: Float, mode: SteeringInputMode) {
        val engine = SteeringEngine(SteeringSettings(inputMode = mode))
        engine.calibrate(Quaternion.IDENTITY)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = fontScale)) {
                ApexDriveTheme {
                    Box(modifier = Modifier.size(widthDp, heightDp)) {
                        DashboardCockpitScreen(
                            steeringEngine = engine,
                            currentRawOrientation = Quaternion.IDENTITY,
                            steeringSettings = engine.settings,
                            onStateUpdated = { _, _ -> },
                            onOpenSettings = {},
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        val commonTags = listOf(
            "brake_pedal",
            "gas_pedal",
            "paddle_minus",
            "paddle_plus",
            "turn_left",
            "turn_right",
            "dpad_control",
            "aux_cluster",
            "gear_selector",
            "mode_switch_pill",
            "ebrake_control",
            "trim_bar"
        )
        val activeTags = if (mode == SteeringInputMode.STEER_BUTTONS) {
            composeRule.onNodeWithTag("steering_wheel").assertDoesNotExist()
            commonTags + listOf("steer_pad_left", "steer_pad_right")
        } else {
            composeRule.onNodeWithTag("steer_pad_left").assertDoesNotExist()
            composeRule.onNodeWithTag("steer_pad_right").assertDoesNotExist()
            commonTags + listOf("steering_wheel")
        }

        val bounds = mutableMapOf<String, Rect>()
        activeTags.forEach { tag ->
            val rect = composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$tag has non-positive size: $rect", rect.width > 1f && rect.height > 1f)
            bounds[tag] = rect
        }

        // Pairwise non-overlap assertion (allowing 1px rounding tolerance)
        val keys = bounds.keys.toList()
        for (i in keys.indices) {
            for (j in i + 1 until keys.size) {
                val a = bounds[keys[i]]!!
                val b = bounds[keys[j]]!!
                val xOverlap = minOf(a.right, b.right) - maxOf(a.left, b.left)
                val yOverlap = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                assertFalse(
                    "Overlap detected between ${keys[i]} $a and ${keys[j]} $b on ${widthDp}x${heightDp} fontScale=$fontScale",
                    xOverlap > 1.5f && yOverlap > 1.5f
                )
            }
        }
    }

    @Test
    fun honor200LandscapeGyroZeroOverlap() {
        checkNonOverlappingCockpit(820.dp, 369.dp, 1.0f, SteeringInputMode.GYRO)
    }

    @Test
    fun honor200LandscapeLargeFontZeroOverlap() {
        checkNonOverlappingCockpit(820.dp, 369.dp, 1.3f, SteeringInputMode.TOUCH_WHEEL)
    }

    @Test
    fun compactPhoneLandscapeSteerButtonsZeroOverlap() {
        checkNonOverlappingCockpit(760.dp, 350.dp, 1.0f, SteeringInputMode.STEER_BUTTONS)
    }

    @Test
    fun settingsTabsRenderCrossPlatformCopyWithoutHardcodedMac() {
        composeRule.setContent {
            ApexDriveTheme {
                Box(modifier = Modifier.size(820.dp, 369.dp)) {
                    SteeringSettingsScreen(
                        currentSettings = SteeringSettings(),
                        acceleratorSettings = PedalSettings(),
                        brakeSettings = PedalSettings(),
                        showSecondaryControls = true,
                        telemetry = ConnectionTelemetry(),
                        onCalibrateNow = {},
                        onSaveAll = { _, _, _, _, _, _, _ -> },
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText("Connection & QR").assertIsDisplayed()
        composeRule.onNodeWithText("Steering & 180° Adapt").assertIsDisplayed().performClick()
        composeRule.onAllNodesWithText("ETS2 180° Adapt")[0].assertIsDisplayed()
        composeRule.onNodeWithText("Assetto Corsa Track").assertIsDisplayed()
        composeRule.onNodeWithText("Pedals & Haptics").performClick()
        composeRule.onNodeWithText("Updates & ETS2").performClick()
    }

    private fun checkShellDriveWithBanner(widthDp: Dp, heightDp: Dp) {
        val engine = SteeringEngine(SteeringSettings(inputMode = SteeringInputMode.GYRO))
        engine.calibrate(Quaternion.IDENTITY)
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val ets2Client = Ets2TelemetryClient("", 53537) { 1L }
        val layoutStore = ApexDashLayoutStore(ctx)

        composeRule.setContent {
            ApexDriveTheme {
                Box(modifier = Modifier.size(widthDp, heightDp)) {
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
                        hapticController = com.apexdrive.core.haptics.NoOpHapticFeedbackController,
                        ets2Client = ets2Client,
                        layoutStore = layoutStore,
                        initialMode = ApexDriveMode.DRIVE,
                        initialBanner = "ETS2 Telemetry Active — switch to HYBRID or CLUSTER in the Cab Menu anytime",
                        onStateUpdated = { _, _ -> },
                        onOpenSettings = {},
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        val tags = listOf(
            "shell_top_bar",
            "brake_pedal",
            "gas_pedal",
            "steering_wheel",
            "paddle_minus",
            "paddle_plus",
            "turn_left",
            "turn_right",
            "dpad_control",
            "aux_cluster",
            "gear_selector",
            "mode_switch_pill",
            "ebrake_control",
            "trim_bar"
        )
        val bounds = tags.associateWith { tag ->
            composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        val keys = bounds.keys.toList()
        for (i in keys.indices) {
            for (j in i + 1 until keys.size) {
                val a = bounds[keys[i]]!!
                val b = bounds[keys[j]]!!
                val xOverlap = minOf(a.right, b.right) - maxOf(a.left, b.left)
                val yOverlap = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                assertFalse(
                    "Shell DRIVE overlap between ${keys[i]} $a and ${keys[j]} $b on ${widthDp}x${heightDp}",
                    xOverlap > 1.5f && yOverlap > 1.5f
                )
            }
        }
    }

    private fun checkShellHybridBounds(widthDp: Dp, heightDp: Dp) {
        val engine = SteeringEngine(SteeringSettings(inputMode = SteeringInputMode.GYRO))
        engine.calibrate(Quaternion.IDENTITY)
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val ets2Client = Ets2TelemetryClient("", 53537) { 1L }
        val layoutStore = ApexDashLayoutStore(ctx)

        composeRule.setContent {
            ApexDriveTheme {
                Box(modifier = Modifier.size(widthDp, heightDp)) {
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
                        hapticController = com.apexdrive.core.haptics.NoOpHapticFeedbackController,
                        ets2Client = ets2Client,
                        layoutStore = layoutStore,
                        initialMode = ApexDriveMode.HYBRID,
                        initialBanner = "ETS2 Telemetry Active",
                        onStateUpdated = { _, _ -> },
                        onOpenSettings = {},
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        val density = ctx.resources.displayMetrics.density
        val minTouchPx = 47.5f * density
        val quickTags = listOf(
            "hybrid_quick_light_mode",
            "hybrid_quick_hazard",
            "hybrid_quick_cruise_toggle",
            "hybrid_quick_engine_crank",
            "hybrid_all_keys_btn"
        )
        quickTags.forEach { tag ->
            val rect = composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$tag width ${rect.width}px < 48dp on ${widthDp}x${heightDp}", rect.width >= minTouchPx)
            assertTrue("$tag height ${rect.height}px < 48dp on ${widthDp}x${heightDp}", rect.height >= minTouchPx)
        }

        val nonOverlapTags = listOf(
            "shell_top_bar",
            "hybrid_brake_pedal",
            "hybrid_center_col",
            "hybrid_gear_selector",
            "hybrid_gas_pedal"
        )
        val bounds = nonOverlapTags.associateWith { tag ->
            composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        val keys = bounds.keys.toList()
        for (i in keys.indices) {
            for (j in i + 1 until keys.size) {
                val a = bounds[keys[i]]!!
                val b = bounds[keys[j]]!!
                val xOverlap = minOf(a.right, b.right) - maxOf(a.left, b.left)
                val yOverlap = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                assertFalse(
                    "Shell HYBRID overlap between ${keys[i]} $a and ${keys[j]} $b on ${widthDp}x${heightDp}",
                    xOverlap > 1.5f && yOverlap > 1.5f
                )
            }
        }
    }

    @Test
    fun shellWrappedDriveWithBannerZeroOverlap760x350() {
        checkShellDriveWithBanner(760.dp, 350.dp)
    }

    @Test
    fun shellWrappedDriveWithBannerZeroOverlap820x369() {
        checkShellDriveWithBanner(820.dp, 369.dp)
    }

    @Test
    fun shellWrappedHybridModeZeroOverlapAndMinTargets760x350() {
        checkShellHybridBounds(760.dp, 350.dp)
    }

    @Test
    fun shellWrappedHybridModeZeroOverlapAndMinTargets820x369() {
        checkShellHybridBounds(820.dp, 369.dp)
    }

    @Test
    fun mainActivityLaunchesWithoutCrash() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        assertFalse(activity.isFinishing)
        controller.pause().stop().destroy()
    }
}

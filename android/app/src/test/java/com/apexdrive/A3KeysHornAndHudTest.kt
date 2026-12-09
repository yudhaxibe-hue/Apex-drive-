package com.apexdrive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.apexdrive.core.haptics.NoOpHapticFeedbackController
import com.apexdrive.core.model.UnitPreferences
import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringInputMode
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.transport.Ets2TelemetryState
import com.apexdrive.core.ui.ApexDriveTheme
import com.apexdrive.feature.controller.DashboardCockpitScreen
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w820dp-h369dp-xxhdpi")
class A3KeysHornAndHudTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun keysModeHasZeroOverlapBetweenSteerPadsHornAndHud() {
        val engine = SteeringEngine(SteeringSettings(inputMode = SteeringInputMode.STEER_BUTTONS))
        engine.calibrate(Quaternion.IDENTITY)

        composeRule.setContent {
            ApexDriveTheme {
                Box(modifier = Modifier.size(820.dp, 324.dp)) {
                    DashboardCockpitScreen(
                        steeringEngine = engine,
                        currentRawOrientation = Quaternion.IDENTITY,
                        steeringSettings = engine.settings,
                        hapticController = NoOpHapticFeedbackController,
                        ets2Telemetry = Ets2TelemetryState(
                            sdkActive = true,
                            speedMps = 25f, // 90 km/h
                            rpm = 1400f,
                            rpmMax = 2500f,
                            fuelLiters = 420f,
                            fuelCapacityLiters = 800f,
                            gearLabel = "12"
                        ),
                        unitPreferences = UnitPreferences(),
                        onStateUpdated = { _, _ -> },
                        onOpenSettings = {},
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        val tags = listOf("drive_telemetry_hud", "steer_pad_left", "steer_pad_right", "horn_pill")
        val bounds = tags.associateWith { tag ->
            composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        for (i in tags.indices) {
            for (j in i + 1 until tags.size) {
                val a = bounds[tags[i]]!!
                val b = bounds[tags[j]]!!
                val xOverlap = minOf(a.right, b.right) - maxOf(a.left, b.left)
                val yOverlap = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                assertFalse(
                    "Overlap between ${tags[i]} $a and ${tags[j]} $b",
                    xOverlap > 1.5f && yOverlap > 1.5f
                )
            }
        }
        composeRule.onNodeWithText("90").assertIsDisplayed()
        composeRule.onNodeWithText("12").assertIsDisplayed()
    }
}

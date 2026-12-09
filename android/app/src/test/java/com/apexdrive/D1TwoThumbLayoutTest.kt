package com.apexdrive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.apexdrive.core.haptics.NoOpHapticFeedbackController
import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.CockpitLayoutSettings
import com.apexdrive.core.steering.DriveLayoutStyle
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringInputMode
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.ui.ApexDriveTheme
import com.apexdrive.feature.controller.DashboardCockpitScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w820dp-h369dp-xxhdpi")
class D1TwoThumbLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun twoThumbWheelPlacesWheelBottomLeftAndPedalsBottomRight() {
        val engine = SteeringEngine(SteeringSettings(inputMode = SteeringInputMode.TOUCH_WHEEL))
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

        val wheelBounds = composeRule.onNodeWithTag("steering_wheel", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val brakeBounds = composeRule.onNodeWithTag("brake_pedal", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val gasBounds = composeRule.onNodeWithTag("gas_pedal", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("drive_telemetry_hud", useUnmergedTree = true).assertIsDisplayed()

        assertTrue("Wheel should be left of brake pedal in two-thumb WHEEL mode", wheelBounds.right < brakeBounds.left)
        assertTrue("Brake pedal should be left of gas pedal in side-by-side layout", brakeBounds.right < gasBounds.left)
    }

    @Test
    fun twoThumbGyroRendersGyroAngleArcAboveHud() {
        val engine = SteeringEngine(SteeringSettings(inputMode = SteeringInputMode.GYRO))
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

        val arcBounds = composeRule.onNodeWithTag("gyro_angle_arc", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val hudBounds = composeRule.onNodeWithTag("drive_telemetry_hud", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Gyro angle arc should sit above TelemetryHud", arcBounds.bottom <= hudBounds.top)
    }
}

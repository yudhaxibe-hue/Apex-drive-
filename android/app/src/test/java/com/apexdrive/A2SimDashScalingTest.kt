package com.apexdrive

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.apexdrive.core.haptics.NoOpHapticFeedbackController
import com.apexdrive.core.model.ApexDashLayoutStore
import com.apexdrive.core.model.ApexDashTemplates
import com.apexdrive.core.model.UnitPreferences
import com.apexdrive.core.transport.Ets2TelemetryClient
import com.apexdrive.core.transport.Ets2TelemetryState
import com.apexdrive.core.ui.ApexDriveTheme
import com.apexdrive.feature.ets2.ModularDashboardView
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w820dp-h369dp-xxhdpi")
class A2SimDashScalingTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun allStarterPresetsRenderWithoutSdkNativeOrErrors() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val layoutStore = ApexDashLayoutStore(ctx)
        val ets2Client = Ets2TelemetryClient("", 53537) { 1L }

        composeRule.setContent {
            ApexDriveTheme {
                Box(modifier = Modifier.size(820.dp, 324.dp)) {
                    ModularDashboardView(
                        layoutStore = layoutStore,
                        telemetry = Ets2TelemetryState(),
                        pendingButtons = emptySet(),
                        units = UnitPreferences(),
                        telemetryClient = ets2Client,
                        haptics = NoOpHapticFeedbackController,
                        onBannerMessage = {}
                    )
                }
            }
        }

        ApexDashTemplates.all.forEach { preset ->
            composeRule.runOnIdle { layoutStore.loadTemplate(preset) }
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText("SDK-native", substring = true).assertCountEquals(0)
        }
    }
}

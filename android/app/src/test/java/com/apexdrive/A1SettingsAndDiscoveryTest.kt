package com.apexdrive

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.apexdrive.core.haptics.HapticSettings
import com.apexdrive.core.model.PedalSettings
import com.apexdrive.core.model.UnitPreferences
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.transport.ConnectionTelemetry
import com.apexdrive.core.ui.ApexDriveTheme
import com.apexdrive.core.update.UpdateState
import com.apexdrive.feature.settings.SteeringSettingsScreen
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w820dp-h369dp-xxhdpi")
class A1SettingsAndDiscoveryTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun verifyFirst_discoveringBadgeClearsWhenNotScanning() {
        composeRule.setContent {
            ApexDriveTheme {
                SteeringSettingsScreen(
                    currentSettings = SteeringSettings(),
                    acceleratorSettings = PedalSettings(),
                    brakeSettings = PedalSettings(),
                    hapticSettings = HapticSettings(),
                    showSecondaryControls = true,
                    telemetry = ConnectionTelemetry(isConnected = false, rttMs = 0),
                    discoveredHosts = emptyList(),
                    isScanningHosts = false,
                    updateState = UpdateState.UpToDate("2.1.1"),
                    currentAppVersion = "2.1.1",
                    unitPreferences = UnitPreferences(),
                    onUnitsChanged = {},
                    onScanHosts = {},
                    onLaunchQrScanner = {},
                    onCheckUpdates = {},
                    onInstallUpdate = {},
                    onReplayOnboarding = {},
                    onCalibrateNow = {},
                    onSaveAll = { _, _, _, _, _, _, _ -> },
                    onDismiss = {}
                )
            }
        }

        // Bug reproduction: when isScanningHosts=false & not connected, "DISCOVERING" must NOT stay stuck
        composeRule.onAllNodesWithText("DISCOVERING").assertCountEquals(0)
    }

    @Test
    fun verifyFirst_tabSwitchResetsRightPaneToTop() {
        composeRule.setContent {
            ApexDriveTheme {
                SteeringSettingsScreen(
                    currentSettings = SteeringSettings(),
                    acceleratorSettings = PedalSettings(),
                    brakeSettings = PedalSettings(),
                    hapticSettings = HapticSettings(),
                    showSecondaryControls = true,
                    telemetry = ConnectionTelemetry(isConnected = false, rttMs = 0),
                    discoveredHosts = emptyList(),
                    isScanningHosts = false,
                    updateState = UpdateState.UpToDate("2.1.1"),
                    currentAppVersion = "2.1.1",
                    unitPreferences = UnitPreferences(),
                    onUnitsChanged = {},
                    onScanHosts = {},
                    onLaunchQrScanner = {},
                    onCheckUpdates = {},
                    onInstallUpdate = {},
                    onReplayOnboarding = {},
                    onCalibrateNow = {},
                    onSaveAll = { _, _, _, _, _, _, _ -> },
                    onDismiss = {}
                )
            }
        }

        // Switch to Pedals & Haptics, scroll down to the bottom toggle, then switch to Updates & ETS2
        composeRule.onNodeWithText("Pedals & Haptics").performClick()
        composeRule.onNodeWithText("Switch & Paddle Detent").performScrollTo().assertIsDisplayed()

        // Switch to Steering & 180° Adapt: top card must be visible at scroll 0 without being stuck mid-page
        composeRule.onNodeWithText("Steering & 180° Adapt").performClick()
        composeRule.onNodeWithText("Steering Source (Mutually Exclusive)").assertIsDisplayed()
    }

    @Test
    fun verifyFirst_replaySetupWizardFiresCallbacks() {
        var dismissed = false
        var replayed = false
        composeRule.setContent {
            ApexDriveTheme {
                SteeringSettingsScreen(
                    currentSettings = SteeringSettings(),
                    acceleratorSettings = PedalSettings(),
                    brakeSettings = PedalSettings(),
                    hapticSettings = HapticSettings(),
                    showSecondaryControls = true,
                    telemetry = ConnectionTelemetry(isConnected = false, rttMs = 0),
                    discoveredHosts = emptyList(),
                    isScanningHosts = false,
                    updateState = UpdateState.UpToDate("2.1.1"),
                    currentAppVersion = "2.1.1",
                    unitPreferences = UnitPreferences(),
                    onUnitsChanged = {},
                    onScanHosts = {},
                    onLaunchQrScanner = {},
                    onCheckUpdates = {},
                    onInstallUpdate = {},
                    onReplayOnboarding = { replayed = true },
                    onCalibrateNow = {},
                    onSaveAll = { _, _, _, _, _, _, _ -> },
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithText("Updates & ETS2").performClick()
        composeRule.onNodeWithText("Replay Setup Wizard").performScrollTo().performClick()
        assertTrue("Settings should dismiss when Replay Setup Wizard is tapped", dismissed)
        assertTrue("onReplayOnboarding should fire when Replay Setup Wizard is tapped", replayed)
    }
}

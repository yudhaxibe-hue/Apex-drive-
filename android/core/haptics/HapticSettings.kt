package com.apexdrive.core.haptics

/**
 * Universal DualSense-inspired haptic settings exposed globally across all driving & racing games.
 * Per Engineering Spec §4.4, haptics remain optional and never block sensor or network input.
 */
data class HapticSettings(
    val enabled: Boolean = true,
    val intensityFraction: Float = 0.85f,
    val steeringTickIntervalDegrees: Float = 10.0f,
    val steeringCenterNotchEnabled: Boolean = true,
    val steeringLockThudEnabled: Boolean = true,
    val pedalHapticsEnabled: Boolean = true,
    val controlsHapticsEnabled: Boolean = true,
    val roadRumbleHapticsEnabled: Boolean = true
)

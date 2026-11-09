package com.apexdrive.core.model

enum class GearPosition {
    PARK,
    REVERSE,
    NEUTRAL,
    DRIVE
}

enum class DPadDirection {
    NONE,
    UP,
    DOWN,
    LEFT,
    RIGHT
}

data class SecondaryControlsState(
    val gear: GearPosition = GearPosition.PARK,
    val eBrakeEngaged: Boolean = true,
    val dPadDirection: DPadDirection = DPadDirection.NONE,
    val headlightsOn: Boolean = false,
    val cameraViewToggle: Boolean = false,
    val turnIndicatorLeft: Boolean = false,
    val turnIndicatorRight: Boolean = false,
    val hornActive: Boolean = false
)

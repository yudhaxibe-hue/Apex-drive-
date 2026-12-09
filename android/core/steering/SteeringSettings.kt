package com.apexdrive.core.steering

enum class ResponseCurveType {
    LINEAR,
    PROGRESSIVE,
    ETS2_ADAPT
}

/**
 * Strictly mutually exclusive steering control sources.
 * When TOUCH_WHEEL or STEER_BUTTONS is active, gyroscope tilt input is ignored.
 * When GYRO is active, finger wheel rotation is ignored.
 */
enum class SteeringInputMode(val label: String) {
    GYRO("Gyro Tilt"),
    TOUCH_WHEEL("Touch Wheel"),
    STEER_BUTTONS("Steer Buttons")
}

data class SimSteeringPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val settings: SteeringSettings
)

object SimSteeringPresets {
    val all: List<SimSteeringPreset> = listOf(
        SimSteeringPreset(
            id = "ets2_180",
            title = "ETS2 180° Adapt",
            subtitle = "±90° lock · 20% -> 40% curve",
            settings = SteeringSettings(
                maxAngleDegrees = 90.0f,
                responseCurve = ResponseCurveType.ETS2_ADAPT,
                adaptRatioAt20Percent = 0.40f,
                speedAdaptiveDamping = true,
                smoothingTimeConstantSeconds = 0.035f
            )
        ),
        SimSteeringPreset(
            id = "ats_highway",
            title = "ATS Highway",
            subtitle = "±110° lock · calm center",
            settings = SteeringSettings(
                maxAngleDegrees = 110.0f,
                responseCurve = ResponseCurveType.ETS2_ADAPT,
                adaptRatioAt20Percent = 0.30f,
                speedAdaptiveDamping = true,
                smoothingTimeConstantSeconds = 0.045f
            )
        ),
        SimSteeringPreset(
            id = "ac_track",
            title = "Assetto Corsa Track",
            subtitle = "±65° lock · 1:1 linear precision",
            settings = SteeringSettings(
                maxAngleDegrees = 65.0f,
                responseCurve = ResponseCurveType.LINEAR,
                speedAdaptiveDamping = false,
                smoothingTimeConstantSeconds = 0.020f
            )
        ),
        SimSteeringPreset(
            id = "beamng_rally",
            title = "BeamNG Rally",
            subtitle = "±80° lock · progressive snap",
            settings = SteeringSettings(
                maxAngleDegrees = 80.0f,
                responseCurve = ResponseCurveType.PROGRESSIVE,
                progressiveExponent = 1.45f,
                speedAdaptiveDamping = false,
                smoothingTimeConstantSeconds = 0.025f
            )
        )
    )
}

data class SteeringSettings(
    val inputMode: SteeringInputMode = SteeringInputMode.GYRO,
    val maxAngleDegrees: Float = 90.0f, // 180° total lock (±90° handheld) default for easy control
    val visualMaxWheelDegrees: Float = 135.0f,
    val touchWheelMaxDegrees: Float = 360.0f,
    val deadZoneDegrees: Float = 2.0f,
    val deadZoneFraction: Float? = null,
    val sensitivity: Float = 1.0f,
    val responseCurve: ResponseCurveType = ResponseCurveType.ETS2_ADAPT,
    val progressiveExponent: Float = 1.6f,
    val adaptRatioAt20Percent: Float = 0.40f, // 20% phone turn -> 40% ETS2 wheel turn by default
    val speedAdaptiveDamping: Boolean = true,
    val touchSelfCenterOnRelease: Boolean = true,
    val smoothingTimeConstantSeconds: Float = 0.015f,
    val invertDirection: Boolean = false
) {
    fun effectiveDeadZoneDegrees(): Float {
        val clampedMax = if (maxAngleDegrees > 1.0f) maxAngleDegrees else 45.0f
        if (deadZoneFraction != null) {
            return (clampedMax * deadZoneFraction.coerceIn(0.0f, 0.4f))
        }
        return deadZoneDegrees.coerceIn(0.0f, clampedMax * 0.4f)
    }
}

enum class DriveLayoutStyle(val label: String) {
    CLASSIC("Classic"),
    TWO_THUMB("Two-thumb (experimental)")
}

enum class TransportMode(val label: String) {
    AUTO("Auto (USB / Wi-Fi)"),
    WIFI_UDP("Wi-Fi UDP (:53535)"),
    USB_ADB("USB Cable (WS :53536)")
}

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}

data class CockpitLayoutSettings(
    val driveLayoutStyle: DriveLayoutStyle = DriveLayoutStyle.CLASSIC,
    val swapHandsLeftHanded: Boolean = false,
    val splitPedalsInWheelMode: Boolean = false
)

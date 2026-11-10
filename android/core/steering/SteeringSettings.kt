package com.apexdrive.core.steering

enum class ResponseCurveType {
    LINEAR,
    PROGRESSIVE // Exponential / power curve providing fine precision near center
}

data class SteeringSettings(
    val maxAngleDegrees: Float = 45.0f, // Full steering lock at ±45° comfortable physical phone tilt
    val visualMaxWheelDegrees: Float = 135.0f, // Realistic on-screen steering wheel lock (±135°)
    val deadZoneDegrees: Float = 2.0f, // Center deadzone (±2°) so car tracks straight when level
    val deadZoneFraction: Float? = null, // Optional legacy fraction override when specified by tests/profiles
    val sensitivity: Float = 1.0f,
    val responseCurve: ResponseCurveType = ResponseCurveType.PROGRESSIVE,
    val progressiveExponent: Float = 1.6f,
    val smoothingTimeConstantSeconds: Float = 0.035f, // ~35ms low-pass smoothing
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

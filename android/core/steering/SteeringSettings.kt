package com.apexdrive.core.steering

enum class ResponseCurveType {
    LINEAR,
    PROGRESSIVE // Exponential / cubic curve providing fine precision near center
}

data class SteeringSettings(
    val maxAngleDegrees: Float = 40.0f,
    val deadZoneFraction: Float = 0.05f, // 5% dead zone around neutral center
    val sensitivity: Float = 1.0f,
    val responseCurve: ResponseCurveType = ResponseCurveType.PROGRESSIVE,
    val progressiveExponent: Float = 1.6f,
    val smoothingTimeConstantSeconds: Float = 0.035f, // ~35ms low-pass smoothing
    val invertDirection: Boolean = false
)

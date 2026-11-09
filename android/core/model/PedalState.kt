package com.apexdrive.core.model

import kotlin.math.pow

enum class PedalCurveType {
    LINEAR,
    PROGRESSIVE // Soft initial engagement near 0, rising exponentially to 100%
}

data class PedalSettings(
    val sensitivity: Float = 1.0f,         // 0.0 to 1.0 multiplier
    val responseCurve: PedalCurveType = PedalCurveType.PROGRESSIVE,
    val progressiveExponent: Float = 1.5f,
    val deadZoneNearZero: Float = 0.03f,   // 3% deadband to prevent resting touch jitter
    val invertDirection: Boolean = false,  // Default: drag upward increases pedal travel
    val returnToZeroOnRelease: Boolean = true // Default safe momentary operation
)

data class PedalState(
    val rawNormalizedTravel: Float = 0.0f, // [0.0f, 1.0f] raw vertical position
    val effectiveValue: Float = 0.0f,      // [0.0f, 1.0f] value after response curve & deadband
    val isEngaged: Boolean = false,
    val activePointerId: Long? = null
) {
    companion object {
        val RELEASED = PedalState(0.0f, 0.0f, false, null)

        /**
         * Calculates the processed analog pedal value from raw touch travel [0.0, 1.0].
         */
        fun calculateEffectiveValue(
            rawTravel: Float,
            settings: PedalSettings
        ): Float {
            val clamped = rawTravel.coerceIn(0.0f, 1.0f)
            val directed = if (settings.invertDirection) (1.0f - clamped) else clamped

            if (directed <= settings.deadZoneNearZero) {
                return 0.0f
            }

            val deadZone = settings.deadZoneNearZero.coerceIn(0.0f, 0.2f)
            val linearFrac = ((directed - deadZone) / (1.0f - deadZone)).coerceIn(0.0f, 1.0f)

            val curved = when (settings.responseCurve) {
                PedalCurveType.LINEAR -> linearFrac * settings.sensitivity
                PedalCurveType.PROGRESSIVE -> linearFrac.pow(settings.progressiveExponent) * settings.sensitivity
            }

            return curved.coerceIn(0.0f, 1.0f)
        }
    }
}

package com.apexdrive

import com.apexdrive.core.model.PedalCurveType
import com.apexdrive.core.model.PedalSettings
import com.apexdrive.core.model.PedalState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PedalModelTest {

    @Test
    fun testDeadZoneSuppression() {
        val settings = PedalSettings(deadZoneNearZero = 0.03f)
        // Values at or below 3% travel must return exact 0.0
        val zero = PedalState.calculateEffectiveValue(0.0f, settings)
        val tiny = PedalState.calculateEffectiveValue(0.025f, settings)
        assertEquals(0.0f, zero, 0.0001f)
        assertEquals(0.0f, tiny, 0.0001f)
    }

    @Test
    fun testLinearPedalProgression() {
        val settings = PedalSettings(
            sensitivity = 1.0f,
            responseCurve = PedalCurveType.LINEAR,
            deadZoneNearZero = 0.0f
        )
        // Test key verification points: 0%, 10%, 25%, 50%, 75%, 100%
        val v0 = PedalState.calculateEffectiveValue(0.0f, settings)
        val v10 = PedalState.calculateEffectiveValue(0.10f, settings)
        val v25 = PedalState.calculateEffectiveValue(0.25f, settings)
        val v50 = PedalState.calculateEffectiveValue(0.50f, settings)
        val v75 = PedalState.calculateEffectiveValue(0.75f, settings)
        val v100 = PedalState.calculateEffectiveValue(1.0f, settings)

        assertEquals(0.0f, v0, 0.001f)
        assertEquals(0.10f, v10, 0.001f)
        assertEquals(0.25f, v25, 0.001f)
        assertEquals(0.50f, v50, 0.001f)
        assertEquals(0.75f, v75, 0.001f)
        assertEquals(1.0f, v100, 0.001f)
    }

    @Test
    fun testProgressivePedalCurve() {
        val settings = PedalSettings(
            sensitivity = 1.0f,
            responseCurve = PedalCurveType.PROGRESSIVE,
            progressiveExponent = 2.0f, // quadratic
            deadZoneNearZero = 0.0f
        )
        // At 50% travel, quadratic gives 0.5^2 = 0.25 for gentle low-speed throttle/braking
        val v50 = PedalState.calculateEffectiveValue(0.50f, settings)
        assertEquals(0.25f, v50, 0.001f)

        // At 100% travel, reaches full 1.0
        val v100 = PedalState.calculateEffectiveValue(1.0f, settings)
        assertEquals(1.0f, v100, 0.001f)
    }

    @Test
    fun testSensitivityMultiplierAndClamping() {
        val highSens = PedalSettings(
            sensitivity = 1.5f,
            responseCurve = PedalCurveType.LINEAR,
            deadZoneNearZero = 0.0f
        )
        // 50% * 1.5 = 75%
        val v50 = PedalState.calculateEffectiveValue(0.50f, highSens)
        assertEquals(0.75f, v50, 0.001f)

        // 80% * 1.5 = 120% -> strictly clamped to 1.0
        val v80 = PedalState.calculateEffectiveValue(0.80f, highSens)
        assertEquals(1.0f, v80, 0.001f)
    }

    @Test
    fun testReleaseReturnsSafelyToZero() {
        val state = PedalState.RELEASED
        assertEquals(0.0f, state.rawNormalizedTravel, 0.0001f)
        assertEquals(0.0f, state.effectiveValue, 0.0001f)
        assertTrue(!state.isEngaged)
        assertTrue(state.activePointerId == null)
    }
}

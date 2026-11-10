package com.apexdrive

import com.apexdrive.core.haptics.*
import org.junit.Assert.*
import org.junit.Test

class HapticEngineTest {

    @Test
    fun testSteeringMicroTicksEvery10DegreesWithHysteresisAndBounds() {
        val engine = HapticEngine(HapticSettings(enabled = true, steeringTickIntervalDegrees = 10.0f))

        // Uncalibrated steering must stay silent
        assertNull(
            engine.updateSteering(
                rawAngleDegrees = 15f,
                visualWheelDegrees = 45f,
                maxAngleDegrees = 45f,
                deadZoneDegrees = 2f,
                isCalibrated = false,
                timestampMs = 100L
            )
        )

        // Initialize baseline cleanly at 0° without emitting a startup click
        assertNull(
            engine.updateSteering(
                rawAngleDegrees = 0f,
                visualWheelDegrees = 0f,
                maxAngleDegrees = 45f,
                deadZoneDegrees = 2f,
                isCalibrated = true,
                timestampMs = 100L
            )
        )

        // Turning past +10° boundary (+11.2°) triggers 5-10ms micro-tick
        val tick10 = engine.updateSteering(
            rawAngleDegrees = 4.0f,
            visualWheelDegrees = 11.2f,
            maxAngleDegrees = 45f,
            deadZoneDegrees = 2f,
            isCalibrated = true,
            timestampMs = 140L
        )
        assertTrue("Expected SteeringAngleTick at +11.2°, got $tick10", tick10 is HapticEffect.SteeringAngleTick)
        val duration10 = (tick10 as HapticEffect.SteeringAngleTick).durationMs
        assertTrue("Tick duration ($duration10 ms) must stay in 5-10ms", duration10 in 5..10)

        // Micro-tremor around 10° boundary (9.6° -> 10.4° -> 9.7°) must NOT chatter
        assertNull(engine.updateSteering(3.5f, 9.6f, 45f, 2f, true, 180L))
        assertNull(engine.updateSteering(3.8f, 10.4f, 45f, 2f, true, 220L))
        assertNull(engine.updateSteering(3.5f, 9.7f, 45f, 2f, true, 260L))

        // Continuing past +20° boundary (+21.5°) emits next progressive tick
        val tick20 = engine.updateSteering(
            rawAngleDegrees = 8.0f,
            visualWheelDegrees = 21.5f,
            maxAngleDegrees = 45f,
            deadZoneDegrees = 2f,
            isCalibrated = true,
            timestampMs = 310L
        )
        assertTrue(tick20 is HapticEffect.SteeringAngleTick)
        assertTrue((tick20 as HapticEffect.SteeringAngleTick).durationMs in 5..10)
    }

    @Test
    fun testSteeringCenterNotchOnCrossingZeroWithoutTremorChatter() {
        val engine = HapticEngine(HapticSettings(enabled = true))

        // Start centered; wobbling within ±2° deadzone must NOT trigger center notch
        assertNull(engine.updateSteering(0.0f, 0.0f, 45f, 2f, true, 100L))
        assertNull(engine.updateSteering(-1.8f, 0.0f, 45f, 2f, true, 140L))
        assertNull(engine.updateSteering(1.9f, 0.0f, 45f, 2f, true, 180L))
        assertNull(engine.updateSteering(-0.5f, 0.0f, 45f, 2f, true, 220L))

        // Turn smoothly to left (-12°) to arm center crossing
        engine.updateSteering(-12.0f, -24.0f, 45f, 2f, true, 300L)

        // Return smoothly to 0° -> triggers faint 8ms SteeringCenterNotch
        val centerNotch = engine.updateSteering(-0.3f, 0.0f, 45f, 2f, true, 400L)
        assertTrue("Expected SteeringCenterNotch crossing 0°, got $centerNotch", centerNotch is HapticEffect.SteeringCenterNotch)
        assertEquals(8, (centerNotch as HapticEffect.SteeringCenterNotch).durationMs)

        // Holding around 0° must not re-fire center notch
        assertNull(engine.updateSteering(0.4f, 0.0f, 45f, 2f, true, 450L))
        assertNull(engine.updateSteering(-1.2f, 0.0f, 45f, 2f, true, 500L))

        // Fast flick across center from right (+8°) straight to left (-5°) triggers once
        engine.updateSteering(8.0f, 18.0f, 45f, 2f, true, 600L)
        val fastCrossNotch = engine.updateSteering(-5.0f, -12.0f, 45f, 2f, true, 650L)
        assertTrue(fastCrossNotch is HapticEffect.SteeringCenterNotch)
    }

    @Test
    fun testSteeringLockDoublePulseThudWithHysteresis() {
        val engine = HapticEngine(HapticSettings(enabled = true))

        assertNull(engine.updateSteering(0f, 0f, 45f, 2f, true, 100L))
        engine.updateSteering(25f, 60f, 45f, 2f, true, 160L)

        // Hitting +45° steering lock emits firm double-pulse thud (pulses in 30-40ms)
        val rightLock = engine.updateSteering(45.0f, 135.0f, 45f, 2f, true, 240L)
        assertTrue("Expected SteeringLockDoubleThud at +45°, got $rightLock", rightLock is HapticEffect.SteeringLockDoubleThud)
        val thud = rightLock as HapticEffect.SteeringLockDoubleThud
        assertFalse(thud.isLeftLock)
        assertTrue("Pulse 1 (${thud.firstPulseMs}ms) must be 30-40ms", thud.firstPulseMs in 30..40)
        assertTrue("Pulse 2 (${thud.secondPulseMs}ms) must be 30-40ms", thud.secondPulseMs in 30..40)

        // Staying saturated at +45° or trembling at +44° must NOT repeat buzz
        assertNull(engine.updateSteering(45.0f, 135.0f, 45f, 2f, true, 300L))
        assertNull(engine.updateSteering(44.2f, 132.0f, 45f, 2f, true, 360L))

        // Releasing back inside hysteresis (< 41°) then hitting lock again re-arms cleanly
        engine.updateSteering(35.0f, 95.0f, 45f, 2f, true, 420L)
        val secondLock = engine.updateSteering(45.0f, 135.0f, 45f, 2f, true, 480L)
        assertTrue(secondLock is HapticEffect.SteeringLockDoubleThud)
    }

    @Test
    fun testPedalProgressivePulsesMaxBumpAndZeroReleaseSilence() {
        val engine = HapticEngine(HapticSettings(enabled = true))

        // Light touch near 15%
        val lowPulse = engine.updatePedal(HapticPedalId.ACCELERATOR, 0.16f, isTouching = true, timestampMs = 100L)
        assertTrue(lowPulse is HapticEffect.PedalProgressivePulse)
        val lowDuration = (lowPulse as HapticEffect.PedalProgressivePulse).durationMs
        assertTrue("Low pedal duration ($lowDuration) must be in 5-18ms", lowDuration in 5..18)

        // Deeper throttle near 80% scales upward progressively within 5-18ms
        val highPulse = engine.updatePedal(HapticPedalId.ACCELERATOR, 0.80f, isTouching = true, timestampMs = 180L)
        assertTrue(highPulse is HapticEffect.PedalProgressivePulse)
        val highDuration = (highPulse as HapticEffect.PedalProgressivePulse).durationMs
        assertTrue("High pedal duration ($highDuration) must be in 5-18ms", highDuration in 5..18)
        assertTrue("Deep travel pulse should feel stronger than light touch", highDuration > lowDuration)

        // Reaching 100% triggers distinct PedalMaxLockBump
        val fullBump = engine.updatePedal(HapticPedalId.ACCELERATOR, 1.0f, isTouching = true, timestampMs = 250L)
        assertTrue(fullBump is HapticEffect.PedalMaxLockBump)
        // Holding at 100% does not repeat
        assertNull(engine.updatePedal(HapticPedalId.ACCELERATOR, 1.0f, isTouching = true, timestampMs = 300L))

        // Independent Brake pedal works simultaneously without interfering with Gas state
        val brakeFull = engine.updatePedal(HapticPedalId.BRAKE, 1.0f, isTouching = true, timestampMs = 310L)
        assertTrue(brakeFull is HapticEffect.PedalMaxLockBump)
        assertEquals(HapticPedalId.BRAKE, (brakeFull as HapticEffect.PedalMaxLockBump).pedalId)

        // Lifting finger off pedal resets cleanly without spring-back buzz
        assertNull(engine.updatePedal(HapticPedalId.ACCELERATOR, 0.0f, isTouching = false, timestampMs = 360L))
    }

    @Test
    fun testMechanicalClunksAndTactileClicksRespectRangesAndDisableFlag() {
        val engine = HapticEngine(HapticSettings(enabled = true))

        // PRND & E-Brake mechanical clunks (25-35ms)
        val gearClunk = engine.onMechanicalControl(MechanicalControlType.GEAR_SHIFT, changed = true)
        assertTrue(gearClunk is HapticEffect.MechanicalClunk)
        assertTrue((gearClunk as HapticEffect.MechanicalClunk).durationMs in 25..35)

        // Re-tapping active gear skips redundant clunk
        assertNull(engine.onMechanicalControl(MechanicalControlType.GEAR_SHIFT, changed = false))

        val eBrakeClunk = engine.onMechanicalControl(MechanicalControlType.E_BRAKE)
        assertTrue(eBrakeClunk is HapticEffect.MechanicalClunk)
        assertTrue((eBrakeClunk as HapticEffect.MechanicalClunk).durationMs in 25..35)

        // Sharp tactile clicks (10-15ms) across switches & controls
        val controls = listOf(
            TactileControlType.DPAD,
            TactileControlType.HORN,
            TactileControlType.HEADLIGHTS,
            TactileControlType.CAMERA,
            TactileControlType.TURN_SIGNAL,
            TactileControlType.DIFF_LOCK,
            TactileControlType.PADDLE_SHIFT,
            TactileControlType.CALIBRATE
        )
        for (ctrl in controls) {
            val click = engine.onTactileControl(ctrl)
            assertTrue("Expected TactileClick for $ctrl", click is HapticEffect.TactileClick)
            val ms = (click as HapticEffect.TactileClick).durationMs
            assertTrue("$ctrl click ($ms ms) must stay in 10-15ms", ms in 10..15)
        }

        // Disabling master switch suppresses all haptics cleanly
        engine.settings = HapticSettings(enabled = false)
        assertNull(engine.onMechanicalControl(MechanicalControlType.E_BRAKE))
        assertNull(engine.onTactileControl(TactileControlType.HORN))
        assertNull(engine.updatePedal(HapticPedalId.BRAKE, 0.5f, isTouching = true, timestampMs = 100L))
    }
}

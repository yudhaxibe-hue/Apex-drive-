package com.apexdrive.core.haptics

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure Kotlin deterministic haptic cue planner (zero Android dependencies, JVM-testable).
 * Converts continuous universal controller telemetry and control transitions into DualSense-style cues
 * with hysteresis and rate-limiting so boundary tremor never causes continuous chatter.
 */
class HapticEngine(
    var settings: HapticSettings = HapticSettings()
) {
    companion object {
        const val MIN_STEERING_TICK_COOLDOWN_MS = 30L
        const val MIN_PEDAL_PULSE_COOLDOWN_MS = 28L
        const val PEDAL_STEP_INTERVAL = 0.125f
        const val PEDAL_BUCKET_HYSTERESIS = 0.025f
        const val PEDAL_MAX_ENGAGE_THRESHOLD = 0.985f
        const val PEDAL_MAX_REARM_THRESHOLD = 0.93f
        const val STEERING_LOCK_REARM_MARGIN_DEG = 4.0f
    }

    private enum class LockSide {
        NONE, LEFT, RIGHT
    }

    private data class PedalTrackState(
        var wasTouching: Boolean = false,
        var lastBucket: Int = 0,
        var hitMaxLock: Boolean = false,
        var lastPulseTimestampMs: Long = 0L
    )

    // Steering tracker state
    private var steeringInitialized = false
    private var currentTickBucket = 0
    private var lastTickTimestampMs = 0L
    private var activeLockSide = LockSide.NONE
    private var centerArmedSide = 0 // -1 = armed from left, +1 = armed from right, 0 = settled near center

    // Independent per-pedal trackers (supports simultaneous heel-toe / gas+brake)
    private val pedalStates = mutableMapOf(
        HapticPedalId.BRAKE to PedalTrackState(),
        HapticPedalId.ACCELERATOR to PedalTrackState()
    )

    fun reset() {
        steeringInitialized = false
        currentTickBucket = 0
        lastTickTimestampMs = 0L
        activeLockSide = LockSide.NONE
        centerArmedSide = 0
        pedalStates.values.forEach { state ->
            state.wasTouching = false
            state.lastBucket = 0
            state.hitMaxLock = false
            state.lastPulseTimestampMs = 0L
        }
    }

    fun resetSteeringTracking() {
        steeringInitialized = false
        currentTickBucket = 0
        lastTickTimestampMs = 0L
        activeLockSide = LockSide.NONE
        centerArmedSide = 0
    }

    /**
     * Evaluates live steering telemetry and emits at most one highest-priority cue per update:
     * 1. Firm double-pulse thud (32ms + 26ms + 38ms) when hitting ±maxAngleDegrees lock (±45° default)
     * 2. Faint 8ms center-notch tick when crossing 0° dead center
     * 3. Subtle 5-10ms micro-ticks every N° (10° default) of wheel turn
     */
    fun updateSteering(
        rawAngleDegrees: Float,
        visualWheelDegrees: Float,
        maxAngleDegrees: Float,
        deadZoneDegrees: Float,
        isCalibrated: Boolean,
        timestampMs: Long
    ): HapticEffect? {
        if (!settings.enabled || !isCalibrated) {
            if (!isCalibrated) {
                resetSteeringTracking()
            }
            return null
        }

        val stepDeg = settings.steeringTickIntervalDegrees.coerceIn(5.0f, 30.0f)
        val bucketHysteresis = stepDeg * 0.10f
        val safeMaxAngle = maxAngleDegrees.coerceAtLeast(10.0f)
        val rearmCenterMargin = max(deadZoneDegrees + 1.5f, 3.5f).coerceAtMost(safeMaxAngle * 0.45f)

        if (!steeringInitialized) {
            steeringInitialized = true
            currentTickBucket = computeInitialBucket(visualWheelDegrees, stepDeg)
            activeLockSide = when {
                rawAngleDegrees <= -(safeMaxAngle - 0.5f) -> LockSide.LEFT
                rawAngleDegrees >= (safeMaxAngle - 0.5f) -> LockSide.RIGHT
                else -> LockSide.NONE
            }
            centerArmedSide = when {
                rawAngleDegrees <= -rearmCenterMargin -> -1
                rawAngleDegrees >= rearmCenterMargin -> +1
                else -> 0
            }
            return null
        }

        var emittedEffect: HapticEffect? = null

        // 1. Check ±maxAngleDegrees Lock Limit Double-Pulse Thud (30-40ms pulses)
        val lockEngageThreshold = safeMaxAngle - 0.5f
        val lockRearmThreshold = (safeMaxAngle - STEERING_LOCK_REARM_MARGIN_DEG).coerceAtLeast(safeMaxAngle * 0.6f)

        if (rawAngleDegrees <= -lockEngageThreshold) {
            if (activeLockSide != LockSide.LEFT && settings.steeringLockThudEnabled) {
                activeLockSide = LockSide.LEFT
                emittedEffect = HapticEffect.SteeringLockDoubleThud(isLeftLock = true)
            } else {
                activeLockSide = LockSide.LEFT
            }
        } else if (rawAngleDegrees >= lockEngageThreshold) {
            if (activeLockSide != LockSide.RIGHT && settings.steeringLockThudEnabled) {
                activeLockSide = LockSide.RIGHT
                emittedEffect = HapticEffect.SteeringLockDoubleThud(isLeftLock = false)
            } else {
                activeLockSide = LockSide.RIGHT
            }
        } else {
            if (activeLockSide == LockSide.LEFT && rawAngleDegrees > -lockRearmThreshold) {
                activeLockSide = LockSide.NONE
            } else if (activeLockSide == LockSide.RIGHT && rawAngleDegrees < lockRearmThreshold) {
                activeLockSide = LockSide.NONE
            }
        }

        // Update tick bucket tracker continuously so suppressed ticks don't backlog
        val nextBucket = updateBucketWithHysteresis(currentTickBucket, visualWheelDegrees, stepDeg, bucketHysteresis)

        // 2. Check 0° Center Notch Crossing
        val crossedFromLeft = centerArmedSide == -1 && rawAngleDegrees >= -1.0f
        val crossedFromRight = centerArmedSide == +1 && rawAngleDegrees <= +1.0f
        if (crossedFromLeft || crossedFromRight) {
            centerArmedSide = 0
            if (emittedEffect == null && settings.steeringCenterNotchEnabled) {
                emittedEffect = HapticEffect.SteeringCenterNotch(durationMs = 8, amplitude = 120)
            }
        }

        // Rearm center-notch once steering departs well outside deadzone
        if (rawAngleDegrees <= -rearmCenterMargin) {
            centerArmedSide = -1
        } else if (rawAngleDegrees >= rearmCenterMargin) {
            centerArmedSide = +1
        }

        // 3. Regular Angle Micro-Ticks (5-10ms every stepDeg of wheel turn)
        if (nextBucket != currentTickBucket) {
            currentTickBucket = nextBucket
            // Avoid double-ticking right on bucket 0 when center notch handles 0°
            val isTransitionToCenterBucket = nextBucket == 0 && settings.steeringCenterNotchEnabled &&
                (crossedFromLeft || crossedFromRight || abs(rawAngleDegrees) < 2.5f)
            if (emittedEffect == null && !isTransitionToCenterBucket) {
                val elapsed = timestampMs - lastTickTimestampMs
                if (lastTickTimestampMs == 0L || elapsed >= MIN_STEERING_TICK_COOLDOWN_MS || elapsed < 0L) {
                    val lockProgress = (abs(rawAngleDegrees) / safeMaxAngle).coerceIn(0f, 1f)
                    val tickDuration = (6.0f + lockProgress * 3.0f).roundToInt().coerceIn(5, 10)
                    val tickAmplitude = (85.0f + lockProgress * 35.0f).roundToInt().coerceIn(75, 130)
                    lastTickTimestampMs = timestampMs
                    emittedEffect = HapticEffect.SteeringAngleTick(
                        angleDegrees = nextBucket * stepDeg,
                        durationMs = tickDuration,
                        amplitude = tickAmplitude
                    )
                }
            }
        } else if (emittedEffect != null &&
            (emittedEffect is HapticEffect.SteeringLockDoubleThud || emittedEffect is HapticEffect.SteeringCenterNotch)
        ) {
            lastTickTimestampMs = timestampMs
        }

        return emittedEffect
    }

    /**
     * Evaluates gas or brake pedal travel during active touch.
     * Releasing the pedal resets tracking silently (zero spring-back chatter).
     */
    fun updatePedal(
        pedalId: HapticPedalId,
        effectiveValue: Float,
        isTouching: Boolean,
        timestampMs: Long
    ): HapticEffect? {
        val state = pedalStates.getValue(pedalId)
        val clamped = effectiveValue.coerceIn(0.0f, 1.0f)

        if (!settings.enabled || !settings.pedalHapticsEnabled || !isTouching) {
            state.wasTouching = false
            state.lastBucket = 0
            state.hitMaxLock = false
            return null
        }

        val freshTouch = !state.wasTouching
        state.wasTouching = true

        // 1. Distinct bottom-out bump at 100% full throttle / full brake
        if (clamped >= PEDAL_MAX_ENGAGE_THRESHOLD) {
            if (!state.hitMaxLock) {
                state.hitMaxLock = true
                state.lastBucket = (1.0f / PEDAL_STEP_INTERVAL).roundToInt()
                state.lastPulseTimestampMs = timestampMs
                return HapticEffect.PedalMaxLockBump(pedalId = pedalId)
            }
            return null
        } else if (clamped < PEDAL_MAX_REARM_THRESHOLD) {
            state.hitMaxLock = false
        }

        // 2. Progressive travel pulses (5ms-18ms scaled by travel fraction)
        val bucket = computePedalBucketWithHysteresis(state.lastBucket, clamped)
        if (freshTouch && clamped < PEDAL_STEP_INTERVAL * 0.5f) {
            state.lastBucket = 0
            return null
        }

        if (bucket != state.lastBucket || (freshTouch && clamped >= 0.05f)) {
            state.lastBucket = bucket
            val elapsed = timestampMs - state.lastPulseTimestampMs
            if (freshTouch || state.lastPulseTimestampMs == 0L || elapsed >= MIN_PEDAL_PULSE_COOLDOWN_MS || elapsed < 0L) {
                state.lastPulseTimestampMs = timestampMs
                val durationMs = (5.0f + clamped * 13.0f).roundToInt().coerceIn(5, 18)
                val amplitude = (70.0f + clamped * 130.0f).roundToInt().coerceIn(65, 210)
                return HapticEffect.PedalProgressivePulse(
                    pedalId = pedalId,
                    travelFraction = clamped,
                    durationMs = durationMs,
                    amplitude = amplitude
                )
            }
        }
        return null
    }

    /**
     * Emits a crisp 25-35ms mechanical clunk for PRND Gear Shifter & E-Brake changes.
     */
    fun onMechanicalControl(
        control: MechanicalControlType,
        changed: Boolean = true
    ): HapticEffect? {
        if (!settings.enabled || !settings.controlsHapticsEnabled || !changed) return null
        return when (control) {
            MechanicalControlType.GEAR_SHIFT ->
                HapticEffect.MechanicalClunk(control = control, durationMs = 30, amplitude = 220)
            MechanicalControlType.E_BRAKE ->
                HapticEffect.MechanicalClunk(control = control, durationMs = 32, amplitude = 230)
            MechanicalControlType.BONNET_LATCH ->
                HapticEffect.MechanicalClunk(control = control, durationMs = 28, amplitude = 210)
        }
    }

    /**
     * Emits a sharp 10-15ms tactile click for buttons, D-pad, indicators, horn, lights, camera, and paddles.
     */
    fun onTactileControl(control: TactileControlType): HapticEffect? {
        if (!settings.enabled || !settings.controlsHapticsEnabled) return null
        return when (control) {
            TactileControlType.HORN ->
                HapticEffect.TactileClick(control = control, durationMs = 14, amplitude = 180)
            TactileControlType.PADDLE_SHIFT ->
                HapticEffect.TactileClick(control = control, durationMs = 13, amplitude = 175)
            TactileControlType.DPAD,
            TactileControlType.HEADLIGHTS,
            TactileControlType.CAMERA,
            TactileControlType.DIFF_LOCK,
            TactileControlType.TURN_SIGNAL,
            TactileControlType.CALIBRATE,
            TactileControlType.HAZARD,
            TactileControlType.ENGINE_START ->
                HapticEffect.TactileClick(control = control, durationMs = 12, amplitude = 160)
        }
    }

    private fun computeInitialBucket(angleDeg: Float, stepDeg: Float): Int {
        return (angleDeg / stepDeg).toInt()
    }

    private fun updateBucketWithHysteresis(
        current: Int,
        angleDeg: Float,
        stepDeg: Float,
        hysteresisDeg: Float
    ): Int {
        var bucket = current
        // Step upwards while strictly exceeding next boundary + hysteresis
        while (angleDeg >= (bucket + 1) * stepDeg + hysteresisDeg) {
            bucket += 1
        }
        // Step downwards while strictly below current lower boundary - hysteresis
        while (angleDeg <= (bucket - 1) * stepDeg - hysteresisDeg) {
            bucket -= 1
        }
        return bucket
    }

    private fun computePedalBucketWithHysteresis(current: Int, value: Float): Int {
        var bucket = current
        while (value >= (bucket + 1) * PEDAL_STEP_INTERVAL + PEDAL_BUCKET_HYSTERESIS && bucket < 7) {
            bucket += 1
        }
        while (bucket > 0 && value <= bucket * PEDAL_STEP_INTERVAL - PEDAL_BUCKET_HYSTERESIS) {
            bucket -= 1
        }
        return bucket
    }
}

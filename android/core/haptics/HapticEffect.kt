package com.apexdrive.core.haptics

enum class HapticPriority(val level: Int) {
    LOW(1),
    MEDIUM(2),
    HIGH(3)
}

enum class HapticPedalId {
    BRAKE,
    ACCELERATOR
}

enum class MechanicalControlType {
    GEAR_SHIFT,
    E_BRAKE,
    BONNET_LATCH
}

enum class TactileControlType {
    DPAD,
    HORN,
    HEADLIGHTS,
    CAMERA,
    DIFF_LOCK,
    TURN_SIGNAL,
    PADDLE_SHIFT,
    CALIBRATE,
    HAZARD,
    ENGINE_START
}

/**
 * Hardware-independent haptic cues modeling crisp PS5 DualSense-style tactile sensations.
 */
sealed class HapticEffect(
    val priority: HapticPriority,
    val totalDurationMs: Long
) {
    /**
     * Subtle low-latency micro-tick (5ms-10ms) triggered at regular wheel-angle intervals (default every 10°).
     */
    data class SteeringAngleTick(
        val angleDegrees: Float,
        val durationMs: Int = 7,
        val amplitude: Int = 95
    ) : HapticEffect(priority = HapticPriority.LOW, totalDurationMs = durationMs.toLong())

    /**
     * Faint 8ms center-notch detent tick triggered when crossing 0° (dead center).
     */
    data class SteeringCenterNotch(
        val durationMs: Int = 8,
        val amplitude: Int = 120
    ) : HapticEffect(priority = HapticPriority.MEDIUM, totalDurationMs = durationMs.toLong())

    /**
     * Firm double-pulse thud (each pulse 30ms-40ms) when hitting ±45° physical steering lock.
     */
    data class SteeringLockDoubleThud(
        val isLeftLock: Boolean,
        val firstPulseMs: Int = 32,
        val pauseMs: Int = 26,
        val secondPulseMs: Int = 38,
        val firstAmplitude: Int = 210,
        val secondAmplitude: Int = 255
    ) : HapticEffect(
        priority = HapticPriority.HIGH,
        totalDurationMs = (firstPulseMs + pauseMs + secondPulseMs).toLong()
    )

    /**
     * Progressive pedal vibration pulse (5ms-18ms) scaled continuously along gas/brake travel.
     */
    data class PedalProgressivePulse(
        val pedalId: HapticPedalId,
        val travelFraction: Float,
        val durationMs: Int,
        val amplitude: Int
    ) : HapticEffect(priority = HapticPriority.LOW, totalDurationMs = durationMs.toLong())

    /**
     * Distinct bottom-out bump triggered at 100% full throttle or full brake.
     */
    data class PedalMaxLockBump(
        val pedalId: HapticPedalId,
        val durationMs: Int = 22,
        val amplitude: Int = 235
    ) : HapticEffect(priority = HapticPriority.HIGH, totalDurationMs = durationMs.toLong())

    /**
     * Crisp mechanical clunk (25ms-35ms) for PRND Gear Shifter & E-Brake actuation.
     */
    data class MechanicalClunk(
        val control: MechanicalControlType,
        val durationMs: Int = 30,
        val amplitude: Int = 225
    ) : HapticEffect(priority = HapticPriority.HIGH, totalDurationMs = durationMs.toLong())

    /**
     * Sharp tactile click (10ms-15ms) for D-Pad, Horn, Lights, Camera, Turn Signals, Diff Locks, and Paddles.
     */
    data class TactileClick(
        val control: TactileControlType,
        val durationMs: Int = 12,
        val amplitude: Int = 160
    ) : HapticEffect(priority = HapticPriority.MEDIUM, totalDurationMs = durationMs.toLong())

    /**
     * Rapid ABS shudder vibration pulse when brake pressure exceeds 85%.
     */
    data class AbsBrakePulse(
        val durationMs: Int = 20,
        val amplitude: Int = 240
    ) : HapticEffect(priority = HapticPriority.HIGH, totalDurationMs = durationMs.toLong())
}

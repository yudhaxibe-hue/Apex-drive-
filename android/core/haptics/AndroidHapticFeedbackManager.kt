package com.apexdrive.core.haptics

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Clean abstraction allowing UI components & unit/preview tests to dispatch universal haptics
 * without hard dependencies on Android framework hardware classes.
 */
interface HapticFeedbackController {
    fun updateSettings(newSettings: HapticSettings)
    fun onSteeringUpdated(
        rawAngleDegrees: Float,
        visualWheelDegrees: Float,
        maxAngleDegrees: Float,
        deadZoneDegrees: Float,
        isCalibrated: Boolean
    )
    fun onPedalUpdated(pedalId: HapticPedalId, effectiveValue: Float, isTouching: Boolean)
    fun triggerMechanicalControl(control: MechanicalControlType, changed: Boolean = true)
    fun triggerTactileControl(control: TactileControlType)
    fun onTelemetryPulse(speedKmh: Float, rpm: Float, rpmMax: Float) {}
    fun resetOnCalibration()
    fun pauseAndCancel()
    fun release()
}

object NoOpHapticFeedbackController : HapticFeedbackController {
    override fun updateSettings(newSettings: HapticSettings) = Unit
    override fun onSteeringUpdated(
        rawAngleDegrees: Float,
        visualWheelDegrees: Float,
        maxAngleDegrees: Float,
        deadZoneDegrees: Float,
        isCalibrated: Boolean
    ) = Unit
    override fun onPedalUpdated(pedalId: HapticPedalId, effectiveValue: Float, isTouching: Boolean) = Unit
    override fun triggerMechanicalControl(control: MechanicalControlType, changed: Boolean) = Unit
    override fun triggerTactileControl(control: TactileControlType) = Unit
    override fun resetOnCalibration() = Unit
    override fun pauseAndCancel() = Unit
    override fun release() = Unit
}

/**
 * Non-blocking Android haptic actuator backed by a dedicated single-thread daemon executor.
 * Guarantees zero blocked frames on Compose UI and zero added latency to 50 Hz UdpSender telemetry.
 */
class AndroidHapticFeedbackManager(
    context: Context,
    initialSettings: HapticSettings = HapticSettings()
) : HapticFeedbackController {

    private val engine = HapticEngine(initialSettings)
    private val engineLock = Any()

    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ApexDrive-Haptics").apply {
            isDaemon = true
        }
    }

    private val vibrator: Vibrator? = resolveVibrator(context.applicationContext)
    private val hasHardwareVibrator: Boolean = vibrator?.hasVibrator() == true
    private val supportsAmplitudeControl: Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vibrator?.hasAmplitudeControl() == true
    } else {
        false
    }

    @Volatile
    private var activePriority: HapticPriority = HapticPriority.LOW
    @Volatile
    private var activeEffectUntilElapsedMs: Long = 0L
    @Volatile
    private var lastTelemetryPulseMs: Long = 0L

    override fun updateSettings(newSettings: HapticSettings) {
        synchronized(engineLock) {
            val wasEnabled = engine.settings.enabled
            engine.settings = newSettings
            if (wasEnabled && !newSettings.enabled) {
                engine.reset()
                cancelAsync()
            }
        }
    }

    override fun onSteeringUpdated(
        rawAngleDegrees: Float,
        visualWheelDegrees: Float,
        maxAngleDegrees: Float,
        deadZoneDegrees: Float,
        isCalibrated: Boolean
    ) {
        if (!hasHardwareVibrator) return
        val now = SystemClock.elapsedRealtime()
        val effect = synchronized(engineLock) {
            engine.updateSteering(
                rawAngleDegrees = rawAngleDegrees,
                visualWheelDegrees = visualWheelDegrees,
                maxAngleDegrees = maxAngleDegrees,
                deadZoneDegrees = deadZoneDegrees,
                isCalibrated = isCalibrated,
                timestampMs = now
            )
        }
        if (effect != null) {
            dispatchAsync(effect)
        }
    }

    override fun onPedalUpdated(pedalId: HapticPedalId, effectiveValue: Float, isTouching: Boolean) {
        if (!hasHardwareVibrator) return
        val now = SystemClock.elapsedRealtime()
        val effect = synchronized(engineLock) {
            engine.updatePedal(
                pedalId = pedalId,
                effectiveValue = effectiveValue,
                isTouching = isTouching,
                timestampMs = now
            )
        }
        if (effect != null) {
            dispatchAsync(effect)
        }
    }

    override fun triggerMechanicalControl(control: MechanicalControlType, changed: Boolean) {
        if (!hasHardwareVibrator) return
        val effect = synchronized(engineLock) {
            engine.onMechanicalControl(control = control, changed = changed)
        }
        if (effect != null) {
            dispatchAsync(effect)
        }
    }

    override fun triggerTactileControl(control: TactileControlType) {
        if (!hasHardwareVibrator) return
        val effect = synchronized(engineLock) {
            engine.onTactileControl(control = control)
        }
        if (effect != null) {
            dispatchAsync(effect)
        }
    }

    override fun resetOnCalibration() {
        synchronized(engineLock) {
            engine.resetSteeringTracking()
        }
    }

    override fun onTelemetryPulse(speedKmh: Float, rpm: Float, rpmMax: Float) {
        val (enabled, roadEnabled) = synchronized(engineLock) {
            engine.settings.enabled to engine.settings.roadRumbleHapticsEnabled
        }
        if (!enabled || !roadEnabled || !hasHardwareVibrator) return
        val now = SystemClock.elapsedRealtime()
        val redlineRatio = if (rpmMax > 100f) rpm / rpmMax else 0f
        val isRedline = redlineRatio >= 0.88f
        val isHighwayTexture = speedKmh >= 85f
        if (!isRedline && !isHighwayTexture) return
        val cooldownMs = if (isRedline) 120L else 260L
        if (now - lastTelemetryPulseMs < cooldownMs) return
        lastTelemetryPulseMs = now
        val amp = if (isRedline) 135 else 58
        dispatchAsync(HapticEffect.SteeringAngleTick(angleDegrees = speedKmh, durationMs = 7, amplitude = amp))
    }

    override fun pauseAndCancel() {
        synchronized(engineLock) {
            engine.reset()
        }
        cancelAsync()
    }

    override fun release() {
        pauseAndCancel()
        executor.shutdown()
    }

    private fun cancelAsync() {
        val vib = vibrator ?: return
        activeEffectUntilElapsedMs = 0L
        activePriority = HapticPriority.LOW
        if (!executor.isShutdown) {
            executor.execute {
                try {
                    vib.cancel()
                } catch (_: Throwable) {
                    // Fail safely if OS denies or service dies
                }
            }
        }
    }

    private fun dispatchAsync(effect: HapticEffect) {
        val vib = vibrator ?: return
        if (executor.isShutdown) return

        val intensity = synchronized(engineLock) {
            engine.settings.intensityFraction.coerceIn(0.20f, 1.0f)
        }

        executor.execute {
            try {
                val now = SystemClock.elapsedRealtime()
                // Do not let low-priority micro-ticks interrupt an active high-priority thud or mechanical clunk
                if (now < activeEffectUntilElapsedMs && effect.priority.level < activePriority.level) {
                    return@execute
                }

                val androidEffect = buildVibrationEffect(effect, intensity)
                vibrateWithAttributes(vib, androidEffect)
                activePriority = effect.priority
                activeEffectUntilElapsedMs = now + effect.totalDurationMs
            } catch (_: Throwable) {
                // Haptics must remain strictly non-blocking and non-fatal per Spec §4.4
            }
        }
    }

    private fun buildVibrationEffect(effect: HapticEffect, intensity: Float): VibrationEffect {
        return when (effect) {
            is HapticEffect.SteeringLockDoubleThud -> {
                val p1 = scaleDurationIfNoAmplitudeControl(effect.firstPulseMs, intensity, minMs = 26L)
                val p2 = scaleDurationIfNoAmplitudeControl(effect.secondPulseMs, intensity, minMs = 30L)
                val pause = effect.pauseMs.toLong()
                val timings = longArrayOf(0L, p1, pause, p2)
                if (supportsAmplitudeControl) {
                    val a1 = scaleAmplitude(effect.firstAmplitude, intensity)
                    val a2 = scaleAmplitude(effect.secondAmplitude, intensity)
                    VibrationEffect.createWaveform(timings, intArrayOf(0, a1, 0, a2), -1)
                } else {
                    VibrationEffect.createWaveform(timings, -1)
                }
            }
            is HapticEffect.SteeringAngleTick -> createOneShotScaled(effect.durationMs, effect.amplitude, intensity, minMs = 5L)
            is HapticEffect.SteeringCenterNotch -> createOneShotScaled(effect.durationMs, effect.amplitude, intensity, minMs = 6L)
            is HapticEffect.PedalProgressivePulse -> createOneShotScaled(effect.durationMs, effect.amplitude, intensity, minMs = 5L)
            is HapticEffect.PedalMaxLockBump -> createOneShotScaled(effect.durationMs, effect.amplitude, intensity, minMs = 16L)
            is HapticEffect.MechanicalClunk -> createOneShotScaled(effect.durationMs, effect.amplitude, intensity, minMs = 22L)
            is HapticEffect.TactileClick -> createOneShotScaled(effect.durationMs, effect.amplitude, intensity, minMs = 9L)
            is HapticEffect.AbsBrakePulse -> createOneShotScaled(effect.durationMs, effect.amplitude, intensity, minMs = 15L)
        }
    }

    private fun createOneShotScaled(
        baseDurationMs: Int,
        baseAmplitude: Int,
        intensity: Float,
        minMs: Long
    ): VibrationEffect {
        return if (supportsAmplitudeControl) {
            VibrationEffect.createOneShot(
                baseDurationMs.toLong().coerceAtLeast(1L),
                scaleAmplitude(baseAmplitude, intensity)
            )
        } else {
            val scaledMs = scaleDurationIfNoAmplitudeControl(baseDurationMs, intensity, minMs)
            VibrationEffect.createOneShot(scaledMs, VibrationEffect.DEFAULT_AMPLITUDE)
        }
    }

    private fun scaleAmplitude(baseAmplitude: Int, intensity: Float): Int {
        return (baseAmplitude * intensity).roundToInt().coerceIn(1, 255)
    }

    private fun scaleDurationIfNoAmplitudeControl(baseMs: Int, intensity: Float, minMs: Long): Long {
        val factor = 0.55f + 0.45f * intensity
        return (baseMs * factor).roundToLong().coerceIn(minMs, baseMs.toLong().coerceAtLeast(minMs))
    }

    @Suppress("DEPRECATION")
    private fun vibrateWithAttributes(vib: Vibrator, effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_TOUCH)
                .build()
            vib.vibrate(effect, attrs)
        } else {
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            vib.vibrate(effect, audioAttrs)
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }
}

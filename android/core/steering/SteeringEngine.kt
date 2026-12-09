package com.apexdrive.core.steering

import com.apexdrive.core.motion.Quaternion
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sign

data class ProcessedSteering(
    val normalizedSteering: Float,
    val rawSteering: Float,
    val rawAngleDegrees: Float,
    val visualWheelDegrees: Float,
    val unwrappedPhysicalDegrees: Float = rawAngleDegrees,
    val isDeadZoneActive: Boolean,
    val isCalibrationValid: Boolean
)

/**
 * Steering mathematical engine supporting:
 * 1. Continuous Swing-Twist phase-unwrapped gyroscope tilt (GYRO mode)
 * 2. ETS2_ADAPT non-linear rational curve (e.g. 20% handheld 180° turn -> 40% ETS2 lock)
 *    with optional highway speed stability blending from live ETS2 telemetry
 * 3. Direct Touch Wheel / Steer Button normalized input (mutually exclusive from GYRO)
 */
class SteeringEngine(
    var settings: SteeringSettings = SteeringSettings()
) {
    companion object {
        const val ANDROID_DEVICE_AXIS_Z: Float = -1.0f

        /**
         * Rational concave boost mapping normalized fraction x in [0, 1] such that
         * f(0) = 0, f(0.20) = adaptAt20Percent (default 0.40), f(1) = 1.
         */
        fun evaluateEts2Adapt(linearFrac: Float, adaptAt20Percent: Float = 0.40f): Float {
            val x = linearFrac.coerceIn(0f, 1f)
            val target20 = adaptAt20Percent.coerceIn(0.20f, 0.65f)
            if (target20 <= 0.2001f) return x
            val k = (target20 - 0.20f) / (0.20f * (1.0f - target20))
            return (((1.0f + k) * x) / (1.0f + k * x)).coerceIn(0f, 1f)
        }

        fun evaluateCurve(
            linearFrac: Float,
            settings: SteeringSettings,
            vehicleSpeedKmh: Float = 0f
        ): Float {
            val x = linearFrac.coerceIn(0f, 1f)
            val curved = when (settings.responseCurve) {
                ResponseCurveType.LINEAR -> x
                ResponseCurveType.PROGRESSIVE -> {
                    val expVal = settings.progressiveExponent.coerceIn(1.0f, 3.0f)
                    x.pow(expVal)
                }
                ResponseCurveType.ETS2_ADAPT -> {
                    val baseTarget = settings.adaptRatioAt20Percent.coerceIn(0.20f, 0.65f)
                    // At highway cruise (50..90 km/h), softly blend boost down slightly for lane stability
                    // while preserving strong response for city & parking turns (<40 km/h).
                    val effectiveTarget = if (settings.speedAdaptiveDamping && vehicleSpeedKmh > 40f) {
                        val speedFactor = ((vehicleSpeedKmh - 40f) / 60f).coerceIn(0f, 1f)
                        baseTarget - speedFactor * ((baseTarget - 0.26f).coerceAtLeast(0f))
                    } else {
                        baseTarget
                    }
                    evaluateEts2Adapt(x, effectiveTarget)
                }
            }
            return (curved * settings.sensitivity).coerceIn(0f, 1f)
        }
    }

    private val calibrationManager = CalibrationManager()
    private var smoothedSteering: Float = 0.0f
    private var lastTimestampMs: Long = 0L

    private var hasPreviousWrappedSample: Boolean = false
    private var previousWrappedDeg: Float = 0.0f
    private var continuousAngleDeg: Float = 0.0f

    val isCalibrated: Boolean
        get() = calibrationManager.isCalibrated

    fun calibrate(currentOrientation: Quaternion) {
        calibrationManager.calibrate(currentOrientation)
        resetFilterState()
    }

    fun resetCalibration() {
        calibrationManager.reset()
        resetFilterState()
    }

    private fun resetFilterState() {
        smoothedSteering = 0.0f
        lastTimestampMs = 0L
        hasPreviousWrappedSample = false
        previousWrappedDeg = 0.0f
        continuousAngleDeg = 0.0f
    }

    fun processOrientation(
        currentOrientation: Quaternion,
        timestampMs: Long = System.currentTimeMillis(),
        axisX: Float = 0.0f,
        axisY: Float = 0.0f,
        axisZ: Float = 1.0f,
        vehicleSpeedKmh: Float = 0.0f
    ): ProcessedSteering {
        if (!calibrationManager.isCalibrated) {
            return ProcessedSteering(
                normalizedSteering = 0.0f,
                rawSteering = 0.0f,
                rawAngleDegrees = 0.0f,
                visualWheelDegrees = 0.0f,
                unwrappedPhysicalDegrees = 0.0f,
                isDeadZoneActive = false,
                isCalibrationValid = false
            )
        }

        val qRel = calibrationManager.getRelativeOrientation(currentOrientation)
        val twistRadians = qRel.extractTwistAngleRadians(axisX, axisY, axisZ)
        val wrappedDeg = twistRadians * (180.0f / Math.PI.toFloat())

        if (!hasPreviousWrappedSample) {
            continuousAngleDeg = wrappedDeg
            previousWrappedDeg = wrappedDeg
            hasPreviousWrappedSample = true
        } else {
            var delta = wrappedDeg - previousWrappedDeg
            if (delta > 180.0f) {
                delta -= 360.0f
            } else if (delta < -180.0f) {
                delta += 360.0f
            }
            continuousAngleDeg = (continuousAngleDeg + delta).coerceIn(-540.0f, 540.0f)
            previousWrappedDeg = wrappedDeg
        }

        val signedUnwrappedDeg = if (settings.invertDirection) -continuousAngleDeg else continuousAngleDeg
        val maxAngle = if (settings.maxAngleDegrees > 1.0f) settings.maxAngleDegrees else 45.0f

        val clampedPhysicalAngle = signedUnwrappedDeg.coerceIn(-maxAngle, maxAngle)
        val absAngle = abs(clampedPhysicalAngle)
        val deadZoneAngle = settings.effectiveDeadZoneDegrees()

        val rawNormalized: Float
        val isDeadZone: Boolean

        if (absAngle <= deadZoneAngle) {
            rawNormalized = 0.0f
            isDeadZone = true
        } else {
            isDeadZone = false
            val span = (maxAngle - deadZoneAngle).coerceAtLeast(1.0f)
            val linearFrac = ((absAngle - deadZoneAngle) / span).coerceIn(0.0f, 1.0f)
            val curvedFrac = evaluateCurve(linearFrac, settings, vehicleSpeedKmh)
            rawNormalized = (sign(clampedPhysicalAngle) * curvedFrac).coerceIn(-1.0f, 1.0f)
        }

        if (settings.smoothingTimeConstantSeconds <= 0.001f || lastTimestampMs == 0L || timestampMs <= lastTimestampMs) {
            smoothedSteering = rawNormalized
        } else {
            val dtSeconds = ((timestampMs - lastTimestampMs).toFloat() / 1000.0f).coerceIn(0.001f, 0.5f)
            val tau = settings.smoothingTimeConstantSeconds.coerceAtLeast(0.001f)
            val alpha = (1.0f - exp(-dtSeconds / tau)).coerceIn(0.05f, 1.0f)
            smoothedSteering += alpha * (rawNormalized - smoothedSteering)
        }
        lastTimestampMs = timestampMs

        if (isDeadZone && (settings.smoothingTimeConstantSeconds <= 0.001f || abs(smoothedSteering) < 0.005f)) {
            smoothedSteering = 0.0f
        }

        val clampedOutput = smoothedSteering.coerceIn(-1.0f, 1.0f)
        val visualMax = if (settings.inputMode == SteeringInputMode.TOUCH_WHEEL) {
            settings.touchWheelMaxDegrees.coerceIn(180.0f, 540.0f)
        } else {
            settings.visualMaxWheelDegrees.coerceIn(45.0f, 540.0f)
        }
        val visualDeg = (clampedOutput * visualMax).coerceIn(-visualMax, visualMax)

        return ProcessedSteering(
            normalizedSteering = clampedOutput,
            rawSteering = rawNormalized,
            rawAngleDegrees = clampedPhysicalAngle,
            visualWheelDegrees = visualDeg,
            unwrappedPhysicalDegrees = signedUnwrappedDeg,
            isDeadZoneActive = isDeadZone,
            isCalibrationValid = true
        )
    }

    /**
     * Evaluates non-gyro input (Touch Wheel drag or Steer Buttons) through the exact same
     * ETS2 adaptive / linear / progressive response curve.
     */
    fun processManualInput(
        manualLinearSigned: Float,
        vehicleSpeedKmh: Float = 0.0f
    ): ProcessedSteering {
        val clamped = manualLinearSigned.coerceIn(-1.0f, 1.0f)
        val curved = if (abs(clamped) < 0.01f) {
            0.0f
        } else {
            (sign(clamped) * evaluateCurve(abs(clamped), settings, vehicleSpeedKmh)).coerceIn(-1.0f, 1.0f)
        }
        val visualMax = if (settings.inputMode == SteeringInputMode.TOUCH_WHEEL) {
            settings.touchWheelMaxDegrees.coerceIn(180.0f, 540.0f)
        } else {
            settings.visualMaxWheelDegrees.coerceIn(45.0f, 540.0f)
        }
        val maxAngle = settings.maxAngleDegrees.coerceAtLeast(10f)
        return ProcessedSteering(
            normalizedSteering = curved,
            rawSteering = curved,
            rawAngleDegrees = clamped * maxAngle,
            visualWheelDegrees = (curved * visualMax).coerceIn(-visualMax, visualMax),
            unwrappedPhysicalDegrees = clamped * maxAngle,
            isDeadZoneActive = abs(clamped) < 0.01f,
            isCalibrationValid = true
        )
    }
}

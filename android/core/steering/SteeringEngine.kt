package com.apexdrive.core.steering

import com.apexdrive.core.motion.Quaternion
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sign

data class ProcessedSteering(
    val normalizedSteering: Float,    // Smoothed & strictly clamped [-1.0f, +1.0f]
    val rawSteering: Float,           // Instantaneous curve output [-1.0f, +1.0f] before temporal smoothing
    val rawAngleDegrees: Float,       // Physical tilt angle clamped to [-maxAngleDegrees, +maxAngleDegrees]
    val visualWheelDegrees: Float,    // Smoothly mapped & locked visual wheel angle in [-visualMaxWheelDegrees, +visualMaxWheelDegrees]
    val unwrappedPhysicalDegrees: Float = rawAngleDegrees, // Continuous sensor twist before max-angle clamp
    val isDeadZoneActive: Boolean,
    val isCalibrationValid: Boolean
)

/**
 * Core mathematical engine that maps physical phone rotation to progressive game steering
 * with continuous phase unwrapping (preventing ±180° / 360° wraparound), comfortable physical
 * tilt limits (±45° default), center deadzone (±2° default), and visual wheel lock (±135° default).
 */
class SteeringEngine(
    var settings: SteeringSettings = SteeringSettings()
) {
    companion object {
        /**
         * Android SensorManager's +Z axis points OUT of the front glass screen toward the viewer.
         * By the right-hand rule, turning the wheel left (counter-clockwise as viewed on screen)
         * yields a positive rotation around +Z, whereas screen-clockwise (steer right = positive)
         * aligns with -Z (into the screen). Passing ANDROID_DEVICE_AXIS_Z makes left turns
         * produce negative degrees / [-1.0, 0) steering and right turns produce positive degrees / (0, +1.0].
         */
        const val ANDROID_DEVICE_AXIS_Z: Float = -1.0f
    }

    private val calibrationManager = CalibrationManager()
    private var smoothedSteering: Float = 0.0f
    private var lastTimestampMs: Long = 0L

    // Continuous phase tracking prevents sudden -180° <-> +180° flips if phone rotates past ±180°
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

    /**
     * Processes live sensor quaternion into normalized steering output [-1.0, 1.0]
     * and clamped visual wheel rotation [-visualMaxWheelDegrees, +visualMaxWheelDegrees].
     */
    fun processOrientation(
        currentOrientation: Quaternion,
        timestampMs: Long,
        axisX: Float = 0.0f,
        axisY: Float = 0.0f,
        axisZ: Float = 1.0f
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

        // 1. Compute relative orientation: q_rel = q0^-1 * q
        val qRel = calibrationManager.getRelativeOrientation(currentOrientation)

        // 2. Isolate shortest-arc wrapped twist in [-180°, +180°] via Swing-Twist decomposition
        val twistRadians = qRel.extractTwistAngleRadians(axisX, axisY, axisZ)
        val wrappedDeg = twistRadians * (180.0f / Math.PI.toFloat())

        // Unwrap continuously so over-rotation past ±180° stays saturated at max lock
        // instead of wrapping around or spinning the visual steering wheel 360°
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

        // 3. Physical Tilt Limit: clamp sensor angle to comfortable range [-maxAngle, +maxAngle] (e.g. ±45°)
        val clampedPhysicalAngle = signedUnwrappedDeg.coerceIn(-maxAngle, maxAngle)
        val absAngle = abs(clampedPhysicalAngle)
        val deadZoneAngle = settings.effectiveDeadZoneDegrees()

        // 4. Center Deadzone & Calibration Response Curve
        val rawNormalized: Float
        val isDeadZone: Boolean

        if (absAngle <= deadZoneAngle) {
            rawNormalized = 0.0f
            isDeadZone = true
        } else {
            isDeadZone = false
            val span = (maxAngle - deadZoneAngle).coerceAtLeast(1.0f)
            val linearFrac = ((absAngle - deadZoneAngle) / span).coerceIn(0.0f, 1.0f)

            val curvedFrac = when (settings.responseCurve) {
                ResponseCurveType.LINEAR -> linearFrac * settings.sensitivity
                ResponseCurveType.PROGRESSIVE -> {
                    val exp = settings.progressiveExponent.coerceIn(1.0f, 3.0f)
                    linearFrac.pow(exp) * settings.sensitivity
                }
            }

            rawNormalized = (sign(clampedPhysicalAngle) * curvedFrac).coerceIn(-1.0f, 1.0f)
        }

        // 5. Time-Aware Exponential Smoothing Filter
        if (settings.smoothingTimeConstantSeconds <= 0.001f || lastTimestampMs == 0L || timestampMs <= lastTimestampMs) {
            smoothedSteering = rawNormalized
        } else {
            val dtSeconds = ((timestampMs - lastTimestampMs).toFloat() / 1000.0f).coerceIn(0.001f, 0.5f)
            val tau = settings.smoothingTimeConstantSeconds.coerceAtLeast(0.001f)
            val alpha = (1.0f - exp(-dtSeconds / tau)).coerceIn(0.05f, 1.0f)
            smoothedSteering += alpha * (rawNormalized - smoothedSteering)
        }
        lastTimestampMs = timestampMs

        // Snap cleanly to zero inside deadzone so the vehicle tracks straight without micro-jitter
        if (isDeadZone && (settings.smoothingTimeConstantSeconds <= 0.001f || abs(smoothedSteering) < 0.005f)) {
            smoothedSteering = 0.0f
        }

        val clampedSteering = smoothedSteering.coerceIn(-1.0f, 1.0f)

        // 6. Visual Wheel Lock: smoothly map clamped game steering [-1.0, +1.0] onto [-visualMax, +visualMax] (e.g. ±135°)
        val maxVisualLock = settings.visualMaxWheelDegrees.coerceIn(30.0f, 270.0f)
        val visualWheelDeg = (clampedSteering * maxVisualLock).coerceIn(-maxVisualLock, maxVisualLock)

        return ProcessedSteering(
            normalizedSteering = clampedSteering,
            rawSteering = rawNormalized,
            rawAngleDegrees = clampedPhysicalAngle,
            visualWheelDegrees = visualWheelDeg,
            unwrappedPhysicalDegrees = signedUnwrappedDeg,
            isDeadZoneActive = isDeadZone,
            isCalibrationValid = true
        )
    }
}

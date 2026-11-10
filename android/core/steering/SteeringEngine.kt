package com.apexdrive.core.steering

import com.apexdrive.core.motion.Quaternion
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sign

data class ProcessedSteering(
    val normalizedSteering: Float,    // Smoothed & clamped [-1.0f, +1.0f]
    val rawSteering: Float,           // Instantaneous curve output [-1.0f, +1.0f] before temporal smoothing
    val rawAngleDegrees: Float,       // Measured twist angle in degrees
    val isDeadZoneActive: Boolean,
    val isCalibrationValid: Boolean
)

/**
 * Core mathematical engine that maps physical phone rotation to progressive game steering.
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

    val isCalibrated: Boolean
        get() = calibrationManager.isCalibrated

    fun calibrate(currentOrientation: Quaternion) {
        calibrationManager.calibrate(currentOrientation)
        smoothedSteering = 0.0f
        lastTimestampMs = 0L
    }

    fun resetCalibration() {
        calibrationManager.reset()
        smoothedSteering = 0.0f
        lastTimestampMs = 0L
    }

    /**
     * Processes live sensor quaternion into normalized steering output [-1.0, 1.0].
     * @param currentOrientation Live sensor orientation quaternion.
     * @param timestampMs Monotonic sample timestamp in milliseconds.
     * @param axisX, axisY, axisZ Unit vector for steering rotation (Default: Z-axis (0, 0, 1) in landscape).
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
                isDeadZoneActive = false,
                isCalibrationValid = false
            )
        }

        // 1. Compute relative orientation: q_rel = q0^-1 * q
        val qRel = calibrationManager.getRelativeOrientation(currentOrientation)

        // 2. Isolate twist rotation around steering axis via Swing-Twist decomposition
        val twistRadians = qRel.extractTwistAngleRadians(axisX, axisY, axisZ)
        var twistDegrees = twistRadians * (180.0f / Math.PI.toFloat())

        if (settings.invertDirection) {
            twistDegrees = -twistDegrees
        }

        val absAngle = abs(twistDegrees)
        val maxAngle = if (settings.maxAngleDegrees > 1.0f) settings.maxAngleDegrees else 40.0f
        val deadZoneAngle = maxAngle * settings.deadZoneFraction.coerceIn(0.0f, 0.4f)

        // 3. Dead Zone & Progressive Scaling
        val rawNormalized: Float
        val isDeadZone: Boolean

        if (absAngle <= deadZoneAngle) {
            rawNormalized = 0.0f
            isDeadZone = true
        } else {
            isDeadZone = false
            // Linear fraction beyond deadband: [0.0, 1.0]
            val linearFrac = ((absAngle - deadZoneAngle) / (maxAngle - deadZoneAngle)).coerceIn(0.0f, 1.0f)

            val curvedFrac = when (settings.responseCurve) {
                ResponseCurveType.LINEAR -> linearFrac * settings.sensitivity
                ResponseCurveType.PROGRESSIVE -> {
                    val exp = settings.progressiveExponent.coerceIn(1.0f, 3.0f)
                    linearFrac.pow(exp) * settings.sensitivity
                }
            }

            rawNormalized = sign(twistDegrees) * curvedFrac.coerceIn(0.0f, 1.0f)
        }

        // 4. Time-Aware Exponential Smoothing Filter:
        // S_t = S_t-1 + (1 - exp(-dt / tau)) * (S_raw - S_t-1)
        if (settings.smoothingTimeConstantSeconds <= 0.001f || lastTimestampMs == 0L || timestampMs <= lastTimestampMs) {
            smoothedSteering = rawNormalized
        } else {
            val dtSeconds = ((timestampMs - lastTimestampMs).toFloat() / 1000.0f).coerceIn(0.001f, 0.5f)
            val tau = settings.smoothingTimeConstantSeconds.coerceAtLeast(0.001f)
            val alpha = (1.0f - exp(-dtSeconds / tau)).coerceIn(0.05f, 1.0f)
            smoothedSteering += alpha * (rawNormalized - smoothedSteering)
        }
        lastTimestampMs = timestampMs

        // Snap to exact zero if well within deadzone or smoothing disabled
        if (isDeadZone && (settings.smoothingTimeConstantSeconds <= 0.001f || abs(smoothedSteering) < 0.005f)) {
            smoothedSteering = 0.0f
        }

        val clampedSteering = smoothedSteering.coerceIn(-1.0f, 1.0f)

        return ProcessedSteering(
            normalizedSteering = clampedSteering,
            rawSteering = rawNormalized,
            rawAngleDegrees = twistDegrees,
            isDeadZoneActive = isDeadZone,
            isCalibrationValid = true
        )
    }
}

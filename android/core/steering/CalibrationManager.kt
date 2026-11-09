package com.apexdrive.core.steering

import com.apexdrive.core.motion.Quaternion

/**
 * Manages neutral orientation calibration.
 * Preserves reference orientation q0 captured when user holds phone comfortably in landscape.
 */
class CalibrationManager {
    private var referenceOrientation: Quaternion? = null
    var isCalibrated: Boolean = false
        private set

    /**
     * Calibrates the given orientation as the neutral reference pose.
     * Can be invoked repeatedly at any comfortable angle without app restart.
     */
    fun calibrate(currentOrientation: Quaternion) {
        referenceOrientation = currentOrientation.normalized()
        isCalibrated = true
    }

    /**
     * Resets calibration to uncalibrated state.
     */
    fun reset() {
        referenceOrientation = null
        isCalibrated = false
    }

    /**
     * Computes the relative orientation q_relative = q0^-1 * q_current.
     * If uncalibrated, returns IDENTITY.
     */
    fun getRelativeOrientation(currentOrientation: Quaternion): Quaternion {
        val q0 = referenceOrientation ?: return Quaternion.IDENTITY
        // q_relative = q0.inverse() * q_current
        return (q0.inverse() * currentOrientation).normalized()
    }
}

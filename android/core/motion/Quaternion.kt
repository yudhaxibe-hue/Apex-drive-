package com.apexdrive.core.motion

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * High-performance, immutable Quaternion representation for 3D orientation tracking.
 * Convention: q = [w, x, y, z] where w is the scalar component.
 */
data class Quaternion(
    val w: Float = 1.0f,
    val x: Float = 0.0f,
    val y: Float = 0.0f,
    val z: Float = 0.0f
) {
    companion object {
        val IDENTITY = Quaternion(1.0f, 0.0f, 0.0f, 0.0f)

        fun fromAxisAngle(axisX: Float, axisY: Float, axisZ: Float, angleRadians: Float): Quaternion {
            val length = sqrt(axisX * axisX + axisY * axisY + axisZ * axisZ)
            if (length < 1e-6f) return IDENTITY
            val halfAngle = angleRadians * 0.5f
            val s = sin(halfAngle) / length
            return Quaternion(
                w = cos(halfAngle),
                x = axisX * s,
                y = axisY * s,
                z = axisZ * s
            ).normalized()
        }

        fun fromAndroidRotationVector(values: FloatArray): Quaternion {
            // Android rotation vector gives [x, y, z, (w)]
            val x = values[0]
            val y = values[1]
            val z = values[2]
            val w = if (values.size >= 4 && values[3] != 0f) {
                values[3]
            } else {
                val d = 1.0f - (x * x + y * y + z * z)
                if (d > 0.0f) sqrt(d) else 0.0f
            }
            return Quaternion(w, x, y, z).normalized()
        }
    }

    fun norm(): Float = sqrt(w * w + x * x + y * y + z * z)

    fun normalized(): Quaternion {
        val n = norm()
        if (n < 1e-7f) return IDENTITY
        val inv = 1.0f / n
        return Quaternion(w * inv, x * inv, y * inv, z * inv)
    }

    fun conjugate(): Quaternion = Quaternion(w, -x, -y, -z)

    fun inverse(): Quaternion {
        val n2 = w * w + x * x + y * y + z * z
        if (n2 < 1e-7f) return IDENTITY
        val inv = 1.0f / n2
        return Quaternion(w * inv, -x * inv, -y * inv, -z * inv)
    }

    operator fun times(q: Quaternion): Quaternion {
        return Quaternion(
            w = w * q.w - x * q.x - y * q.y - z * q.z,
            x = w * q.x + x * q.w + y * q.z - z * q.y,
            y = w * q.y - x * q.z + y * q.w + z * q.x,
            z = w * q.z + x * q.y - y * q.x + z * q.w
        )
    }

    /**
     * Swing-Twist decomposition:
     * Separates rotation q into q_swing * q_twist around the given unit axis (twistAxis).
     * Twist represents pure rotation around the steering axis.
     * Swing represents any unwanted out-of-plane tilting/pitching.
     */
    fun decomposeSwingTwist(
        axisX: Float = 0.0f,
        axisY: Float = 0.0f,
        axisZ: Float = 1.0f
    ): Pair<Quaternion, Quaternion> {
        // Dot product of imaginary vector [x, y, z] with target axis
        val dot = x * axisX + y * axisY + z * axisZ
        val pX = axisX * dot
        val pY = axisY * dot
        val pZ = axisZ * dot

        val twistLengthSq = pX * pX + pY * pY + pZ * pZ
        val qTwist = if (twistLengthSq < 1e-7f) {
            IDENTITY
        } else {
            Quaternion(w, pX, pY, pZ).normalized()
        }

        // q_swing = q * q_twist^-1
        val qSwing = (this * qTwist.inverse()).normalized()
        return Pair(qSwing, qTwist)
    }

    /**
     * Extracts signed twist angle in radians around the specified unit axis.
     * Canonicalizes quaternion hemisphere (w >= 0) so antipodal quaternions q and -q
     * always yield the shortest-arc angle in [-pi, +pi].
     */
    fun extractTwistAngleRadians(
        axisX: Float = 0.0f,
        axisY: Float = 0.0f,
        axisZ: Float = 1.0f
    ): Float {
        val signFlip = if (w < 0.0f) -1.0f else 1.0f
        val canonicalW = w * signFlip
        val dot = (x * axisX + y * axisY + z * axisZ) * signFlip
        return 2.0f * atan2(dot, canonicalW)
    }
}

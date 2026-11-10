package com.apexdrive

import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.ResponseCurveType
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class MotionEngineTest {

    @Test
    fun testQuaternionNormAndInverse() {
        val q = Quaternion.IDENTITY
        assertEquals(1.0f, q.norm(), 0.0001f)
        val qInv = q.inverse()
        assertEquals(1.0f, qInv.w, 0.0001f)
    }

    @Test
    fun testSwingTwistDecompositionIsolatesSteeringTwist() {
        val pitch30 = Quaternion.fromAxisAngle(1.0f, 0.0f, 0.0f, (30.0 * Math.PI / 180.0).toFloat())
        val twist20 = Quaternion.fromAxisAngle(0.0f, 0.0f, 1.0f, (20.0 * Math.PI / 180.0).toFloat())
        val combined = pitch30 * twist20

        val (swing, twist) = combined.decomposeSwingTwist(0.0f, 0.0f, 1.0f)
        val twistDeg = twist.extractTwistAngleRadians(0.0f, 0.0f, 1.0f) * (180.0f / Math.PI.toFloat())
        val swingTwistDeg = swing.extractTwistAngleRadians(0.0f, 0.0f, 1.0f) * (180.0f / Math.PI.toFloat())

        assertEquals(20.0f, twistDeg, 0.5f)
        assertEquals(0.0f, swingTwistDeg, 0.1f)
    }

    @Test
    fun testRelativeCalibrationAndDeadZone() {
        val engine = SteeringEngine()
        val arbitraryPose = Quaternion.fromAxisAngle(0.7071f, 0.7071f, 0.0f, (Math.PI / 4.0).toFloat())

        engine.calibrate(arbitraryPose)
        assertTrue(engine.isCalibrated)

        // Center output at calibrated pose must be 0.0
        val center = engine.processOrientation(arbitraryPose, 1000L)
        assertEquals(0.0f, center.normalizedSteering, 0.0001f)
        assertTrue(center.isDeadZoneActive)
    }

    @Test
    fun testProgressiveCurveProgression() {
        val engine = SteeringEngine(
            SteeringSettings(
                maxAngleDegrees = 40.0f,
                deadZoneFraction = 0.05f,
                responseCurve = ResponseCurveType.PROGRESSIVE,
                progressiveExponent = 2.0f,
                smoothingTimeConstantSeconds = 0.0f // direct feedthrough
            )
        )
        val neutral = Quaternion.IDENTITY
        engine.calibrate(neutral)

        // Rotate Left by 25 deg:
        // Angle = 25 deg. Deadband = 2 deg. Fraction = 23 / 38 = 0.6053.
        // Progressive quadratic = 0.6053^2 = 0.3664.
        val qLeft25 = Quaternion.fromAxisAngle(0.0f, 0.0f, 1.0f, (-25.0 * Math.PI / 180.0).toFloat())
        val res = engine.processOrientation(qLeft25, 1020L)

        assertEquals(-0.3664f, res.rawSteering, 0.03f)
    }

    @Test
    fun testUncalibratedNeutralSafety() {
        val engine = SteeringEngine()
        val qLeft40 = Quaternion.fromAxisAngle(0.0f, 0.0f, 1.0f, (-40.0 * Math.PI / 180.0).toFloat())
        val res = engine.processOrientation(qLeft40, 1000L)

        assertEquals(0.0f, res.normalizedSteering, 0.0001f)
        assertTrue(!res.isCalibrationValid)
    }

    @Test
    fun testAndroidSensorCCWLeftAndCWRightPolarity() {
        // Android TYPE_GAME_ROTATION_VECTOR has +Z pointing out of the screen toward user:
        // Turning the physical phone LEFT (counter-clockwise) yields +angle around (0,0,+1),
        // which MUST produce negative rawAngleDegrees (Compose CCW wheel rotation) & negative steering.
        val engine = SteeringEngine(
            SteeringSettings(smoothingTimeConstantSeconds = 0.0f)
        )
        engine.calibrate(Quaternion.IDENTITY)

        val physicalTurnLeft25Deg = Quaternion.fromAxisAngle(0.0f, 0.0f, 1.0f, (25.0 * Math.PI / 180.0).toFloat())
        val leftResult = engine.processOrientation(
            physicalTurnLeft25Deg,
            1020L,
            axisZ = SteeringEngine.ANDROID_DEVICE_AXIS_Z
        )
        assertEquals(-25.0f, leftResult.rawAngleDegrees, 0.2f)
        assertTrue("Turning phone left must produce negative steering", leftResult.normalizedSteering < 0.0f)

        val physicalTurnRight25Deg = Quaternion.fromAxisAngle(0.0f, 0.0f, 1.0f, (-25.0 * Math.PI / 180.0).toFloat())
        val rightResult = engine.processOrientation(
            physicalTurnRight25Deg,
            1040L,
            axisZ = SteeringEngine.ANDROID_DEVICE_AXIS_Z
        )
        assertEquals(25.0f, rightResult.rawAngleDegrees, 0.2f)
        assertTrue("Turning phone right must produce positive steering", rightResult.normalizedSteering > 0.0f)

        // Verify antipodal double-cover (-q) produces the identical shortest-arc angle (+25 deg, not -335 deg)
        val antipodalRight = Quaternion(
            w = -physicalTurnRight25Deg.w,
            x = -physicalTurnRight25Deg.x,
            y = -physicalTurnRight25Deg.y,
            z = -physicalTurnRight25Deg.z
        )
        val antipodalResult = engine.processOrientation(
            antipodalRight,
            1060L,
            axisZ = SteeringEngine.ANDROID_DEVICE_AXIS_Z
        )
        assertEquals(25.0f, antipodalResult.rawAngleDegrees, 0.2f)
    }

    @Test
    fun testPhysical45DegLockVisual135DegLockAndAntiWraparoundOver180Deg() {
        val engine = SteeringEngine(
            SteeringSettings(
                maxAngleDegrees = 45.0f,
                visualMaxWheelDegrees = 135.0f,
                deadZoneDegrees = 2.0f,
                responseCurve = ResponseCurveType.LINEAR,
                smoothingTimeConstantSeconds = 0.0f
            )
        )
        engine.calibrate(Quaternion.IDENTITY)

        // 1. Level phone hold within ±2° deadzone -> exact 0.0 game output & 0.0° visual wheel
        val slightJitterLeft = Quaternion.fromAxisAngle(0f, 0f, 1f, (1.5f * Math.PI / 180.0).toFloat())
        val deadzoneRes = engine.processOrientation(slightJitterLeft, 1010L, axisZ = SteeringEngine.ANDROID_DEVICE_AXIS_Z)
        assertTrue(deadzoneRes.isDeadZoneActive)
        assertEquals(0.0f, deadzoneRes.normalizedSteering, 0.0001f)
        assertEquals(0.0f, deadzoneRes.visualWheelDegrees, 0.0001f)

        // 2. Comfortable ±45° boundary hits exact ±1.0 game steering and ±135° visual wheel lock
        val fullLeft45 = Quaternion.fromAxisAngle(0f, 0f, 1f, (45.0 * Math.PI / 180.0).toFloat())
        val at45 = engine.processOrientation(fullLeft45, 1020L, axisZ = SteeringEngine.ANDROID_DEVICE_AXIS_Z)
        assertEquals(-45.0f, at45.rawAngleDegrees, 0.2f)
        assertEquals(-1.0f, at45.normalizedSteering, 0.001f)
        assertEquals(-135.0f, at45.visualWheelDegrees, 0.2f)

        // 3. Progressive over-rotation (-90°, -150°, -175°, then -195° past the ±180° quaternion boundary)
        // Must stay pinned at -45° / -1.0f / -135° instead of flipping to +1.0f right or spinning 360°!
        val overAngles = listOf(90.0, 150.0, 175.0, 195.0, 210.0)
        var t = 1040L
        for (deg in overAngles) {
            val qOver = Quaternion.fromAxisAngle(0f, 0f, 1f, (deg * Math.PI / 180.0).toFloat())
            val res = engine.processOrientation(qOver, t, axisZ = SteeringEngine.ANDROID_DEVICE_AXIS_Z)
            assertEquals(-45.0f, res.rawAngleDegrees, 0.2f)
            assertEquals(-1.0f, res.normalizedSteering, 0.001f)
            assertEquals(-135.0f, res.visualWheelDegrees, 0.2f)
            t += 20L
        }

        // 4. Unwinding back through 160° -> 90° -> 0° restores exact center cleanly
        for (deg in listOf(160.0, 90.0, 0.0)) {
            val qBack = Quaternion.fromAxisAngle(0f, 0f, 1f, (deg * Math.PI / 180.0).toFloat())
            val res = engine.processOrientation(qBack, t, axisZ = SteeringEngine.ANDROID_DEVICE_AXIS_Z)
            if (deg == 0.0) {
                assertEquals(0.0f, res.rawAngleDegrees, 0.2f)
                assertEquals(0.0f, res.normalizedSteering, 0.001f)
                assertEquals(0.0f, res.visualWheelDegrees, 0.2f)
            }
            t += 20L
        }
    }
}

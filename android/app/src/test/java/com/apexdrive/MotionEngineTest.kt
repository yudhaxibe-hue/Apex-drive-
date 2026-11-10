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
}

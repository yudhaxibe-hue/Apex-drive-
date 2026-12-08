package com.apexdrive

import com.apexdrive.core.haptics.HapticEngine
import com.apexdrive.core.haptics.HapticSettings
import com.apexdrive.core.model.ControllerState
import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.transport.PacketCodec
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import kotlin.math.sin

class ProtocolHardeningTest {

    @Test
    fun testPacketCodecSanitizesNonFiniteAndExtremeValuesSafely() {
        val dirtyState = ControllerState(
            sessionId = "stress",
            sequenceNumber = 42L,
            timestampMs = 123456L,
            steering = Float.NaN,
            rawAngleDegrees = Float.POSITIVE_INFINITY,
            accelerator = Float.NEGATIVE_INFINITY,
            brake = 4.2f,
            handbrake = false,
            calibrationValid = true,
            sensorValid = true,
            appActive = true
        )

        val encoded = PacketCodec.encodeStatePacket(
            sessionId = 99L,
            sequence = 42L,
            timestampMs = 123456L,
            controllerState = dirtyState
        )

        assertEquals(PacketCodec.PACKET_LENGTH, encoded.size)
        val bb = ByteBuffer.wrap(encoded).order(ByteOrder.BIG_ENDIAN)
        assertEquals(PacketCodec.MAGIC, bb.int)
        assertEquals(PacketCodec.PROTOCOL_VERSION, bb.get())
        assertEquals(PacketCodec.PACKET_TYPE_STATE, bb.get())
        bb.short // reserved
        assertEquals(99L, bb.long)
        assertEquals(42L, bb.long)
        assertEquals(123456L, bb.long)

        val wireSteer = bb.float
        val wireAngle = bb.float
        val wireAccel = bb.float
        val wireBrake = bb.float
        assertEquals(0.0f, wireSteer, 0.0001f)
        assertEquals(0.0f, wireAngle, 0.0001f)
        assertEquals(0.0f, wireAccel, 0.0001f)
        assertEquals(1.0f, wireBrake, 0.0001f)

        val crcExpected = CRC32().apply { update(encoded, 0, 52) }.value.toInt()
        assertEquals(crcExpected, ByteBuffer.wrap(encoded, 52, 4).order(ByteOrder.BIG_ENDIAN).int)
    }

    @Test
    fun testHighFrequency10kFrameSteeringAndHapticsStressStability() {
        val steering = SteeringEngine(SteeringSettings(maxAngleDegrees = 45.0f))
        val haptics = HapticEngine(HapticSettings())
        val baseQ = Quaternion.IDENTITY
        steering.calibrate(baseQ)

        var tickCount = 0
        var thudCount = 0

        for (step in 1..10_000) {
            // Smooth oscillating ±80° twist sweeping cleanly through deadzone and locks
            val angleDeg = (80.0 * sin(step * 0.025)).toFloat()
            val radHalf = (angleDeg * (Math.PI / 180.0) * 0.5)
            val q = Quaternion(
                w = kotlin.math.cos(radHalf).toFloat(),
                x = 0f,
                y = 0f,
                z = kotlin.math.sin(radHalf).toFloat()
            )
            val ts = step * 10L
            val out = steering.processOrientation(q, ts, axisZ = SteeringEngine.ANDROID_DEVICE_AXIS_Z)
            assertTrue("Normalized steering out of range at $step", out.normalizedSteering in -1.0f..1.0f)
            assertTrue("Raw angle exceeded ±45° clamp at $step", out.rawAngleDegrees in -45.0f..45.0f)
            assertTrue("Visual lock exceeded ±135° at $step", out.visualWheelDegrees in -135.0f..135.0f)

            val cue = haptics.updateSteering(
                rawAngleDegrees = out.rawAngleDegrees,
                visualWheelDegrees = out.visualWheelDegrees,
                maxAngleDegrees = 45.0f,
                deadZoneDegrees = 2.0f,
                isCalibrated = out.isCalibrationValid,
                timestampMs = ts
            )
            if (cue is com.apexdrive.core.haptics.HapticEffect.SteeringAngleTick) tickCount++
            if (cue is com.apexdrive.core.haptics.HapticEffect.SteeringLockDoubleThud) thudCount++
        }

        assertTrue("Expected crisp finite angle ticks across 10k samples, got $tickCount", tickCount > 20)
        assertTrue("Expected crisp bounded lock thuds across ~40 cycles, got $thudCount", thudCount in 20..120)
    }
}

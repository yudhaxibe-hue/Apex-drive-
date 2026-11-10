package com.apexdrive

import com.apexdrive.core.model.*
import com.apexdrive.core.transport.PacketCodec
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PacketCodecTest {

    @Test
    fun testEncodeIncludesPaddlesDiffLocksAndExclusiveTurnIndicators() {
        val secondary = ControllerStateMachine.reduce(
            SecondaryControlsState(),
            ControllerAction.ToggleLeftIndicator
        ).let {
            ControllerStateMachine.reduce(it, ControllerAction.ToggleRightIndicator)
        }.let {
            ControllerStateMachine.reduce(it, ControllerAction.PressPaddlePlus)
        }.let {
            ControllerStateMachine.reduce(it, ControllerAction.ToggleFrontDiffLock)
        }.let {
            ControllerStateMachine.reduce(it, ControllerAction.ToggleRearDiffLock)
        }

        val state = ControllerState(
            sessionId = "s",
            sequenceNumber = 7L,
            timestampMs = 1000L,
            steering = 0.5f,
            rawAngleDegrees = 22.5f,
            accelerator = 0.65f,
            brake = 0.10f,
            handbrake = secondary.eBrakeEngaged,
            calibrationValid = true,
            sensorValid = true,
            appActive = true
        )

        val packet = PacketCodec.encodeStatePacket(
            sessionId = 0x1122334455667788L,
            sequence = 7L,
            timestampMs = 123456L,
            controllerState = state,
            secondaryState = secondary
        )

        assertEquals(56, packet.size)
        val bb = ByteBuffer.wrap(packet).order(ByteOrder.BIG_ENDIAN)
        val flags = bb.get(48).toInt() and 0xFF
        val gear = bb.get(49).toInt() and 0xFF
        val aux = bb.get(51).toInt() and 0xFF

        // PaddlePlus shifted gear PARK -> REVERSE (1) and set flags bit 5 (0x20)
        assertEquals(1, gear)
        assertTrue((flags and 0x20) != 0)
        assertTrue((flags and 0x10) == 0)

        // Mutually exclusive: Right ON (0x08), Left MUST be OFF (0x04 == 0)
        assertTrue((aux and 0x08) != 0)
        assertTrue((aux and 0x04) == 0)

        // Diff locks encoded in bits 5 & 6 (0x20, 0x40)
        assertTrue((aux and 0x20) != 0)
        assertTrue((aux and 0x40) != 0)
    }
}

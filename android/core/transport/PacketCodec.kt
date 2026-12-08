package com.apexdrive.core.transport

import com.apexdrive.core.model.ControllerState
import com.apexdrive.core.model.DPadDirection
import com.apexdrive.core.model.GearPosition
import com.apexdrive.core.model.SecondaryControlsState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

object PacketCodec {
    const val MAGIC: Int = 0x41504558 // "APEX"
    const val PROTOCOL_VERSION: Byte = 1
    const val PACKET_TYPE_STATE: Byte = 0x01
    const val PACKET_TYPE_HEARTBEAT: Byte = 0x02
    const val PACKET_LENGTH: Int = 56

    fun encodeStatePacket(
        sessionId: Long,
        sequence: Long,
        timestampMs: Long,
        controllerState: ControllerState,
        secondaryState: SecondaryControlsState = SecondaryControlsState()
    ): ByteArray {
        val buffer = ByteBuffer.allocate(PACKET_LENGTH).order(ByteOrder.BIG_ENDIAN)

        buffer.putInt(MAGIC)
        buffer.put(PROTOCOL_VERSION)
        buffer.put(PACKET_TYPE_STATE)
        buffer.putShort(0.toShort()) // reserved

        buffer.putLong(sessionId)
        buffer.putLong(sequence)
        buffer.putLong(timestampMs)

        val safeSteer = if (controllerState.steering.isFinite()) controllerState.steering.coerceIn(-1.0f, 1.0f) else 0.0f
        val safeAngle = if (controllerState.rawAngleDegrees.isFinite()) controllerState.rawAngleDegrees.coerceIn(-360.0f, 360.0f) else 0.0f
        val safeAccel = if (controllerState.accelerator.isFinite()) controllerState.accelerator.coerceIn(0.0f, 1.0f) else 0.0f
        val safeBrake = if (controllerState.brake.isFinite()) controllerState.brake.coerceIn(0.0f, 1.0f) else 0.0f

        buffer.putFloat(safeSteer)
        buffer.putFloat(safeAngle)
        buffer.putFloat(safeAccel)
        buffer.putFloat(safeBrake)

        var flags: Int = 0
        if (controllerState.handbrake || secondaryState.eBrakeEngaged) flags = flags or 0x01
        if (controllerState.calibrationValid) flags = flags or 0x02
        if (controllerState.sensorValid) flags = flags or 0x04
        if (controllerState.appActive) flags = flags or 0x08
        if (secondaryState.paddleMinusActive) flags = flags or 0x10
        if (secondaryState.paddlePlusActive) flags = flags or 0x20
        buffer.put(flags.toByte())

        val gearByte = when (secondaryState.gear) {
            GearPosition.PARK -> 0.toByte()
            GearPosition.REVERSE -> 1.toByte()
            GearPosition.NEUTRAL -> 2.toByte()
            GearPosition.DRIVE -> 3.toByte()
        }
        buffer.put(gearByte)

        val dPadByte = when (secondaryState.dPadDirection) {
            DPadDirection.NONE -> 0.toByte()
            DPadDirection.UP -> 1.toByte()
            DPadDirection.DOWN -> 2.toByte()
            DPadDirection.LEFT -> 3.toByte()
            DPadDirection.RIGHT -> 4.toByte()
        }
        buffer.put(dPadByte)

        var aux: Int = 0
        if (secondaryState.headlightsOn || secondaryState.headlightMode > 0) aux = aux or 0x01
        if (secondaryState.cameraViewToggle) aux = aux or 0x02
        if (secondaryState.turnIndicatorLeft) aux = aux or 0x04
        if (secondaryState.turnIndicatorRight) aux = aux or 0x08
        if (secondaryState.hornActive) aux = aux or 0x10
        if (secondaryState.bonnetOpen || secondaryState.frontDiffLock) aux = aux or 0x20
        if (secondaryState.hazardActive || secondaryState.rearDiffLock) aux = aux or 0x40
        buffer.put(aux.toByte())

        // Calculate CRC32 over the first 52 bytes
        val crc = CRC32()
        crc.update(buffer.array(), 0, 52)
        buffer.putInt(crc.value.toInt())

        return buffer.array()
    }
}

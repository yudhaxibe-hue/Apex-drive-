package com.apexdrive.core.model

/**
 * Controller state model matching the shared protocol specification and Amendment 1.1.
 */
data class ControllerState(
    val protocolVersion: Int = 1,
    val sessionId: String,
    val sequenceNumber: Long,
    val timestampMs: Long,
    val steering: Float,           // [-1.0f, +1.0f]
    val rawAngleDegrees: Float,    // Physical angle in degrees
    val accelerator: Float,        // [0.0f, 1.0f] continuous analog pedal value
    val brake: Float,              // [0.0f, 1.0f] continuous analog pedal value
    val handbrake: Boolean,
    val calibrationValid: Boolean,
    val sensorValid: Boolean,
    val appActive: Boolean
) {
    companion object {
        fun neutral(sessionId: String = "", sequenceNumber: Long = 0L, timestampMs: Long = 0L): ControllerState {
            return ControllerState(
                sessionId = sessionId,
                sequenceNumber = sequenceNumber,
                timestampMs = timestampMs,
                steering = 0.0f,
                rawAngleDegrees = 0.0f,
                accelerator = 0.0f,
                brake = 0.0f,
                handbrake = false,
                calibrationValid = false,
                sensorValid = false,
                appActive = false
            )
        }
    }
}

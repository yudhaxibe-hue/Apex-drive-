package com.apexdrive.core.motion

/**
 * Inspection model describing available motion sensors on the host Android device (Honor 200).
 */
data class SensorCapabilities(
    val hasGameRotationVector: Boolean,
    val hasRotationVector: Boolean,
    val hasGyroscope: Boolean,
    val hasAccelerometer: Boolean,
    val preferredSensorType: Int,
    val maxSamplingRateHz: Int,
    val sensorVendor: String = "",
    val sensorName: String = ""
) {
    val isCapable: Boolean
        get() = hasGameRotationVector || hasRotationVector || (hasGyroscope && hasAccelerometer)

    val usesFusedHardwareSensor: Boolean
        get() = hasGameRotationVector || hasRotationVector

    companion object {
        const val SENSOR_TYPE_GAME_ROTATION_VECTOR = 15 // Sensor.TYPE_GAME_ROTATION_VECTOR
        const val SENSOR_TYPE_ROTATION_VECTOR = 11      // Sensor.TYPE_ROTATION_VECTOR
        const val SENSOR_TYPE_FUSION_FALLBACK = -1
    }
}

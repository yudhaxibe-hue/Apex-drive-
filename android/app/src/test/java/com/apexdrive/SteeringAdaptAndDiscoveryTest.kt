package com.apexdrive

import com.apexdrive.core.model.Ets2KeymapCatalog
import com.apexdrive.core.motion.Quaternion
import com.apexdrive.core.steering.ResponseCurveType
import com.apexdrive.core.steering.SimSteeringPresets
import com.apexdrive.core.steering.SteeringEngine
import com.apexdrive.core.steering.SteeringInputMode
import com.apexdrive.core.steering.SteeringSettings
import com.apexdrive.core.transport.HostDiscoveryClient
import com.apexdrive.core.ui.Ets2VectorIcons
import org.junit.Assert.*
import org.junit.Test

class SteeringAdaptAndDiscoveryTest {

    @Test
    fun testEts2Adapt180DegreeCurveMaps20PercentTo40Percent() {
        val engine = SteeringEngine(
            SteeringSettings(
                inputMode = SteeringInputMode.TOUCH_WHEEL,
                maxAngleDegrees = 90f, // 180 deg total lock
                deadZoneDegrees = 0f,
                sensitivity = 1.0f,
                responseCurve = ResponseCurveType.ETS2_ADAPT,
                adaptRatioAt20Percent = 0.40f,
                speedAdaptiveDamping = false,
                smoothingTimeConstantSeconds = 0.0001f
            )
        )
        val at20Right = engine.evaluateCurveValueForTest(0.20f)
        assertEquals(0.40f, at20Right, 0.005f)

        val at0 = engine.evaluateCurveValueForTest(0f)
        assertEquals(0f, at0, 0.001f)

        val atFull = engine.evaluateCurveValueForTest(1.0f)
        assertEquals(1.0f, atFull, 0.001f)

        // Strict monotonicity across 100 samples
        var prev = -0.001f
        for (i in 0..100) {
            val y = engine.evaluateCurveValueForTest(i / 100f)
            assertTrue("Non-monotonic at $i: $prev -> $y", y >= prev)
            prev = y
        }
    }

    @Test
    fun testProcessManualInputAndHighwayDamping() {
        val engine = SteeringEngine(
            SteeringSettings(
                inputMode = SteeringInputMode.TOUCH_WHEEL,
                maxAngleDegrees = 90f,
                responseCurve = ResponseCurveType.ETS2_ADAPT,
                adaptRatioAt20Percent = 0.40f,
                speedAdaptiveDamping = true,
                smoothingTimeConstantSeconds = 0.0001f
            )
        )
        engine.calibrate(Quaternion.IDENTITY)
        val parked = engine.processManualInput(0.20f, vehicleSpeedKmh = 0f)
        val engineHighway = SteeringEngine(engine.settings).apply { calibrate(Quaternion.IDENTITY) }
        val highway = engineHighway.processManualInput(0.20f, vehicleSpeedKmh = 90f)
        assertTrue("Expected stopped output (${parked.normalizedSteering}) > highway damped (${highway.normalizedSteering})", parked.normalizedSteering > highway.normalizedSteering)
        assertTrue(highway.normalizedSteering > 0.25f)
    }

    @Test
    fun testHostDiscoveryParsesWindowsAndMacUrisAndJson() {
        val winHost = HostDiscoveryClient.parsePairUri("apexdrive://pair?host=192.168.1.77&udp=53535&ws=53537&os=windows&name=TruckRig")!!
        assertEquals("192.168.1.77", winHost.bestIp)
        assertEquals("windows", winHost.platform)
        assertEquals(53535, winHost.udpPort)
        assertEquals(53537, winHost.telemetryPort)
        assertEquals("TruckRig", winHost.name)

        val macJson = """{"v":1,"type":"apex_host","name":"StudioMac","platform":"macos","ips":["192.168.1.88"],"bestIp":"192.168.1.88","udpPort":53535,"telemetryPort":53537,"appVersion":"2.0.0"}"""
        val macHost = HostDiscoveryClient.parseDiscoveryJson(macJson, "192.168.1.88")!!
        assertEquals("192.168.1.88", macHost.bestIp)
        assertEquals("macos", macHost.platform)
    }

    @Test
    fun testAll58Ets2ActionsHaveVectorIconsHoldMsAndZeroEmojis() {
        assertEquals(58, Ets2KeymapCatalog.actions.size)
        for (act in Ets2KeymapCatalog.actions) {
            assertTrue("${act.actionId} holdMs too short: ${act.holdMs}", act.holdMs >= 65L)
            assertNotNull(Ets2VectorIcons.iconFor(act.actionId))
            assertTrue("${act.actionId} label contains non-ASCII/emoji: ${act.label}", act.label.all { it.code < 128 })
        }
    }

    @Test
    fun testSimSteeringPresetsCoverTruckTrackAndRally() {
        assertEquals(4, SimSteeringPresets.all.size)
        val ets2 = SimSteeringPresets.all.first { it.id == "ets2_180" }.settings
        assertEquals(90f, ets2.maxAngleDegrees, 0.01f)
        assertEquals(ResponseCurveType.ETS2_ADAPT, ets2.responseCurve)
        assertEquals(0.40f, ets2.adaptRatioAt20Percent, 0.001f)
    }

    private fun SteeringEngine.evaluateCurveValueForTest(x: Float): Float =
        SteeringEngine.evaluateEts2Adapt(x, settings.adaptRatioAt20Percent)
}

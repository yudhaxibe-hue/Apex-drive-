package com.apexdrive

import com.apexdrive.core.model.*
import com.apexdrive.core.transport.DeltaTelemetryMerger
import com.apexdrive.core.transport.Ets2TelemetryClient
import org.junit.Assert.*
import org.junit.Test

class Ets2FeaturesTest {

    @Test
    fun testDeltaTelemetryMergerNormalizesSnapshotAndDeltaToSI() {
        val merger = DeltaTelemetryMerger()
        val s1 = merger.applyMessage(
            """{"v":1,"type":"telemetry","mode":"snapshot","seq":1,"ts":1000,"data":{"sdkActive":true,"speedMps":25.0,"airPressurePsi":116.0,"waterTempC":85.0,"gearLabel":"A10"}}""",
            wsConnected = true
        )
        assertNotNull(s1)
        assertTrue(s1!!.sdkActive)
        assertEquals(25.0f, s1.speedMps, 0.01f)
        assertEquals(358.15f, s1.waterTempK, 0.05f)
        assertTrue(s1.airPressureKpa > 790f)
        assertEquals("A10", s1.gearLabel)

        val s2 = merger.applyMessage(
            """{"v":1,"type":"telemetry","mode":"delta","seq":2,"ts":1033,"data":{"speedMps":27.5}}""",
            wsConnected = true
        )
        assertNotNull(s2)
        assertEquals(27.5f, s2!!.speedMps, 0.01f)
        assertEquals("A10", s2.gearLabel)
    }

    @Test
    fun testSiUnitConversionsAndNotAvailableFields() {
        assertEquals(90f, Ets2Units.convertSpeed(25f, SpeedUnit.KMH), 0.01f)
        assertEquals(55.923f, Ets2Units.convertSpeed(25f, SpeedUnit.MPH), 0.05f)
        assertEquals(212f, Ets2Units.convertTemp(373.15f, TempUnit.F), 0.01f)
        assertEquals(8.0f, Ets2Units.convertPressure(800f, PressureUnit.BAR), 0.01f)
        assertEquals("NOT AVAILABLE", Ets2Units.formatBinding("turboBoost", 100f, UnitPreferences()).first)
        assertEquals("NOT AVAILABLE", Ets2Units.formatBinding("cabinWindows", 50f, UnitPreferences()).first)
    }

    @Test
    fun testBuiltInTemplatesValidateAndMaliciousApexDashIsRejected() {
        for (tmpl in ApexDashTemplates.all) {
            val json = ApexDashValidator.toJson(tmpl)
            val res = ApexDashValidator.validateJson(json)
            assertTrue("Template ${tmpl.id} failed: ${res.errors}", res.ok)
        }
        assertEquals(24, ApexDashTemplates.fullCabButtonBox.pages.first().widgets.size)

        // Malicious: unauthorized actionId
        val badAction = """{"schemaVersion":1,"id":"x","name":"x","pages":[{"id":"p","name":"p","widgets":[{"id":"w1","type":"button-switch","x":0,"y":0,"w":80,"h":80,"config":{"actionId":"evil_os_key"}}]}]}"""
        assertFalse(ApexDashValidator.validateJson(badAction).ok)

        // Malicious: SVG script asset
        val svgAsset = """{"schemaVersion":1,"id":"x","name":"x","assets":{"a":"data:image/svg+xml;base64,AAAA"},"pages":[{"id":"p","name":"p","widgets":[]}]}"""
        assertFalse(ApexDashValidator.validateJson(svgAsset).ok)

        // Malicious: unknown widget type
        val unknownType = """{"schemaVersion":1,"id":"x","name":"x","pages":[{"id":"p","name":"p","widgets":[{"id":"w1","type":"script-runner","x":0,"y":0,"w":80,"h":80}]}]}"""
        assertFalse(ApexDashValidator.validateJson(unknownType).ok)
    }

    @Test
    fun testLayoutStoreUndoRedoAndGridSnap() {
        val store = ApexDashLayoutStore(null)
        val firstId = store.profile.pages.first().widgets.first().id
        store.moveOrResizeWidget(0, firstId, 23f, 39f)
        val moved = store.profile.pages.first().widgets.first()
        assertEquals(16f, moved.x, 0.01f)
        assertEquals(32f, moved.y, 0.01f)
        assertTrue(store.undo())
        assertTrue(store.redo())
    }

    @Test
    fun testButtonCrc32AndWsMaskFrame() {
        val crc = Ets2TelemetryClient.computeCrc32("1|btn|777|1|air_horn|press")
        assertTrue(crc > 0L)
        val frame = Ets2TelemetryClient.encodeClientWsFrame(0x1, "hello".toByteArray())
        assertEquals(0x81, frame[0].toInt() and 0xFF)
        assertEquals(0x80 or 5, frame[1].toInt() and 0xFF)
        assertEquals(2 + 4 + 5, frame.size)
    }
}

package com.fahrixz.fluxmotion.parser

import com.fahrixz.fluxmotion.model.LayerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlightMotionXmlParserTest {

    private val parser = AlightMotionXmlParser()

    @Test
    fun `parses valid Alight Motion XML with layers, canvas, duration, and keyframes`() {
        val sampleXml = """
            <?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
            <scene title="AM Velocity Edit" width="1080" height="1920" fps="60" totalTime="5500" bgcolor="#ff0b0914">
                <bookmark t="1200" />
                <shape id="1" label="Background Card" startTime="0" endTime="5500" s=".rect">
                    <transform>
                        <location value="540.0,960.0,0.0">
                            <kf t="0.0" v="540.0,1200.0,0.0" e="cubicBezier 0.4,0.0,0.2,1.0" />
                            <kf t="0.5" v="540.0,960.0,0.0" />
                        </location>
                        <scale value="1.0,1.0">
                            <kf t="0.0" v="0.8,0.8" e="linear" />
                        </scale>
                        <opacity value="1.0" />
                    </transform>
                    <effect id="com.alightcreative.effects.gaussianblur">
                        <property name="strength" type="float" value="0.25" />
                    </effect>
                </shape>
                <text id="2" label="Title Kinetic" startTime="500" endTime="4500" parent="1">
                    <transform>
                        <rotation value="0.0">
                            <kf t="0.2" v="15.0" e="cubicBezier 0.25,0.1,0.25,1.0" />
                        </rotation>
                    </transform>
                </text>
                <nullobj id="3" label="Camera Rig" startTime="0" endTime="5500" />
                <media id="4" label="Clip Utama" startTime="0" endTime="3000" hidden="true" mask="true" />
            </scene>
        """.trimIndent()

        val result = parser.parse(sampleXml.byteInputStream())
        assertTrue(result is XmlParseResult.Success)
        val project = (result as XmlParseResult.Success).project

        assertEquals("AM Velocity Edit", project.title)
        assertEquals("scene", project.rootTagName)
        assertNotNull(project.canvasSize)
        assertEquals(1080, project.canvasSize?.width)
        assertEquals(1920, project.canvasSize?.height)
        assertEquals("9:16", project.canvasSize?.aspectRatioLabel)
        assertEquals(60, project.fps)
        assertEquals(5500L, project.durationMs)
        assertFalse(project.isDurationDerived)
        assertEquals(4, project.layerCount)
        assertEquals(1, project.bookmarkCount)
        assertEquals(4, project.totalKeyframes)
        assertEquals(1, project.totalEffects)
        assertEquals(3, project.totalEasings)

        val shapeLayer = project.layers.first { it.id == "1" }
        assertEquals(LayerType.SHAPE, shapeLayer.type)
        assertTrue(shapeLayer.transform.hasPosition)
        assertTrue(shapeLayer.transform.hasScale)
        assertTrue(shapeLayer.transform.hasOpacity)
        assertEquals(3, shapeLayer.keyframeCount)
        assertEquals(1, shapeLayer.effectCount)

        val mediaLayer = project.layers.first { it.id == "4" }
        assertEquals(LayerType.MEDIA, mediaLayer.type)
        assertTrue(mediaLayer.isHidden)
        assertTrue(mediaLayer.isMask)
    }

    @Test
    fun `derives duration from layers when scene totalTime is omitted`() {
        val xmlNoDuration = """
            <scene>
                <text id="10" label="Subtitle" startTime="200" endTime="3250" />
            </scene>
        """.trimIndent()

        val result = parser.parse(xmlNoDuration.byteInputStream())
        assertTrue(result is XmlParseResult.Success)
        val success = result as XmlParseResult.Success
        assertNull(success.project.title)
        assertEquals(3250L, success.project.durationMs)
        assertTrue(success.project.isDurationDerived)
        assertNull(success.project.canvasSize)
        assertTrue(success.warnings.isNotEmpty())
    }

    @Test
    fun `returns clear error on malformed XML`() {
        val brokenXml = "<scene title=\"Broken\"><shape id=\"1\"></scene>"
        val result = parser.parse(brokenXml.byteInputStream())
        assertTrue(result is XmlParseResult.Error)
        val error = result as XmlParseResult.Error
        assertNotNull(error.lineNumber)
    }

    @Test
    fun `returns clear error on non-Alight-Motion XML`() {
        val unrelatedXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest package="com.example.other">
                <application />
            </manifest>
        """.trimIndent()

        val result = parser.parse(unrelatedXml.byteInputStream())
        assertTrue(result is XmlParseResult.Error)
        val error = result as XmlParseResult.Error
        assertTrue(error.reason.contains("bukan project Alight Motion", ignoreCase = true))
    }

    @Test
    fun `rejects empty file and ZIP archive binary`() {
        val emptyResult = parser.parse(ByteArray(0).inputStream())
        assertTrue(emptyResult is XmlParseResult.Error)

        val zipBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        val zipResult = parser.parse(zipBytes.inputStream())
        assertTrue(zipResult is XmlParseResult.Error)
    }

    @Test
    fun `rejects DOCTYPE XXE declarations`() {
        val xxeXml = """
            <?xml version="1.0"?>
            <!DOCTYPE scene [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <scene title="&xxe;" />
        """.trimIndent()

        val result = parser.parse(xxeXml.byteInputStream())
        assertTrue(result is XmlParseResult.Error)
    }
}

package com.fantrative.am2dpc.fns.parser

import com.fantrative.am2dpc.fns.model.EasingType
import com.fantrative.am2dpc.fns.model.LayerType
import com.fantrative.am2dpc.fns.model.MediaReferenceStatus
import com.fantrative.am2dpc.fns.model.MediaType
import com.fantrative.am2dpc.fns.model.ParseStatus
import com.fantrative.am2dpc.fns.model.TimeUnitSource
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
                <media id="4" label="Clip Utama" startTime="0" endTime="3000" hidden="true" mask="true" src="content://media/external/video/clip.mp4" />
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
    fun `parses complex Alight Motion XML matching sample project structure consistently`() {
        val sampleXml = buildComplexSampleXml()

        val first = parser.parseDetailed(sampleXml.byteInputStream())
        val second = parser.parseDetailed(sampleXml.byteInputStream())

        assertTrue(first is DetailedXmlParseResult.Success)
        assertTrue(second is DetailedXmlParseResult.Success)

        val timeline = (first as DetailedXmlParseResult.Success).timeline
        val timelineSecond = (second as DetailedXmlParseResult.Success).timeline

        assertEquals(timeline, timelineSecond)
        assertEquals("237 @rvennprst CC 5K", timeline.title)
        assertEquals(1080, timeline.canvasSize?.width)
        assertEquals(1920, timeline.canvasSize?.height)
        assertEquals(60, timeline.fps)
        assertEquals(9032L, timeline.durationMs)
        assertEquals(29, timeline.totalLayers)

        val counts = timeline.layerTypeCounts()
        assertEquals(5, counts[LayerType.MEDIA])
        assertEquals(1, counts[LayerType.AUDIO])
        assertEquals(22, counts[LayerType.SHAPE])
        assertEquals(1, counts[LayerType.NULL_OBJECT])
        assertEquals(ParseStatus.PARSED, timeline.parseStatus)

        assertEquals((0 until 29).toList(), timeline.layers.map { it.zOrder })

        val firstMedia = timeline.layers.first { it.type == LayerType.MEDIA }
        assertNotNull(firstMedia.mediaReference)
        assertEquals(MediaReferenceStatus.REFERENCED, firstMedia.mediaReference?.status)
        assertEquals(MediaType.VIDEO, firstMedia.mediaReference?.mediaType)
        assertEquals("clip_1.mp4", firstMedia.mediaReference?.fileName)

        val firstShape = timeline.layers.first { it.type == LayerType.SHAPE }
        assertEquals(540.0, firstShape.transform.position?.x ?: 0.0, 0.001)
        assertEquals(960.0, firstShape.transform.position?.y ?: 0.0, 0.001)
        assertEquals(1.0, firstShape.transform.scale?.x ?: 0.0, 0.001)
        assertEquals(15.0, firstShape.transform.rotationDegrees ?: 0.0, 0.001)
        assertEquals(0.85, firstShape.transform.opacity ?: 0.0, 0.001)
        assertTrue(firstShape.keyframes.any { it.easingType == EasingType.CUBIC_BEZIER && it.cubicBezier != null })
        assertTrue(firstShape.effects.isNotEmpty())
        assertEquals("Blur", firstShape.effects.first().category)
        assertTrue(firstShape.effects.first().parameters.any { it.name == "strength" && it.rawValue == "0.45" })
    }

    @Test
    fun `preserves unknown XML elements raw attributes and nested fragments without data loss`() {
        val xmlWithUnknowns = """
            <scene title="Unknown Preservation" width="1080" height="1920" fps="60" totalTime="3000" customSceneAttr="xyz">
                <futureSceneMeta version="9.2">
                    <metaNote>keep-me</metaNote>
                </futureSceneMeta>
                <shape id="1" label="Shape With Custom Tags" startTime="0" endTime="3000" blendExtra="glow">
                    <customRigNode mode="experimental">
                        <subParam key="alpha" val="0.5" />
                    </customRigNode>
                    <effect id="com.vendor.fx" shaderVersion="3">
                        <customCurve type="bezier">0.1,0.9</customCurve>
                    </effect>
                </shape>
            </scene>
        """.trimIndent()

        val result = parser.parseDetailed(xmlWithUnknowns.byteInputStream())
        assertTrue(result is DetailedXmlParseResult.Success)
        val timeline = (result as DetailedXmlParseResult.Success).timeline

        assertEquals(1, timeline.unknownElements.size)
        val sceneUnknown = timeline.unknownElements.first()
        assertEquals("futureSceneMeta", sceneUnknown.tagName)
        assertEquals("9.2", sceneUnknown.attributes["version"])
        assertEquals(1, sceneUnknown.children.size)
        assertEquals("keep-me", sceneUnknown.children.first().textContent)
        assertTrue(sceneUnknown.rawFragment.orEmpty().contains("<metaNote>keep-me</metaNote>"))

        val layer = timeline.layers.first()
        assertEquals("glow", layer.rawAttributes["blendExtra"])
        assertEquals(1, layer.unknownChildren.size)
        assertEquals("customRigNode", layer.unknownChildren.first().tagName)
        assertEquals("experimental", layer.unknownChildren.first().attributes["mode"])

        val effect = layer.effects.first()
        assertEquals("3", effect.rawAttributes["shaderVersion"])
        assertEquals(1, effect.unknownChildren.size)
        assertEquals("customCurve", effect.unknownChildren.first().tagName)
        assertEquals("0.1,0.9", effect.unknownChildren.first().textContent)

        assertTrue(timeline.totalUnknownNodes >= 5)
    }

    @Test
    fun `handles XML namespaces cleanly without losing scene or layer data`() {
        val namespacedXml = """
            <am:scene xmlns:am="https://alightmotion.example/ns" am:title="Namespaced Scene" am:width="1080" am:height="1920" am:fps="30" am:totalTime="4000">
                <am:shape am:id="1" am:label="NS Shape" am:startTime="0" am:endTime="4000">
                    <am:transform>
                        <am:location am:value="540,960" />
                    </am:transform>
                </am:shape>
            </am:scene>
        """.trimIndent()

        val result = parser.parseDetailed(namespacedXml.byteInputStream())
        assertTrue(result is DetailedXmlParseResult.Success)
        val timeline = (result as DetailedXmlParseResult.Success).timeline
        assertEquals("Namespaced Scene", timeline.title)
        assertEquals(1080, timeline.canvasSize?.width)
        assertEquals(1920, timeline.canvasSize?.height)
        assertEquals(30, timeline.fps)
        assertEquals(4000L, timeline.durationMs)
        assertEquals(1, timeline.totalLayers)
        assertEquals("NS Shape", timeline.layers.first().name)
    }

    @Test
    fun `preserves unknown effects and marks layer parsed with warnings`() {
        val xmlWithUnknownEffect = """
            <scene title="Unknown Effect Test" width="1080" height="1920" fps="60" totalTime="2000">
                <shape id="1" label="Custom FX Shape" startTime="0" endTime="2000">
                    <effect id="com.vendor.custom.hyperwarp">
                        <property name="intensity" type="float" value="0.88" />
                    </effect>
                </shape>
            </scene>
        """.trimIndent()

        val result = parser.parseDetailed(xmlWithUnknownEffect.byteInputStream())
        assertTrue(result is DetailedXmlParseResult.Success)
        val timeline = (result as DetailedXmlParseResult.Success).timeline
        assertEquals(ParseStatus.PARSED_WITH_WARNINGS, timeline.parseStatus)
        assertEquals(1, timeline.totalLayers)
        val layer = timeline.layers.first()
        assertEquals(ParseStatus.PARSED_WITH_WARNINGS, layer.parseStatus)
        assertEquals(1, layer.effects.size)
        assertFalse(layer.effects.first().isKnownEffect)
        assertEquals("0.88", layer.effects.first().parameters.first().rawValue)
        assertTrue(layer.warnings.any { it.contains("com.vendor.custom.hyperwarp") })
    }

    @Test
    fun `detects missing media references without crashing or dropping layer`() {
        val xmlMissingMedia = """
            <scene title="Missing Media" width="1080" height="1920" fps="30" totalTime="3000">
                <media id="10" label="Broken Video" startTime="0" endTime="3000" />
            </scene>
        """.trimIndent()

        val result = parser.parseDetailed(xmlMissingMedia.byteInputStream())
        assertTrue(result is DetailedXmlParseResult.Success)
        val timeline = (result as DetailedXmlParseResult.Success).timeline
        assertEquals(ParseStatus.PARSED_WITH_WARNINGS, timeline.parseStatus)
        val layer = timeline.layers.first()
        assertNotNull(layer.mediaReference)
        assertEquals(MediaReferenceStatus.MISSING, layer.mediaReference?.status)
        assertTrue(layer.warnings.any { it.contains("Referensi media hilang") })
    }

    @Test
    fun `handles layer without keyframes and layer with many keyframes`() {
        val manyKfs = (0..11).joinToString("\n") { idx ->
            val t = idx / 11.0
            val x = 100.0 + idx * 40.0
            """<kf t="$t" v="$x,960.0" e="cubicBezier 0.42,0.0,0.58,1.0" />"""
        }
        val xml = """
            <scene title="Keyframe Density Test" width="1080" height="1920" fps="60" totalTime="4000">
                <shape id="1" label="Static Shape" startTime="0" endTime="4000">
                    <transform>
                        <location value="540,960" />
                    </transform>
                </shape>
                <shape id="2" label="Animated Shape" startTime="1000" endTime="3000">
                    <transform>
                        <location value="100,960">
                            $manyKfs
                        </location>
                    </transform>
                </shape>
            </scene>
        """.trimIndent()

        val result = parser.parseDetailed(xml.byteInputStream())
        assertTrue(result is DetailedXmlParseResult.Success)
        val timeline = (result as DetailedXmlParseResult.Success).timeline
        val staticLayer = timeline.layers[0]
        val animatedLayer = timeline.layers[1]

        assertEquals(0, staticLayer.keyframeCount)
        assertEquals(540.0, staticLayer.transform.position?.x ?: 0.0, 0.001)

        assertEquals(12, animatedLayer.keyframeCount)
        assertEquals(TimeUnitSource.NORMALIZED_LAYER_PROGRESS, animatedLayer.keyframes.first().timeUnit)
        assertEquals(1000L, animatedLayer.keyframes.first().absoluteTimeMs)
        assertEquals(3000L, animatedLayer.keyframes.last().absoluteTimeMs)
        assertNotNull(animatedLayer.keyframes.first().cubicBezier)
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
    fun `returns unsupported result on non-Alight-Motion XML`() {
        val unrelatedXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest package="com.example.other">
                <application />
            </manifest>
        """.trimIndent()

        val detailed = parser.parseDetailed(unrelatedXml.byteInputStream())
        assertTrue(detailed is DetailedXmlParseResult.Unsupported)
        assertEquals("manifest", (detailed as DetailedXmlParseResult.Unsupported).rootTag)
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

    @Test
    fun `preserves embedScene document zOrder and isolates effect child properties from layer transform`() {
        val xml = """
            <scene title="Nested Precomp" width="1080" height="1920" fps="60" totalTime="3000">
                <embedScene id="e1" label="Precomp 1" startTime="0" endTime="3000">
                    <scene title="Inner Scene" width="1080" height="1920" fps="60" totalTime="3000">
                        <shape id="inner1" label="Inner Shape" startTime="0" endTime="1500">
                            <transform>
                                <scale value="2.0,2.0" />
                            </transform>
                            <effect id="com.alightcreative.effects.tiles">
                                <scale value="0.5" />
                            </effect>
                        </shape>
                    </scene>
                </embedScene>
                <shape id="outer1" label="Outer Shape" startTime="500" endTime="3000" />
            </scene>
        """.trimIndent()

        val result = parser.parseDetailed(xml.byteInputStream())
        assertTrue(result is DetailedXmlParseResult.Success)
        val timeline = (result as DetailedXmlParseResult.Success).timeline
        assertEquals(listOf("e1", "inner1", "outer1"), timeline.layers.map { it.layerId })
        assertEquals(listOf(0, 1, 2), timeline.layers.map { it.zOrder })

        val innerShape = timeline.layers[1]
        assertEquals(2.0, innerShape.transform.scale?.x ?: 0.0, 0.001)
        assertEquals("0.5", innerShape.effects.first().parameters.first().rawValue)
    }

    private fun buildComplexSampleXml(): String {
        val mediaLayers = (1..5).joinToString("\n") { i ->
            val start = (i - 1) * 1500
            val end = minOf(start + 2200, 9032)
            """
                <media id="m$i" label="Media Clip $i" startTime="$start" endTime="$end" src="content://media/external/video/clip_$i.mp4">
                    <transform>
                        <location value="540,960,0" />
                        <scale value="1.0,1.0" />
                    </transform>
                </media>
            """.trimIndent()
        }
        val audioLayer = """
            <audio id="a1" label="Main Beat" startTime="0" endTime="9032" src="content://media/external/audio/beat.mp3" />
        """.trimIndent()
        val shapeLayers = (1..22).joinToString("\n") { i ->
            val start = (i - 1) * 350
            val end = minOf(start + 1200, 9032)
            """
                <shape id="s$i" label="CC Shape $i" startTime="$start" endTime="$end" s=".rect" parent="n1">
                    <transform>
                        <location value="540.0,960.0,0.0">
                            <kf t="0.0" v="540.0,1080.0,0.0" e="cubicBezier 0.4,0.0,0.2,1.0" />
                            <kf t="1.0" v="540.0,960.0,0.0" />
                        </location>
                        <scale value="1.0,1.0" />
                        <rotation value="15.0" />
                        <opacity value="0.85" />
                    </transform>
                    <effect id="com.alightcreative.effects.gaussianblur">
                        <property name="strength" type="float" value="0.45" />
                    </effect>
                </shape>
            """.trimIndent()
        }
        val nullLayer = """
            <nullobj id="n1" label="Master Null" startTime="0" endTime="9032" />
        """.trimIndent()

        return """
<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<scene title="237 @rvennprst CC 5K" width="1080" height="1920" fps="60" totalTime="9032" bgcolor="#ff0b0914">
$mediaLayers
$audioLayer
$shapeLayers
$nullLayer
</scene>
""".trim()
    }
}

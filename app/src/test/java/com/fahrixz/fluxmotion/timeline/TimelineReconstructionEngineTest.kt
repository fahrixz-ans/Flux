package com.fahrixz.fluxmotion.timeline

import com.fahrixz.fluxmotion.model.ParseStatus
import com.fahrixz.fluxmotion.model.TimeUnitSource
import com.fahrixz.fluxmotion.parser.AlightMotionXmlParser
import com.fahrixz.fluxmotion.parser.DetailedXmlParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineReconstructionEngineTest {

    private val parser = AlightMotionXmlParser()

    @Test
    fun `detects overlapping layers and constructs tracks in XML z-order`() {
        val xml = """
            <scene title="Overlap Project" width="1080" height="1920" fps="30" totalTime="4000">
                <shape id="1" label="Layer A" startTime="0" endTime="2500" />
                <shape id="2" label="Layer B" startTime="1000" endTime="3500" />
                <audio id="3" label="Audio C" startTime="3600" endTime="4000" src="content://audio/track.mp3" />
            </scene>
        """.trimIndent()

        val result = parser.parseDetailed(xml.byteInputStream()) as DetailedXmlParseResult.Success
        val timeline = result.timeline

        assertEquals(3, timeline.tracks.size)
        assertEquals(1, timeline.overlaps.size)
        val overlap = timeline.overlaps.first()
        assertEquals(1000L, overlap.startMs)
        assertEquals(2500L, overlap.endMs)
        assertEquals(2, overlap.overlapCount)

        assertTrue(timeline.layers[0].overlappingLayerKeys.contains(timeline.layers[1].internalKey))
        assertTrue(timeline.layers[1].overlappingLayerKeys.contains(timeline.layers[0].internalKey))
        assertTrue(timeline.layers[2].overlappingLayerKeys.isEmpty())
    }

    @Test
    fun `handles duplicate layer IDs and invalid time values gracefully with warnings`() {
        val xml = """
            <scene title="Validation Edge Cases" width="1080" height="1920" fps="60" totalTime="5000">
                <shape id="dup1" label="First Dup" startTime="0" endTime="2000" />
                <shape id="dup1" label="Second Dup" startTime="bad_time" endTime="2500" />
                <shape id="3" label="Reversed Time" startTime="3000" endTime="1000" />
                <shape id="4" label="Missing Timing" />
            </scene>
        """.trimIndent()

        val result = parser.parseDetailed(xml.byteInputStream()) as DetailedXmlParseResult.Success
        val timeline = result.timeline

        assertEquals(4, timeline.totalLayers)
        assertEquals(ParseStatus.PARSED_WITH_WARNINGS, timeline.parseStatus)
        assertEquals(4, timeline.layers.map { it.internalKey }.distinct().size)
        assertTrue(timeline.warnings.any { it.contains("Duplicate layer ID") })
        assertTrue(timeline.warnings.any { it.contains("Nilai waktu tidak valid") })
        assertTrue(timeline.warnings.any { it.contains("lebih kecil dari startTime") })
        assertTrue(timeline.warnings.any { it.contains("Atribut layer tidak lengkap") })
    }

    @Test
    fun `converts seconds and frames units into consistent milliseconds while keeping raw values`() {
        val xml = """
            <scene title="Unit Conversion" width="1080" height="1920" fps="30" totalTime="4.5s">
                <shape id="1" label="Seconds Layer" startTime="0.5s" endTime="3.0s">
                    <transform>
                        <location value="0,0">
                            <kf t="1500ms" v="100,100" />
                        </location>
                    </transform>
                </shape>
                <shape id="2" label="Frames Layer" startTime="0f" endTime="60f" />
            </scene>
        """.trimIndent()

        val result = parser.parseDetailed(xml.byteInputStream()) as DetailedXmlParseResult.Success
        val timeline = result.timeline

        assertEquals(4500L, timeline.durationMs)
        assertEquals("4.5s", timeline.rawDuration)
        assertEquals(TimeUnitSource.SECONDS, timeline.durationTimeUnit)

        val secLayer = timeline.layers[0]
        assertEquals(500L, secLayer.startTimeMs)
        assertEquals(3000L, secLayer.endTimeMs)
        assertEquals(2500L, secLayer.durationMs)
        assertEquals("0.5s", secLayer.rawStartTime)
        assertEquals(1500L, secLayer.keyframes.first().absoluteTimeMs)

        val framesLayer = timeline.layers[1]
        assertEquals(0L, framesLayer.startTimeMs)
        assertEquals(2000L, framesLayer.endTimeMs)
    }
}

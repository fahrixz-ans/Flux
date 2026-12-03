package com.fantrative.am2dpc.fns.validator

import com.fantrative.am2dpc.fns.media.MediaAvailabilityStatus
import com.fantrative.am2dpc.fns.media.MediaItemState
import com.fantrative.am2dpc.fns.model.MediaType
import com.fantrative.am2dpc.fns.parser.AlightMotionXmlParser
import com.fantrative.am2dpc.fns.parser.DetailedXmlParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectValidatorTest {

    private val parser = AlightMotionXmlParser()
    private val validator = ProjectValidator()

    @Test
    fun `returns VALID when metadata timing keyframes and media are complete and accessible`() {
        val xml = """
            <scene title="Clean Project" width="1080" height="1920" fps="60" totalTime="3000">
                <media id="1" label="Clip 1" startTime="0" endTime="3000" src="content://media/clip1.mp4">
                    <transform>
                        <location value="540,960">
                            <kf t="0.0" v="540,1080" />
                            <kf t="1.0" v="540,960" />
                        </location>
                    </transform>
                </media>
            </scene>
        """.trimIndent()

        val timeline = (parser.parseDetailed(xml.byteInputStream()) as DetailedXmlParseResult.Success).timeline
        val mediaItems = listOf(
            MediaItemState(
                mediaKey = "ref:content://media/clip1.mp4",
                mediaId = "1",
                displayName = "clip1.mp4",
                originalFileName = "clip1.mp4",
                mediaType = MediaType.VIDEO,
                originalRef = "content://media/clip1.mp4",
                status = MediaAvailabilityStatus.FOUND,
                statusDetail = "Terverifikasi"
            )
        )

        val report = validator.validate(timeline, mediaItems)
        assertEquals(ProjectValidationStatus.VALID, report.status)
        assertEquals(0, report.errorCount)
        assertEquals(0, report.warningCount)
    }

    @Test
    fun `returns VALID_WITH_WARNINGS for unknown effects unsupported layer missing media and out-of-range keyframe`() {
        val xml = """
            <scene title="Warning Project" width="1080" height="1920" fps="60" totalTime="3000">
                <shape id="1" label="Unknown FX Layer" startTime="0" endTime="2000">
                    <transform>
                        <location value="540,960">
                            <kf t="3500ms" v="100,200" />
                        </location>
                    </transform>
                    <effect id="com.vendor.unknown.blur">
                        <property name="radius" value="12" />
                    </effect>
                </shape>
                <futurewidget id="2" label="Unsupported Tag" startTime="0" endTime="1500" />
            </scene>
        """.trimIndent()

        val timeline = (parser.parseDetailed(xml.byteInputStream()) as DetailedXmlParseResult.Success).timeline
        val missingMedia = listOf(
            MediaItemState(
                mediaKey = "ref:am://missing.jpg",
                mediaId = "m1",
                displayName = "missing.jpg",
                originalFileName = "missing.jpg",
                mediaType = MediaType.IMAGE,
                originalRef = "am://missing.jpg",
                status = MediaAvailabilityStatus.MISSING,
                statusDetail = "Tidak ditemukan"
            )
        )

        val report = validator.validate(timeline, missingMedia)
        assertEquals(ProjectValidationStatus.VALID_WITH_WARNINGS, report.status)
        assertEquals(0, report.errorCount)
        assertTrue(report.warnings.any { it.category == ValidationCategory.UNKNOWN_EFFECT })
        assertTrue(report.warnings.any { it.category == ValidationCategory.UNSUPPORTED_LAYER })
        assertTrue(report.warnings.any { it.category == ValidationCategory.KEYFRAME_OUT_OF_RANGE })
        assertTrue(report.warnings.any { it.category == ValidationCategory.MEDIA_MISSING })
    }

    @Test
    fun `returns INVALID for empty layers reversed timing or invalid media`() {
        val emptySceneXml = """<scene title="No Layers" width="1080" height="1920" fps="60" totalTime="1000" />"""
        val emptyTimeline = (parser.parseDetailed(emptySceneXml.byteInputStream()) as DetailedXmlParseResult.Success).timeline
        val emptyReport = validator.validate(emptyTimeline, emptyList())
        assertEquals(ProjectValidationStatus.INVALID, emptyReport.status)
        assertTrue(emptyReport.errors.any { it.category == ValidationCategory.XML_STRUCTURE })

        val badTimingXml = """
            <scene title="Bad Timing" width="1080" height="1920" fps="60" totalTime="3000">
                <shape id="1" label="Broken" startTime="2500" endTime="500" />
            </scene>
        """.trimIndent()
        val badTimingTimeline = (parser.parseDetailed(badTimingXml.byteInputStream()) as DetailedXmlParseResult.Success).timeline
        val invalidMedia = listOf(
            MediaItemState(
                mediaKey = "ref:content://bad/file",
                mediaId = "m_bad",
                displayName = "corrupt.mp4",
                originalFileName = "corrupt.mp4",
                mediaType = MediaType.VIDEO,
                originalRef = "content://bad/file",
                status = MediaAvailabilityStatus.INVALID_MEDIA,
                statusDetail = "File 0 byte"
            )
        )

        val badReport = validator.validate(badTimingTimeline, invalidMedia)
        assertEquals(ProjectValidationStatus.INVALID, badReport.status)
        assertTrue(badReport.errors.any { it.category == ValidationCategory.LAYER_TIMING })
        assertTrue(badReport.errors.any { it.category == ValidationCategory.MEDIA_INVALID_URI })
    }
}

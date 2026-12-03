package com.fantrative.am2dpc.fns.audio

import com.fantrative.am2dpc.fns.media.MediaAvailabilityStatus
import com.fantrative.am2dpc.fns.media.MediaItemState
import com.fantrative.am2dpc.fns.model.LayerType
import com.fantrative.am2dpc.fns.model.MediaReference
import com.fantrative.am2dpc.fns.model.MediaType
import com.fantrative.am2dpc.fns.model.ProjectTimeline
import com.fantrative.am2dpc.fns.model.TimelineLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioTimelineControllerTest {

    private fun sampleTimeline(durationMs: Long = 5000L): ProjectTimeline {
        val audioLayer = TimelineLayer(
            layerId = "a1",
            internalKey = "layer_a1",
            name = "BGM Track",
            type = LayerType.AUDIO,
            rawTypeTag = "audio",
            zOrder = 0,
            depth = 0,
            startTimeMs = 1000L,
            endTimeMs = 9000L,
            durationMs = 8000L,
            audioTrimOffsetMs = 500L,
            mediaReference = MediaReference(
                id = "m1",
                layerId = "a1",
                layerName = "BGM Track",
                mediaType = MediaType.AUDIO,
                sourceUriOrPath = "content://audio/bgm",
                fileName = "bgm.m4a"
            )
        )
        return ProjectTimeline(
            title = "Audio Test Project",
            rootTagName = "scene",
            durationMs = durationMs,
            fps = 30,
            layers = listOf(audioLayer)
        )
    }

    @Test
    fun `initial tracks clamp duration strictly inside project boundary`() {
        val timeline = sampleTimeline(durationMs = 5000L)
        val mediaItems = listOf(
            MediaItemState(
                mediaKey = "ref:content://audio/bgm",
                mediaId = "m1",
                displayName = "bgm.m4a",
                originalFileName = "bgm.m4a",
                mediaType = MediaType.AUDIO,
                originalRef = "content://audio/bgm",
                relinkedUri = "content://audio/bgm",
                durationMs = 12_000L,
                status = MediaAvailabilityStatus.RELINKED,
                statusDetail = "Audio siap digunakan.",
                layerKeys = listOf("layer_a1")
            )
        )

        val tracks = AudioTimelineController.buildInitialTracks(timeline, mediaItems)
        assertEquals(1, tracks.size)
        val track = tracks.first()
        assertEquals(1000L, track.startTimeMs)
        // Clamped so start (1000) + duration (4000) <= projectDuration (5000)
        assertEquals(4000L, track.durationMs)
        assertEquals(5000L, track.effectiveEndMs(5000L))
        assertTrue(track.isAccessible)
        assertTrue(track.isSourceLongerThanTimeline(5000L))
    }

    @Test
    fun `updating start time volume mute remove and activeSlicesAt stay synchronized`() {
        val projectDur = 4000L
        var tracks = AudioTimelineController.addTrack(
            emptyList(),
            AudioTrackItem(
                id = "t1",
                name = "Voiceover",
                sourceUri = "content://audio/vo",
                sourceDurationMs = 10_000L,
                startTimeMs = 500L,
                durationMs = 6000L,
                trimOffsetMs = 200L,
                volume = 0.8f,
                isAccessible = true
            ),
            projectDurationMs = projectDur
        )

        // Clamped to remaining duration (4000 - 500 = 3500)
        assertEquals(3500L, tracks.first().durationMs)

        // At 1500ms -> offset inside clip is 1000ms + trim 200ms = 1200ms
        val slicesAt1500 = AudioTimelineController.activeSlicesAt(tracks, 1500L, projectDur)
        assertEquals(1, slicesAt1500.size)
        assertEquals(1200L, slicesAt1500.first().sourcePositionMs)
        assertEquals(0.8f, slicesAt1500.first().gain, 0.001f)

        // Move start to 3000ms -> duration automatically clamped to 1000ms
        tracks = AudioTimelineController.updateStartTime(tracks, "t1", 3000L, projectDur)
        assertEquals(3000L, tracks.first().startTimeMs)
        assertEquals(1000L, tracks.first().durationMs)
        assertNull(tracks.first().sourcePositionAt(1500L, projectDur))

        // Mute silences active slice without deleting track
        tracks = AudioTimelineController.toggleMute(tracks, "t1")
        assertTrue(AudioTimelineController.activeSlicesAt(tracks, 3200L, projectDur).isEmpty())

        // Remove track deletes it cleanly
        tracks = AudioTimelineController.removeTrack(tracks, "t1")
        assertTrue(tracks.isEmpty())
    }
}

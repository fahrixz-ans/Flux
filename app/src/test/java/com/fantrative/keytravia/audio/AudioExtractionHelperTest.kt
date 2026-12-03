package com.fantrative.keytravia.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioExtractionHelperTest {

    @Test
    fun `sanitizeOutputFileName handles valid invalid and blank stems safely`() {
        assertEquals(
            "Clip_237_CC_audio.m4a",
            AudioExtractionHelper.sanitizeOutputFileName("Clip 237 @ CC.mp4")
        )
        assertEquals(
            "keytravia_extracted_audio.m4a",
            AudioExtractionHelper.sanitizeOutputFileName("   ///   ")
        )
        assertEquals(
            "existing_audio.m4a",
            AudioExtractionHelper.sanitizeOutputFileName("existing_audio.mov")
        )
    }

    @Test
    fun `selectBestAudioTrack prioritizes AAC then MP4-muxable then other audio and ignores video`() {
        val videoOnly = listOf(
            ExtractedTrackMeta(0, "video/avc", 0, 0, 5_000_000L)
        )
        assertNull(AudioExtractionHelper.selectBestAudioTrack(videoOnly))

        val mixed = listOf(
            ExtractedTrackMeta(0, "video/avc", 0, 0, 5_000_000L),
            ExtractedTrackMeta(1, "audio/mpeg", 44100, 2, 5_000_000L),
            ExtractedTrackMeta(2, "audio/mp4a-latm", 48000, 2, 5_000_000L)
        )
        val picked = AudioExtractionHelper.selectBestAudioTrack(mixed)
        assertEquals(2, picked?.trackIndex)
        assertTrue(AudioExtractionHelper.isDirectlyMuxableToMp4(picked?.mimeType))
        assertFalse(AudioExtractionHelper.isDirectlyMuxableToMp4("audio/mpeg"))
    }
}

package com.fantrative.am2dpc.fns.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaMappingCodecTest {

    @Test
    fun `encodes and decodes persisted mappings cleanly including special delimiter characters`() {
        val store = InMemoryMediaMappingStore()
        val mapping1 = PersistedMediaMapping(
            originalRefKey = "ref:am://clip_\\1.mp4",
            originalRef = "am://clip_\\1.mp4",
            relinkedUri = "content://com.android.providers.media.documents/document/video%3A101",
            relinkedFileName = "clip_1_final.mp4",
            mimeType = "video/mp4",
            durationMs = 4500L,
            fileSizeBytes = 2048000L,
            updatedAtEpochMs = 1710000000L
        )
        val mapping2 = PersistedMediaMapping(
            originalRefKey = "ref:am://beat.mp3",
            originalRef = "am://beat.mp3",
            relinkedUri = "content://media/external/audio/88",
            relinkedFileName = "beat.mp3",
            mimeType = "audio/mpeg",
            durationMs = 9032L,
            fileSizeBytes = 512000L,
            updatedAtEpochMs = 1710000500L
        )

        store.saveMapping(mapping1)
        store.saveMapping(mapping2)

        val encoded = MediaMappingCodec.encode(store.getAllMappings())
        val decoded = MediaMappingCodec.decode(encoded)

        assertEquals(2, decoded.size)
        assertEquals(mapping1, decoded[mapping1.originalRefKey])
        assertEquals(mapping2, decoded[mapping2.originalRefKey])
    }

    @Test
    fun `handles empty null and corrupted records safely`() {
        assertTrue(MediaMappingCodec.decode(null).isEmpty())
        assertTrue(MediaMappingCodec.decode("").isEmpty())
        assertTrue(MediaMappingCodec.decode("corrupted_record_without_fields").isEmpty())

        val store = InMemoryMediaMappingStore()
        val m = PersistedMediaMapping(
            originalRefKey = "ref:k1",
            originalRef = "am://k1.png",
            relinkedUri = "content://img/1",
            relinkedFileName = "k1.png",
            mimeType = "image/png",
            durationMs = null,
            fileSizeBytes = 1024L,
            updatedAtEpochMs = 10L
        )
        store.saveMapping(m)
        assertEquals("content://img/1", store.getMapping("ref:k1")?.relinkedUri)

        store.removeMapping("ref:k1")
        assertNull(store.getMapping("ref:k1"))
    }
}

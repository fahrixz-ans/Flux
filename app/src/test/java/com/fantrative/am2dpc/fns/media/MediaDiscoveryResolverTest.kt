package com.fantrative.am2dpc.fns.media

import com.fantrative.am2dpc.fns.model.MediaType
import com.fantrative.am2dpc.fns.parser.AlightMotionXmlParser
import com.fantrative.am2dpc.fns.parser.DetailedXmlParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaDiscoveryResolverTest {

    private class FakeUriInspector(
        private val responses: MutableMap<String, InspectedMediaUri> = mutableMapOf()
    ) : MediaUriInspector {
        override fun inspect(uriString: String, takePersistablePermission: Boolean): InspectedMediaUri {
            return responses[uriString] ?: when {
                uriString.startsWith("am://") -> InspectedMediaUri(
                    uriString = uriString,
                    displayName = uriString.substringAfterLast('/'),
                    mimeType = null,
                    sizeBytes = null,
                    isReadable = false,
                    isUnsupportedScheme = true,
                    detail = "Skema am:// internal Alight Motion."
                )
                else -> InspectedMediaUri(
                    uriString = uriString,
                    displayName = uriString.substringAfterLast('/'),
                    mimeType = null,
                    sizeBytes = null,
                    isReadable = false,
                    isMissing = true,
                    detail = "URI tidak ditemukan."
                )
            }
        }
    }

    @Test
    fun `never assumes Found when URI is non-blank unless inspector confirms readability`() {
        val xml = """
            <scene title="Media Verify" width="1080" height="1920" fps="60" totalTime="3000">
                <media id="1" label="Accessible Video" startTime="0" endTime="3000" src="content://media/video/ok.mp4" />
                <media id="2" label="Permission Denied Video" startTime="0" endTime="3000" src="content://media/video/denied.mp4" />
                <media id="3" label="Missing Video" startTime="0" endTime="3000" src="content://media/video/missing.mp4" />
                <media id="4" label="Empty Corrupt Video" startTime="0" endTime="3000" src="content://media/video/empty.mp4" />
                <media id="5" label="AM Internal Ref" startTime="0" endTime="3000" src="am://media/internal_clip.mp4" />
            </scene>
        """.trimIndent()

        val timeline = (AlightMotionXmlParser().parseDetailed(xml.byteInputStream()) as DetailedXmlParseResult.Success).timeline
        val inspector = FakeUriInspector(
            mutableMapOf(
                "content://media/video/ok.mp4" to InspectedMediaUri(
                    uriString = "content://media/video/ok.mp4",
                    displayName = "ok.mp4",
                    mimeType = "video/mp4",
                    sizeBytes = 4096L,
                    durationMs = 3000L,
                    widthPx = 1080,
                    heightPx = 1920,
                    isReadable = true,
                    isPersistedPermission = true,
                    detail = "Readable"
                ),
                "content://media/video/denied.mp4" to InspectedMediaUri(
                    uriString = "content://media/video/denied.mp4",
                    displayName = "denied.mp4",
                    mimeType = "video/mp4",
                    sizeBytes = null,
                    isReadable = false,
                    accessDenied = true,
                    detail = "Permission denied"
                ),
                "content://media/video/missing.mp4" to InspectedMediaUri(
                    uriString = "content://media/video/missing.mp4",
                    displayName = "missing.mp4",
                    mimeType = "video/mp4",
                    sizeBytes = null,
                    isReadable = false,
                    isMissing = true,
                    detail = "Not found"
                ),
                "content://media/video/empty.mp4" to InspectedMediaUri(
                    uriString = "content://media/video/empty.mp4",
                    displayName = "empty.mp4",
                    mimeType = "video/mp4",
                    sizeBytes = 0L,
                    isReadable = false,
                    isInvalidMedia = true,
                    detail = "File 0 bytes"
                )
            )
        )

        val resolver = MediaDiscoveryResolver(inspector)
        val items = resolver.discoverAndVerify(timeline, InMemoryMediaMappingStore())

        assertEquals(5, items.size)
        assertEquals(MediaAvailabilityStatus.FOUND, items[0].status)
        assertEquals(3000L, items[0].durationMs)
        assertEquals(MediaAvailabilityStatus.ACCESS_DENIED, items[1].status)
        assertEquals(MediaAvailabilityStatus.MISSING, items[2].status)
        assertEquals(MediaAvailabilityStatus.INVALID_MEDIA, items[3].status)
        assertEquals(MediaAvailabilityStatus.UNSUPPORTED, items[4].status)

        val summary = RelinkSummary.fromItems(items)
        assertEquals(1, summary.foundCount)
        assertEquals(4, summary.unresolvedCount)
    }

    @Test
    fun `persists relink mapping validates MIME and supports batch filename matching`() {
        val xml = """
            <scene title="Relink Batch" width="1080" height="1920" fps="60" totalTime="5000">
                <media id="1" label="Main Clip" startTime="0" endTime="3000" src="am://assets/clip_alpha.mp4" />
                <audio id="2" label="BGM" startTime="0" endTime="5000" src="am://assets/bgm_track.mp3" />
            </scene>
        """.trimIndent()
        val timeline = (AlightMotionXmlParser().parseDetailed(xml.byteInputStream()) as DetailedXmlParseResult.Success).timeline
        val store = InMemoryMediaMappingStore()
        val inspector = FakeUriInspector(
            mutableMapOf(
                "content://picked/clip_alpha.mp4" to InspectedMediaUri(
                    uriString = "content://picked/clip_alpha.mp4",
                    displayName = "clip_alpha.mp4",
                    mimeType = "video/mp4",
                    sizeBytes = 9000L,
                    durationMs = 3100L,
                    isReadable = true,
                    isPersistedPermission = true,
                    detail = "OK"
                ),
                "content://picked/bgm-track-final.mp3" to InspectedMediaUri(
                    uriString = "content://picked/bgm-track-final.mp3",
                    displayName = "bgm_track.mp3",
                    mimeType = "audio/mpeg",
                    sizeBytes = 4200L,
                    durationMs = 5000L,
                    isReadable = true,
                    isPersistedPermission = true,
                    detail = "OK"
                ),
                "content://picked/wrong_file.xml" to InspectedMediaUri(
                    uriString = "content://picked/wrong_file.xml",
                    displayName = "wrong_file.xml",
                    mimeType = "text/xml",
                    sizeBytes = 500L,
                    isReadable = true,
                    detail = "XML"
                )
            )
        )

        val resolver = MediaDiscoveryResolver(inspector)
        val initial = resolver.discoverAndVerify(timeline, store)
        assertTrue(initial.all { it.status == MediaAvailabilityStatus.UNSUPPORTED })

        // Reject XML picked as replacement for video
        val rejected = resolver.validateRelinkSelection("content://picked/wrong_file.xml", MediaType.VIDEO)
        assertFalse(rejected.isReadable)
        assertTrue(rejected.isInvalidMedia)

        // Batch match assigns picked files cleanly
        val matches = resolver.findBatchMatches(
            initial,
            listOf("content://picked/clip_alpha.mp4", "content://picked/bgm-track-final.mp3", "content://picked/wrong_file.xml")
        )
        assertEquals(2, matches.size)
        matches.forEach { candidate ->
            resolver.applyRelinkToItem(candidate.mediaItem, candidate.inspectedUri, store, nowEpochMs = 1234L)
        }

        // Subsequent discovery reads persisted mappings and verifies RELINKED
        val afterReload = resolver.discoverAndVerify(timeline, store)
        assertTrue(afterReload.all { it.status == MediaAvailabilityStatus.RELINKED })
        assertEquals("content://picked/clip_alpha.mp4", afterReload[0].relinkedUri)
        assertEquals("content://picked/bgm-track-final.mp3", afterReload[1].relinkedUri)
    }
}

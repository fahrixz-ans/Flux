package com.fantrative.keytravia.draft

import com.fantrative.keytravia.injector.DraftInjector
import com.fantrative.keytravia.injector.InjectionResult
import com.fantrative.keytravia.parser.AlightMotionXmlParser
import com.fantrative.keytravia.parser.DetailedXmlParseResult
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DraftAnalyzerConverterInjectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `analyzer preserves unknown JSON keys and converter adapts offset, canvas, and audio safely`() {
        val sampleCapCutDraft = """
            {
              "id": "draft_123",
              "name": "Existing CapCut Edit",
              "platform": "android",
              "duration": 5000000,
              "fps": 30.0,
              "custom_unknown_vendor_blob": { "keep_me": true },
              "canvas_config": { "width": 1080, "height": 1920, "ratio": "9:16" },
              "materials": {
                "videos": [],
                "audios": [{ "id": "aud_1", "name": "Backsound.mp3", "path": "/sdcard/Music/Backsound.mp3" }],
                "texts": [],
                "effects": []
              },
              "tracks": [
                {
                  "id": "trk_audio_1",
                  "type": "audio",
                  "segments": [{ "id": "seg_a1", "material_id": "aud_1" }]
                }
              ]
            }
        """.trimIndent()

        val analyzer = CapCutDraftAnalyzer()
        val analysis = analyzer.analyzeRawJson("draft_123", "Existing", sampleCapCutDraft)
        assertTrue(analysis.isValidJson)
        assertEquals(CapCutDraftPlatformFormat.MOBILE_DRAFT, analysis.platformFormat)
        assertEquals(1, analysis.audioTrackCount)
        assertTrue(analysis.unknownRootKeys.contains("custom_unknown_vendor_blob"))
        assertTrue(analysis.existingAudioTrackNames.contains("Backsound.mp3"))

        val amXml = """
            <scene title="AM Overlay" width="1080" height="1080" fps="60" totalTime="2000">
                <shape id="s1" label="Overlay Card" startTime="0" endTime="2000" s=".rect">
                    <transform><location value="540,540,0" /></transform>
                    <effect id="com.alightcreative.effects.rgbsep">
                        <property name="strength" type="float" value="0.2" />
                    </effect>
                    <effect id="com.custom.unsupported_script_fx" />
                </shape>
            </scene>
        """.trimIndent()
        val timeline = (AlightMotionXmlParser().parseDetailed(amXml.byteInputStream()) as DetailedXmlParseResult.Success).timeline

        val converter = CapCutDraftConverter()
        val report = converter.convertTimelineIntoTargetDraft(
            timeline = timeline,
            targetAnalysis = analysis,
            offsetMs = 1500L,
            targetCanvasWidth = 1080,
            targetCanvasHeight = 1920
        )

        assertTrue(report.isReadyToInject)
        assertEquals(1500_000L, report.offsetPlan.offsetUs)
        assertEquals(1, report.preservedAudioTrackCount)
        assertTrue(report.compatibilityEntries.any { it.status == ConversionCompatibilityStatus.UNSUPPORTED })

        val outRoot = JSONObject(report.generatedContentJson)
        // Unknown root key & existing audio track preserved
        assertTrue(outRoot.has("custom_unknown_vendor_blob"))
        val tracks = outRoot.getJSONArray("tracks")
        assertEquals(2, tracks.length())
        assertEquals("audio", tracks.getJSONObject(0).getString("type"))
        val injectedTrack = tracks.getJSONObject(1)
        val injectedSeg = injectedTrack.getJSONArray("segments").getJSONObject(0)
        assertEquals(1500_000L, injectedSeg.getJSONObject("target_timerange").getLong("start"))
    }

    @Test
    fun `PC draft analyzer and PC-to-Mobile converter report desktop media paths honestly`() {
        val pcDraftJson = """
            {
              "id": "pc_draft_1",
              "name": "PC Edit",
              "platform": "pc",
              "last_modified_platform": { "os": "windows" },
              "duration": 3000000,
              "fps": 60.0,
              "canvas_config": { "width": 1920, "height": 1080 },
              "materials": {
                "videos": [{ "id": "v1", "path": "C:\\Users\\Creator\\Videos\\clip.mp4" }],
                "audios": []
              },
              "tracks": [
                {
                  "id": "tv1",
                  "type": "video",
                  "segments": [{ "id": "sv1", "material_id": "v1", "target_timerange": { "start": 0, "duration": 3000000 } }]
                }
              ]
            }
        """.trimIndent()

        val analyzer = CapCutDraftAnalyzer()
        val analysis = analyzer.analyzeRawJson("pc_draft_1", "PC Edit", pcDraftJson)
        assertEquals(CapCutDraftPlatformFormat.PC_DRAFT, analysis.platformFormat)

        val converter = CapCutDraftConverter()
        val report = converter.convertPcDraftToMobile(analysis, offsetMs = 500L)
        assertTrue(report.warnings.any { it.contains("desktop", ignoreCase = true) })
        assertTrue(report.compatibilityEntries.any { it.status == ConversionCompatibilityStatus.UNSUPPORTED })
        val outRoot = JSONObject(report.generatedContentJson)
        assertEquals("android", outRoot.getString("platform"))
    }

    @Test
    fun `injector requires confirmation, enforces SHA-256 verified backup, and rolls back cleanly on failure`() {
        val draftDir = tempFolder.newFolder("capcut_draft_test")
        val contentFile = File(draftDir, "draft_content.json")
        val originalJson = """{"id":"d1","tracks":[{"id":"a1","type":"audio","segments":[]}],"materials":{"audios":[]}}"""
        contentFile.writeText(originalJson)

        val backupFileDir = tempFolder.newFolder("backup_store")
        val backupContentCopy = File(backupFileDir, "draft_content.json").apply { writeBytes(contentFile.readBytes()) }
        val backupSha = DraftBackupManager.sha256Hex(originalJson.toByteArray())
        val backupRecord = DraftBackupRecord(
            backupId = "bak_d1_test",
            targetDraftTitle = "Draft D1",
            targetRootPathOrUri = draftDir.absolutePath,
            backupDirPath = backupFileDir.absolutePath,
            backedUpFiles = listOf("draft_content.json"),
            totalBytes = backupContentCopy.length(),
            contentSha256 = backupSha,
            metaSha256 = null,
            createdAtMs = 1L,
            verified = true
        )

        val targetDraft = DiscoveredDraft(
            draftId = "d1",
            title = "Draft D1",
            locationLabel = draftDir.absolutePath,
            rootPathOrUri = draftDir.absolutePath,
            isSafTree = false,
            packageOrigin = null,
            status = DraftDiscoveryStatus.PROCESSABLE,
            platformFormat = CapCutDraftPlatformFormat.MOBILE_DRAFT,
            draftContentPathOrUri = contentFile.absolutePath,
            canWrite = true,
            statusDetail = "Writable"
        )

        val updatedJson = """{"id":"d1","tracks":[{"id":"a1","type":"audio","segments":[]},{"id":"v_ktv","type":"video","segments":[]}],"materials":{"audios":[],"videos":[]}}"""
        val converter = CapCutDraftConverter()
        val conversion = DraftConversionReport(
            sourceProjectTitle = "AM",
            sourcePlatform = CapCutDraftPlatformFormat.MOBILE_DRAFT,
            targetDraftId = "d1",
            targetDraftTitle = "Draft D1",
            convertedLayerCount = 1,
            convertedKeyframeCount = 0,
            preservedAudioTrackCount = 1,
            preservedUnknownKeyCount = 0,
            offsetPlan = converter.computeOffsetCanvasPlan(1080, 1920, 1080, 1920, 0L),
            compatibilityEntries = emptyList(),
            warnings = emptyList(),
            generatedContentJson = updatedJson,
            generatedMetaJson = null,
            isReadyToInject = true
        )

        val injector = DraftInjector()

        // 1. Must reject without explicit user confirmation
        val denied = injector.injectIntoDraftVerified(targetDraft, conversion, backupRecord, userConfirmed = false)
        assertTrue(denied is InjectionResult.Failed)
        assertEquals(originalJson, contentFile.readText())

        // 2. Must reject unverified/null backup
        val noBackup = injector.injectIntoDraftVerified(targetDraft, conversion, null, userConfirmed = true)
        assertTrue(noBackup is InjectionResult.Failed)
        assertEquals(originalJson, contentFile.readText())

        // 3. Succeeds with verified backup + confirmation + preserves exact SHA-256
        val ok = injector.injectIntoDraftVerified(targetDraft, conversion, backupRecord, userConfirmed = true)
        assertTrue(ok is InjectionResult.Success)
        val success = ok as InjectionResult.Success
        assertEquals(DraftBackupManager.sha256Hex(updatedJson.toByteArray()), success.sha256)
        assertEquals(updatedJson, contentFile.readText())
    }
}

package com.fantrative.am2dpc.fns

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.fantrative.am2dpc.fns.audio.AudioExtractionHelper
import com.fantrative.am2dpc.fns.media.MediaAvailabilityStatus
import com.fantrative.am2dpc.fns.media.MediaItemState
import com.fantrative.am2dpc.fns.media.RelinkSummary
import com.fantrative.am2dpc.fns.model.MediaType
import com.fantrative.am2dpc.fns.parser.AlightMotionXmlParser
import com.fantrative.am2dpc.fns.parser.DetailedXmlParseResult
import com.fantrative.am2dpc.fns.ui.Am2dpcApp
import com.fantrative.am2dpc.fns.ui.AudioExtractionUiState
import com.fantrative.am2dpc.fns.ui.AudioExtractorScreen
import com.fantrative.am2dpc.fns.ui.MediaRelinkerScreen
import com.fantrative.am2dpc.fns.ui.PreviewStudioScreen
import com.fantrative.am2dpc.fns.ui.PreviewStudioViewModel
import com.fantrative.am2dpc.fns.ui.TimelineAnalysisScreen
import com.fantrative.am2dpc.fns.ui.theme.FluxMotionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `app name matches AM2DPC and package matches Stage 4 ID`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("AM2DPC", appName)
        assertEquals("com.fantrative.am2dpc.fns", context.packageName)
    }

    @Test
    fun `home screen renders branding actions and navigates to settings`() {
        composeTestRule.setContent {
            Am2dpcApp()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("AM2DPC")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("AM TO DRAFT PROJECT CAPCUT")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("pick_xml_button")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("analyze_xml_button")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("open_audio_extractor_button")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("convert_button")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("status_panel_card")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithTag("settings_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Pengaturan")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("AM2DPC · AM TO DRAFT PROJECT CAPCUT")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("back_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pick_xml_button")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `timeline analysis screen renders reconstructed project and opens layer detail`() {
        val sampleXml = """
            <scene title="Stage 4 UI Check" width="1080" height="1920" fps="60" totalTime="3000">
                <shape id="1" label="Hero Card" startTime="0" endTime="3000">
                    <transform>
                        <location value="540,960,0" />
                    </transform>
                    <effect id="com.alightcreative.effects.gaussianblur">
                        <property name="strength" type="float" value="0.35" />
                    </effect>
                </shape>
            </scene>
        """.trimIndent()

        val parsed = AlightMotionXmlParser().parseDetailed(sampleXml.byteInputStream())
        assertTrue(parsed is DetailedXmlParseResult.Success)
        val timeline = (parsed as DetailedXmlParseResult.Success).timeline

        composeTestRule.setContent {
            FluxMotionTheme {
                TimelineAnalysisScreen(
                    timeline = timeline,
                    initialLayerKey = null,
                    onNavigateBack = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("timeline_overview_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Stage 4 UI Check").assertIsDisplayed()
        composeTestRule.onNodeWithTag("timeline_lazy_column")
            .performScrollToNode(hasTestTag("timeline_layer_item_0"))
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("timeline_layer_item_0")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("layer_detail_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("close_layer_detail_button")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun `media relinker screen displays items filters and overwrite confirmation`() {
        val items = listOf(
            MediaItemState(
                mediaKey = "ref:am://missing_clip.mp4",
                mediaId = "m1",
                displayName = "missing_clip.mp4",
                originalFileName = "missing_clip.mp4",
                mediaType = MediaType.VIDEO,
                originalRef = "am://missing_clip.mp4",
                status = MediaAvailabilityStatus.UNSUPPORTED,
                statusDetail = "Perlu relink via SAF."
            ),
            MediaItemState(
                mediaKey = "ref:content://relinked/song.mp3",
                mediaId = "a1",
                displayName = "song.mp3",
                originalFileName = "song.mp3",
                mediaType = MediaType.AUDIO,
                originalRef = "am://song.mp3",
                relinkedUri = "content://media/external/audio/12",
                relinkedFileName = "song_new.mp3",
                status = MediaAvailabilityStatus.RELINKED,
                statusDetail = "Relink berhasil."
            )
        )

        composeTestRule.setContent {
            FluxMotionTheme {
                MediaRelinkerScreen(
                    mediaItems = items,
                    summary = RelinkSummary.fromItems(items),
                    isProcessing = false,
                    statusDetail = "1 media perlu relink.",
                    onRelinkSingleMedia = { _, _: Uri -> },
                    onRelinkMultipleMedia = {},
                    onClearMapping = {},
                    onRefreshMedia = {},
                    onNavigateBack = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("media_relink_summary_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("relink_all_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("media_relinker_list")
            .performScrollToNode(hasTestTag("media_item_card_m1"))
        composeTestRule.onNodeWithTag("media_item_card_m1").assertIsDisplayed()

        composeTestRule.onNodeWithTag("media_relinker_list")
            .performScrollToNode(hasTestTag("relink_button_a1"))
        composeTestRule.onNodeWithTag("relink_button_a1").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("confirm_relink_overwrite_button").assertIsDisplayed()
    }

    @Test
    fun `audio extractor and preview studio screens render Stage 5 controls cleanly`() {
        val sampleXml = """
            <scene title="Stage 5 Preview Check" width="1080" height="1920" fps="30" totalTime="2500">
                <shape id="1" label="Stage 5 Shape" startTime="0" endTime="2500">
                    <transform>
                        <location value="540,960,0" />
                    </transform>
                </shape>
            </scene>
        """.trimIndent()
        val parsed = AlightMotionXmlParser().parseDetailed(sampleXml.byteInputStream()) as DetailedXmlParseResult.Success
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val studioVm = PreviewStudioViewModel(app)

        composeTestRule.setContent {
            FluxMotionTheme {
                PreviewStudioScreen(
                    timeline = parsed.timeline,
                    mediaItems = emptyList(),
                    studioViewModel = studioVm,
                    onOpenAudioExtractor = {},
                    onNavigateBack = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("preview_viewport_card")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("open_export_dialog_button")
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("preview_playback_controls")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("preview_tab_audio")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("audio_timeline_section")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("add_audio_saf_button")
            .performScrollTo()
            .assertIsDisplayed()

        assertEquals(
            "demo_clip_audio.m4a",
            AudioExtractionHelper.sanitizeOutputFileName("demo_clip.mp4")
        )
    }

    @Test
    fun `audio extractor screen renders picker and extraction controls`() {
        composeTestRule.setContent {
            FluxMotionTheme {
                AudioExtractorScreen(
                    state = AudioExtractionUiState(
                        sourceUri = Uri.parse("content://media/external/video/media/42"),
                        sourceFileName = "sample_video.mp4",
                        sourceSizeBytes = 2_048_000L,
                        sourceMimeType = "video/mp4",
                        outputFileName = "sample_video_audio.m4a"
                    ),
                    hasActiveProject = true,
                    onPickVideo = {},
                    onOutputFileNameChange = {},
                    onStartExtraction = {},
                    onCancelExtraction = {},
                    onToggleAudioPlayback = {},
                    onStopAudioPlayback = {},
                    onSaveToSaf = {},
                    onAddToAudioTimeline = {},
                    onNavigateBack = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pick_video_for_audio_button")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("start_audio_extract_button")
            .performScrollTo()
            .assertIsDisplayed()
    }
}

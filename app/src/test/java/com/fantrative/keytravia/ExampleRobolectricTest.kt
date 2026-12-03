package com.fantrative.keytravia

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
import com.fantrative.keytravia.audio.AudioExtractionHelper
import com.fantrative.keytravia.media.MediaAvailabilityStatus
import com.fantrative.keytravia.media.MediaItemState
import com.fantrative.keytravia.media.RelinkSummary
import com.fantrative.keytravia.model.MediaType
import com.fantrative.keytravia.parser.AlightMotionXmlParser
import com.fantrative.keytravia.parser.DetailedXmlParseResult
import com.fantrative.keytravia.ui.AudioExtractionUiState
import com.fantrative.keytravia.ui.AudioExtractorScreen
import com.fantrative.keytravia.ui.KeyTraviaApp
import com.fantrative.keytravia.ui.MediaRelinkerScreen
import com.fantrative.keytravia.ui.PreviewStudioScreen
import com.fantrative.keytravia.ui.PreviewStudioViewModel
import com.fantrative.keytravia.ui.TimelineAnalysisScreen
import com.fantrative.keytravia.ui.theme.FluxMotionTheme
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
    fun `app name matches KeyTravia and package matches Stage 5 ID`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("KeyTravia", appName)
        assertEquals("com.fantrative.keytravia", context.packageName)
    }

    @Test
    fun `home screen renders KeyTravia branding actions and navigates to settings`() {
        composeTestRule.setContent {
            KeyTraviaApp()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("KeyTravia")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Alight Motion to CapCut Studio")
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
        composeTestRule.onNodeWithText("KeyTravia · Alight Motion to CapCut Studio")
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
            <scene title="Stage 5 UI Check" width="1080" height="1920" fps="60" totalTime="3000">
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
        composeTestRule.onNodeWithText("Stage 5 UI Check").assertIsDisplayed()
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
    fun `preview studio screen renders contextual Audio Navbar and Volume panel cleanly`() {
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
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("preview_playback_controls")
            .performScrollTo()
            .assertIsDisplayed()

        // Contextual Audio Navbar
        composeTestRule.onNodeWithTag("preview_main_navbar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_audio_toggle_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("preview_audio_navbar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("audio_nav_add_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("audio_nav_extract_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("audio_nav_volume_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("audio_volume_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("audio_nav_back_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("preview_main_navbar").assertIsDisplayed()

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

    @Test
    fun `home convert button navigates cleanly to Stage 6 Tools Studio tabs`() {
        composeTestRule.setContent {
            KeyTraviaApp()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("convert_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("tools_tab_capcut_studio").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tools_tab_effect_graph").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tools_tab_asset_scan").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("scan_asset_folder_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tools_back_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pick_xml_button")
            .performScrollTo()
            .assertIsDisplayed()
    }
}

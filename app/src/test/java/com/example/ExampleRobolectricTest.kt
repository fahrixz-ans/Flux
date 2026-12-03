package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.fahrixz.fluxmotion.parser.AlightMotionXmlParser
import com.fahrixz.fluxmotion.parser.DetailedXmlParseResult
import com.fahrixz.fluxmotion.ui.FluxMotionApp
import com.fahrixz.fluxmotion.ui.TimelineAnalysisScreen
import com.fahrixz.fluxmotion.ui.theme.FluxMotionTheme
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
    fun `app name matches AM2DPC`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("AM2DPC", appName)
    }

    @Test
    fun `home screen renders branding actions and navigates to settings`() {
        composeTestRule.setContent {
            FluxMotionApp()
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
            <scene title="Stage 3 UI Check" width="1080" height="1920" fps="60" totalTime="3000">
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
        composeTestRule.onNodeWithText("Stage 3 UI Check").assertIsDisplayed()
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
}

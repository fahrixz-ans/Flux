package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.fahrixz.fluxmotion.ui.FluxMotionApp
import org.junit.Assert.assertEquals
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
    fun `app name matches Flux Motion`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Flux Motion", appName)
    }

    @Test
    fun `home screen renders branding actions and navigates to settings`() {
        composeTestRule.setContent {
            FluxMotionApp()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Flux Motion")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Move Your Motion. Keep It Editable.")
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
        composeTestRule.onNodeWithTag("back_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pick_xml_button")
            .performScrollTo()
            .assertIsDisplayed()
    }
}

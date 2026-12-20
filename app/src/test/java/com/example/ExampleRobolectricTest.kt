package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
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
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertTrue("Expected non-blank app_name", appName.isNotBlank())
    }

    @Test
    fun `main activity boots cleanly and navigates all primary tabs`() {
        composeTestRule.waitForIdle()

        // Overview tab renders
        composeTestRule.onNodeWithTag("reprobe_hardware_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hero_new_vm_button").assertIsDisplayed()

        // Navigate to Machines tab
        composeTestRule.onNodeWithTag("nav_tab_machines").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("machines_new_vm_button").assertIsDisplayed()

        // Navigate to Images tab
        composeTestRule.onNodeWithTag("nav_tab_images").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("import_image_saf_button").assertIsDisplayed()

        // Navigate to Launch / Runtime tab
        composeTestRule.onNodeWithTag("nav_tab_runtime").performClick()
        composeTestRule.waitForIdle()

        // Open VM Editor from Machines tab
        composeTestRule.onNodeWithTag("nav_tab_machines").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("machines_new_vm_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("vm_name_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("save_vm_profile_button").assertIsDisplayed()
    }
}

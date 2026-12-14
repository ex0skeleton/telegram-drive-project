package com.teledrive.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.teledrive.app.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TeleDriveUiTest {

  @get:Rule
  val composeRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun enterDemoNavigateParentChildFoldersAndCreateFolder() {
    // Enter Demo Mode if on onboarding screen
    if (composeRule.onAllNodesWithText("Explore Local Vault Preview (No Login Required)").fetchSemanticsNodes().isNotEmpty()) {
      composeRule.onNodeWithTag("enter_demo_mode_btn").performClick()
    }

    composeRule.waitUntil(timeoutMillis = 10_000) {
      composeRule.onAllNodesWithText("Media Vault").fetchSemanticsNodes().isNotEmpty()
    }

    // Navigate into parent -> child folder
    composeRule.onNodeWithText("Media Vault").performClick()
    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithText("Videos 4K").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithText("Videos 4K").performClick()
    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithText("TeleDrive_FastStream_Demo.mp4").fetchSemanticsNodes().isNotEmpty()
    }

    // Breadcrumb jump back to My Drive root
    composeRule.onNodeWithText("My Drive").performClick()
    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithText("Work & Projects").fetchSemanticsNodes().isNotEmpty()
    }

    // Create a new folder via FAB
    composeRule.onNodeWithTag("fab_main").performClick()
    composeRule.onNodeWithTag("fab_new_folder").performClick()
    composeRule.onNodeWithTag("dialog_text_input").performTextInput("Client Deliverables")
    composeRule.onNodeWithTag("dialog_confirm_btn").performClick()

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithText("Client Deliverables").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithText("Client Deliverables").assertIsDisplayed()
  }
}

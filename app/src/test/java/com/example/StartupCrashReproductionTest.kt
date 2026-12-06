package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.google.firebase.FirebaseApp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class StartupCrashReproductionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `launch app without FirebaseApp skip sign in and navigate every screen without crashing`() {
        // Simulate GitHub Actions APK where google-services.json is absent
        FirebaseApp.clearInstancesForTest()

        // 1. Wait for startup boot screen to appear and finish
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(3500L)
        composeRule.waitForIdle()

        // 2. AuthScreen should be visible; tapping Sign in with Google without FirebaseApp must show error, never crash
        composeRule.waitUntil(timeoutMillis = 5000L) {
            composeRule.onAllNodesWithTag("google_sign_in_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("google_sign_in_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Tap Skip Sign-In (Offline Mode)
        composeRule.onNodeWithTag("skip_sign_in_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // 3. Dismiss first-run online setup dialog if it pops up automatically
        if (composeRule.onAllNodesWithTag("online_qemu_skip_button").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("online_qemu_skip_button").performClick()
            composeRule.waitForIdle()
        }

        // 4. Verify Home screen renders cleanly with Boot PC & Notification Access
        composeRule.waitUntil(timeoutMillis = 5000L) {
            composeRule.onAllNodesWithTag("boot_pc_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("boot_pc_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // 5. Open Settings dialog, toggle dark/light theme, and close it
        composeRule.onNodeWithTag("home_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_dark_mode_switch").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_done_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // 6. Navigate to VM Config, Display, Diagnostics, and back to Home
        composeRule.onNodeWithTag("nav_config").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("save_config_top_button").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_display").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vm_ctrl_start").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_diagnostics").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("copy_crash_report_button").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("boot_pc_button").assertIsDisplayed()
    }
}

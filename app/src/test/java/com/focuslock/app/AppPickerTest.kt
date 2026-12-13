package com.focuslock.app

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w380dp-h820dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppPickerTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun onlyInstalledSelectionsAreShownCountedAndSaved() {
        val settings = "com.android.settings"
        ui.runOnIdle {
            shadowOf(ui.activity.packageManager).installPackage(PackageInfo().apply {
                packageName = settings
                applicationInfo = ApplicationInfo().apply {
                    packageName = settings
                    nonLocalizedLabel = "Settings"
                    flags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_INSTALLED
                }
            })
            ui.activity.softEditor.allowlist = true
            ui.activity.softEditor.allowedApps = setOf(settings, "example.removed")
            ui.activity.sheet = Sheet.Rules
        }
        val row = hasText("Allowed apps") and hasText("1")
        ui.waitUntil(5_000) { ui.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(row).performClick()
        ui.onNodeWithText("Selected (1)").performClick()
        ui.onNodeWithText(settings).assertIsDisplayed()
        ui.onNodeWithText("Unavailable").assertDoesNotExist()
        ui.onNodeWithText("example.removed").assertDoesNotExist()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithText("Save").performClick()
        ui.runOnIdle { assertEquals(setOf(settings), SoftStore(ui.activity).selectedApps(true)) }
    }
}

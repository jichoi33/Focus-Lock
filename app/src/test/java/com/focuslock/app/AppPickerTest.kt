package com.focuslock.app

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule as TestRule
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
    @get:TestRule val ui = createAndroidComposeRule<MainActivity>()

    private val settings = "com.android.settings"

    private fun installSettings() {
        shadowOf(ui.activity.packageManager).installPackage(PackageInfo().apply {
            packageName = settings
            applicationInfo = ApplicationInfo().apply {
                packageName = settings
                nonLocalizedLabel = "설정"
                flags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_INSTALLED
            }
        })
    }

    private fun openTightenRules(allowlist: Boolean) {
        ui.runOnIdle {
            installSettings()
            val apps = if (allowlist) setOf(settings) else setOf("example.blocked")
            SoftStore(ui.activity).start(10 * Rule.MINUTE, apps, emptySet(), false, allowlist, false)
            ui.activity.refreshHard()
        }
        ui.onNodeWithText("Tighten rules").performClick()
    }

    @Test fun allowlistOpensRemovalDirectlyAndConfirmsBeforeApplying() {
        openTightenRules(true)
        ui.waitUntil(5_000) { ui.onAllNodesWithText(settings).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Remove allowed apps").assertIsDisplayed()
        ui.onNodeWithText("Android Settings").performClick()
        ui.onNodeWithText("Remove").performClick()
        ui.onNodeWithText("Remove access?").assertIsDisplayed()
        ui.runOnIdle { assertEquals(setOf(settings), SoftStore(ui.activity).read().apps) }
        // The confirmation and the picker both use the same action label.
        ui.onAllNodesWithText("Remove").onLast().performClick()
        ui.runOnIdle {
            assertEquals(null, ui.activity.sheet)
            assertEquals(emptySet<String>(), SoftStore(ui.activity).read().apps)
        }
    }

    @Test fun blocklistOffersBothKindsOfAdditions() {
        openTightenRules(false)
        ui.onNodeWithText("Add blocked apps").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText(settings).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Android Settings").assertIsDisplayed()
        ui.onNodeWithContentDescription("Close").performClick()
        ui.onNodeWithText("Add blocked websites").performClick()
        ui.onNodeWithText("Add websites").assertIsDisplayed()
    }

    @Test fun onlyInstalledSelectionsAreShownCountedAndSaved() {
        ui.runOnIdle {
            installSettings()
            ui.activity.softEditor.allowlist = true
            ui.activity.softEditor.allowedApps = setOf(settings, "example.removed")
            ui.activity.sheet = Sheet.Rules
        }
        val row = hasText("Allowed apps") and hasText("1")
        ui.waitUntil(5_000) { ui.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(row).performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText(settings).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Android Settings").assertIsDisplayed()
        ui.onNode(hasSetTextAction()).performTextInput("설정")
        ui.onNodeWithText(settings).assertIsDisplayed()
        ui.onNodeWithText("Selected (1)").performClick()
        ui.onNodeWithText(settings).assertIsDisplayed()
        ui.onNodeWithText("Unavailable").assertDoesNotExist()
        ui.onNodeWithText("example.removed").assertDoesNotExist()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithText("Save").performClick()
        ui.runOnIdle { assertEquals(setOf(settings), SoftStore(ui.activity).selectedApps(true)) }
    }
}

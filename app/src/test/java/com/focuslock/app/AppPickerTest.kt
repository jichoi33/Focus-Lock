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

    @Test fun breakPickerSavesSeparatelyFromRegularAppRules() {
        ui.runOnIdle {
            installSettings()
            ui.activity.sheet = Sheet.Breaks
        }
        ui.onNodeWithText("Blocked during breaks").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText(settings).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Android Settings").performClick()
        ui.onNodeWithText("Done").performClick()
        ui.runOnIdle { assertEquals(emptySet<String>(), EmergencyBreaks.current(ui.activity).blockedApps) }
        ui.onNodeWithText("Save").performClick()
        ui.runOnIdle { assertEquals(setOf(settings), EmergencyBreaks.current(ui.activity).blockedApps) }
        ui.onNodeWithText("Emergency breaks").performClick()
        ui.onNodeWithText("Blocked during breaks").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Selected (1)").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Android Settings").performClick()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithContentDescription("Close").performClick()
        ui.runOnIdle { assertEquals(setOf(settings), EmergencyBreaks.current(ui.activity).blockedApps) }
    }

    @Test fun runningLockOnlyOffersNewBreakAppsAndConfirmsBeforeSaving() {
        ui.runOnIdle {
            installSettings()
            shadowOf(ui.activity.packageManager).installPackage(PackageInfo().apply {
                packageName = "example.video"
                applicationInfo = ApplicationInfo().apply {
                    packageName = "example.video"
                    nonLocalizedLabel = "Video"
                    flags = ApplicationInfo.FLAG_INSTALLED
                }
            })
            EmergencyBreaks.configure(ui.activity, true, 5, 3, setOf(settings, "deleted.app"))
            SoftStore(ui.activity).start(10 * Rule.MINUTE, setOf(settings), emptySet(), false, false, false)
            ui.activity.refreshHard()
            ui.activity.sheet = Sheet.Breaks
        }
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Android Settings").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Save").assertDoesNotExist()
        ui.onNodeWithText("Blocked during breaks").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("example.video").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(settings).assertDoesNotExist()
        ui.onNodeWithText("Video").performClick()
        ui.onNodeWithText("Add").performClick()
        ui.onNodeWithText("Block during breaks?").assertIsDisplayed()
        ui.runOnIdle { assertEquals(setOf(settings, "deleted.app"), EmergencyBreaks.current(ui.activity).blockedApps) }
        ui.onNodeWithText("Block").performClick()
        ui.runOnIdle {
            assertEquals(setOf(settings, "deleted.app", "example.video"), EmergencyBreaks.current(ui.activity).blockedApps)
            assertEquals(setOf(settings), SoftStore(ui.activity).read().apps)
        }
        ui.onNodeWithText("Blocked during breaks").performClick()
        ui.onNodeWithText("Selected (0)").assertExists()
        ui.onNodeWithText("example.video").assertDoesNotExist()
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

    @Test fun staleBlocklistDoesNotOfferConnectOrStart() {
        ui.runOnIdle {
            ui.activity.softEditor.blockedApps = setOf("example.uninstalled")
            ui.activity.saveRules()
        }
        ui.waitUntil(5000) { ui.onAllNodesWithText("Choose what to block").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Choose what to block").performClick()
        val empty = hasText("Blocked apps") and hasText("0")
        ui.waitUntil(5000) { ui.onAllNodes(empty).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Save").performClick()
        ui.onNodeWithText("Choose what to block").assertIsDisplayed()
        ui.runOnIdle { ui.activity.softEditor.blockedSites = setOf("example.org") }
        ui.onNodeWithText("Connect Soft Lock").assertIsDisplayed()
    }

    @Test fun bulkChangesRespectTypeSearchAndHiddenSelections() {
        val userId = "example.personal"
        ui.runOnIdle {
            installSettings()
            shadowOf(ui.activity.packageManager).installPackage(PackageInfo().apply {
                packageName = userId
                applicationInfo = ApplicationInfo().apply {
                    packageName = userId
                    nonLocalizedLabel = "Personal"
                    flags = ApplicationInfo.FLAG_INSTALLED
                }
            })
            ui.activity.softEditor.allowlist = true
            ui.activity.softEditor.allowedApps = setOf(settings)
            ui.activity.sheet = Sheet.Apps
        }
        ui.waitUntil(5000) { ui.onAllNodesWithText(settings).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("User apps").performClick()
        ui.onNodeWithText(settings).assertDoesNotExist()
        ui.onNodeWithText("Personal").assertIsDisplayed()
        ui.onNodeWithText("Select filtered apps").performClick()
        ui.onNodeWithText("System apps").performClick()
        ui.onNodeWithText(userId).assertDoesNotExist()
        ui.onNodeWithText("Selected (2)").performClick()
        ui.onNodeWithText("Deselect filtered apps").performClick()
        ui.onNodeWithText("All").performClick()
        ui.onNodeWithText(userId).assertIsDisplayed()
        ui.onNodeWithText(settings).assertDoesNotExist()
        ui.onNodeWithText("All apps").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("설정")
        ui.onNodeWithText("Select search results").performClick()
        ui.onNodeWithText("Done").performClick()
        ui.runOnIdle { assertEquals(setOf(userId, settings), ui.activity.softEditor.allowedApps) }
    }
}

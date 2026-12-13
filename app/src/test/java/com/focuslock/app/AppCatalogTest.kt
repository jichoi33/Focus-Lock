package com.focuslock.app

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.provider.Settings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppCatalogTest {
    private val app = RuntimeEnvironment.getApplication()

    private fun install(id: String, system: Boolean = false, enabled: Boolean = true) {
        val info = PackageInfo().apply {
            packageName = id
            applicationInfo = ApplicationInfo().apply {
                packageName = id
                nonLocalizedLabel = "Example"
                this.enabled = enabled
                flags = ApplicationInfo.FLAG_INSTALLED or (if (system) ApplicationInfo.FLAG_SYSTEM else 0)
            }
        }
        shadowOf(app.packageManager).installPackage(info)
    }

    @Test fun settingsFollowBothListsEvenWhenTheyAlsoHandleSearchAndWifi() {
        val pm = app.packageManager
        val standard = "com.android.settings"
        val vendor = "example.settings"
        val helper = "com.android.settings.intelligence"
        for (id in listOf(standard, vendor, helper)) install(id, system = true)
        for (action in listOf(Settings.ACTION_SETTINGS, Settings.ACTION_WIFI_SETTINGS,
                "android.settings.APP_SEARCH_SETTINGS")) {
            shadowOf(pm).addResolveInfoForIntent(Intent(action), ResolveInfo().apply {
                isDefault = true
                activityInfo = ActivityInfo().apply {
                    packageName = vendor
                    name = "example.settings.Main"
                    applicationInfo = pm.getApplicationInfo(vendor, 0)
                }
            })
        }
        assertEquals(setOf(standard, vendor), AppCatalog.settingsApps(app))
        for (allowlist in listOf(true, false)) {
            val automatic = AppCatalog.automatic(app, allowlist)
            val choices = AppCatalog.choices(app, allowlist)
            assertTrue(helper in automatic)
            for (id in listOf(standard, vendor)) {
                assertTrue(choices.single { it.id == id }.available)
                assertTrue(AppCatalog.hasSelectedApp(app, setOf(id), allowlist))
                assertEquals(allowlist, BlockRules.appBlocked(id, allowlist, emptySet(), automatic))
                assertEquals(!allowlist, BlockRules.appBlocked(id, allowlist, setOf(id), automatic))
            }
        }
    }

    @Test fun fallbackHomeDoesNotHideSettingsOrExemptItFromBlocking() {
        val pm = app.packageManager
        val settings = "com.android.settings"
        val home = "example.home"
        for (id in listOf(settings, home)) {
            install(id, system = true)
            shadowOf(pm).addResolveInfoForIntent(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), ResolveInfo().apply {
                    isDefault = true
                    activityInfo = ActivityInfo().apply {
                        packageName = id
                        name = if (id == settings) "com.android.settings.FallbackHome" else "example.home.Main"
                        applicationInfo = pm.getApplicationInfo(id, 0)
                    }
                })
        }
        app.getSharedPreferences("soft_lock", Context.MODE_PRIVATE).edit()
            .putBoolean("settings_selectable", true)
            .putBoolean("allowlist", true)
            .putStringSet("apps", setOf("example.app"))
            .putStringSet("allow_apps", emptySet()).apply()
        val store = SoftStore(app)
        assertEquals(setOf(settings), store.selectedApps(true))
        assertEquals(setOf("example.app", settings), store.read().apps)
        store.saveDraft(true, false, false, emptySet(), emptySet(), emptySet())
        assertTrue(SoftStore(app).selectedApps(true).isEmpty())
        for (allowlist in listOf(true, false)) {
            val automatic = AppCatalog.automatic(app, allowlist)
            assertTrue(home in automatic)
            assertFalse(settings in automatic)
            assertTrue(AppCatalog.hasSelectedApp(app, setOf(settings), allowlist))
            assertEquals(settings, AppCatalog.choices(app, allowlist).first().id)
            assertEquals(allowlist, BlockRules.appBlocked(settings, allowlist, emptySet(), automatic))
            assertEquals(!allowlist, BlockRules.appBlocked(settings, allowlist, setOf(settings), automatic))
        }
    }

    @Test fun upgradeRespectsASettingsChoiceThatWasAlreadyEditable() {
        install("com.android.settings", system = true)
        app.getSharedPreferences("soft_lock", Context.MODE_PRIVATE).edit()
            .putBoolean("settings_selectable", true)
            .putStringSet("allow_apps", setOf("example.app")).apply()
        assertEquals(setOf("example.app"), SoftStore(app).selectedApps(true))
    }

    @Test fun upgradeKeepsSettingsAllowedUntilExplicitlyRemoved() {
        val settings = "com.android.settings"
        install(settings, system = true)
        app.getSharedPreferences("soft_lock", Context.MODE_PRIVATE).edit()
            .putBoolean("allowlist", true)
            .putStringSet("apps", setOf("session.app"))
            .putStringSet("allow_apps", setOf("saved.app"))
            .putStringSet("block_apps", setOf("blocked.app")).apply()
        val store = SoftStore(app)
        assertEquals(setOf("session.app", settings), store.read().apps)
        assertEquals(setOf("saved.app", settings), store.selectedApps(true))
        assertEquals(setOf("blocked.app"), store.selectedApps(false))
        store.saveDraft(true, false, false, emptySet(), setOf(settings), emptySet())
        val reopened = SoftStore(app)
        assertTrue(reopened.selectedApps(true).isEmpty())
        assertEquals(setOf(settings), reopened.selectedApps(false))
        assertEquals(setOf("session.app", settings), reopened.read().apps)
    }

    @Test fun bothListsIncludeInstalledPackagesWithoutLauncherActivities() {
        install("example.user")
        install("example.system", system = true)
        install("example.disabled", enabled = false)
        install("com.android.systemui", system = true)

        val selected = setOf("example.user", "example.removed")
        val store = SoftStore(app)
        store.saveDraft(true, false, false, selected, selected, emptySet())
        for (allowlist in listOf(true, false)) {
            val entries = AppCatalog.choices(app, allowlist)
            for (id in listOf("example.user", "example.system")) {
                val entry = entries.single { it.id == id }
                assertEquals("Example", entry.label)
                assertTrue(entry.available)
                assertTrue(AppCatalog.hasSelectedApp(app, setOf(id), allowlist))
            }
            val disabled = entries.single { it.id == "example.disabled" }
            assertFalse(disabled.available)
            assertFalse(entries.any { it.id == "example.removed" })
            assertEquals(1, entries.count { it.id in store.selectedApps(allowlist) })
            assertFalse(AppCatalog.hasSelectedApp(app, setOf(disabled.id, "example.removed"), allowlist))
            assertFalse(entries.any { it.id == "com.android.systemui" || it.id == app.packageName })
        }
    }
}

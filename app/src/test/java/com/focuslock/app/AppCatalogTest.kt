package com.focuslock.app

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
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

    @Test fun bothListsIncludeInstalledPackagesWithoutLauncherActivities() {
        install("example.user")
        install("example.system", system = true)
        install("example.disabled", enabled = false)
        install("com.android.systemui", system = true)

        for (allowlist in listOf(true, false)) {
            val selected = setOf("example.user", "example.removed")
            val entries = AppCatalog.choices(app, selected, allowlist)
            for (id in listOf("example.user", "example.system")) {
                val entry = entries.single { it.id == id }
                assertEquals("Example", entry.label)
                assertTrue(entry.listed && entry.available)
                assertTrue(AppCatalog.hasSelectedApp(app, setOf(id), allowlist))
            }
            val disabled = entries.single { it.id == "example.disabled" }
            assertTrue(disabled.listed && !disabled.available)
            val removed = entries.single { it.id == "example.removed" }
            assertFalse(removed.listed || removed.available)
            assertFalse(AppCatalog.hasSelectedApp(app, setOf(disabled.id, removed.id), allowlist))
            assertFalse(entries.any { it.id == "com.android.systemui" || it.id == app.packageName })
        }
    }
}

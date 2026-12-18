package com.focuslock.app

import android.app.KeyguardManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BreakAppsTest {
    private val app = RuntimeEnvironment.getApplication()

    @Test fun breakOverridesAllowlistUntilResume() = checkBreak(true)
    @Test fun breakOverridesBlocklistUntilExpiry() = checkBreak(false)

    private fun checkBreak(allowlist: Boolean) {
        val store = SoftStore(app)
        val permanent = "example.social"
        val temporary = "example.video"
        val regular = if (allowlist) setOf("example.mail") else setOf(permanent, temporary)
        assertTrue(EmergencyBreaks.current(app).blockedApps.isEmpty())
        assertTrue(EmergencyBreaks.configure(app, true, 5, 3, setOf(permanent, app.packageName)))
        store.start(20 * Rule.MINUTE, regular, setOf("example.com"), true, allowlist, false)
        val id = store.sessionId()
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        val controller = Robolectric.buildService(SoftBlocker::class.java).create()
        val service = controller.get()
        fun blocked(pkg: String): Boolean {
            service.onInterrupt()
            val node = AccessibilityNodeInfo().apply { packageName = pkg }
            val window = AccessibilityWindowInfo().apply {
                shadowOf(this).setType(AccessibilityWindowInfo.TYPE_APPLICATION)
                shadowOf(this).setFocused(true)
                shadowOf(this).setRoot(node)
            }
            shadowOf(service).setWindows(listOf(window))
            SoftBlocker.refreshDeadlineNotice()
            shadowOf(service).setWindows(emptyList())
            return ReflectionHelpers.getField<BlockCover?>(service, "cover")?.appPackage == pkg
        }
        try {
            service.onServiceConnected()
            assertTrue(blocked(temporary))
            assertTrue(EmergencyBreaks.begin(app, id))
            assertFalse(EmergencyBreaks.configure(app, true, 5, 3, emptySet()))
            assertFalse(blocked(temporary))
            assertTrue(blocked(permanent))
            assertFalse(blocked(app.packageName))
            assertEquals(regular, store.read().apps)
            if (allowlist) assertTrue(EmergencyBreaks.resume(app, id))
            else ShadowSystemClock.advanceBy(Duration.ofMinutes(5))
            assertTrue(blocked(temporary))
            assertTrue(blocked(permanent))
        } finally {
            controller.destroy()
        }
    }
}

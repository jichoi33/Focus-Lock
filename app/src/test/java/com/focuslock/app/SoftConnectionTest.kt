package com.focuslock.app

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.os.Looper
import android.provider.Settings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SoftConnectionTest {
    private val app = RuntimeEnvironment.getApplication()
    private val component = ComponentName(app, SoftBlocker::class.java)
    private val notices = app.getSystemService(NotificationManager::class.java)

    private fun selectService(on: Boolean) {
        val id = component.flattenToString()
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            if (on) "other/.Example:$id" else "other/.Example:${id}Extra")
    }

    private fun softNotification() = notices.activeNotifications.single {
        it.notification.channelId == LockNotifications.SOFT_CHANNEL
    }.notification.extras

    @Test fun exactSwitchAndServiceLabel() {
        val manager = app.packageManager
        assertEquals("Focus Lock", manager.getServiceInfo(component, 0).loadLabel(manager).toString())
        selectService(false)
        assertFalse(SoftBlocker.enabled(app))
        selectService(true)
        assertTrue(SoftBlocker.enabled(app))
        assertFalse(SoftBlocker.isConnected())
    }

    @Test fun rebindRestoresTheSameSessionAndTurningOffWarnsImmediately() {
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        val store = SoftStore(app)
        store.start(4 * 60 * Rule.MINUTE, setOf("example.chat"), emptySet(), false, true, true)
        val id = store.sessionId()
        val original = store.read()
        selectService(true)
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        fun state() = activity.get().snapshot!!
        try {
            assertEquals(SoftConnection.Connecting, state().softConnection)
            val main = shadowOf(Looper.getMainLooper())
            main.idleFor(Duration.ofMillis(SoftBlocker.CONNECTION_GRACE_MS / 2))
            activity.get().refreshHard()
            main.idleFor(Duration.ofMillis(SoftBlocker.CONNECTION_GRACE_MS / 2 + 100))
            assertEquals(SoftConnection.Disconnected, state().softConnection)
            assertTrue(state().softConnection.instructions().contains("off and back on"))

            repeat(2) { cycle ->
                selectService(true)
                val service = Robolectric.buildService(SoftBlocker::class.java).create()
                try {
                    service.get().onServiceConnected()
                    assertEquals(SoftConnection.Connected, state().softConnection)
                    assertEquals(id, state().softSessionId)
                    assertEquals(original.timer.elapsedEnd, state().soft.timer.elapsedEnd)
                    assertEquals(original.apps, state().soft.apps)
                    assertTrue(state().soft.allowlist && state().soft.allowBrowserTabs)
                    assertEquals("Soft Lock", softNotification().getString(Notification.EXTRA_TITLE))
                    if (cycle == 0) {
                        selectService(false)
                        service.get().onUnbind(android.content.Intent())
                        assertEquals(SoftConnection.Off, state().softConnection)
                        assertTrue(state().softConnection.instructions().contains("turn on"))
                        assertEquals("Blocking paused", softNotification().getString(Notification.EXTRA_TITLE))
                        assertTrue(softNotification().getString(Notification.EXTRA_TEXT)!!.contains("is off"))
                    }
                } finally {
                    service.destroy()
                }
            }
        } finally {
            activity.pause().stop().destroy()
        }
    }
}

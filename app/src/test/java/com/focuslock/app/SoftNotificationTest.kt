package com.focuslock.app

import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SoftNotificationTest {
    @Test fun galaxyUsesOrdinaryTimerAndCompletionWithoutModeAccess() {
        ShadowBuild.setManufacturer("Samsung")
        val app = RuntimeEnvironment.getApplication()
        val permissions = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        assertFalse(permissions.requestedPermissions.orEmpty().contains(android.Manifest.permission.ACCESS_NOTIFICATION_POLICY))
        val manager = app.getSystemService(NotificationManager::class.java)
        val store = SoftStore(app)
        app.getSharedPreferences("soft_grayscale", 0).edit().putBoolean("enabled", true).apply()
        store.start(5 * Rule.MINUTE, emptySet(), emptySet(), false, true, false)
        LockNotifications.showSoft(app, store.read())
        val timer = manager.activeNotifications.single()
        assertTrue(timer.isOngoing)
        assertEquals("Soft Lock", timer.notification.extras.getString(Notification.EXTRA_TITLE))
        assertNull(timer.notification.extras.getString(Notification.EXTRA_TEXT))
        ShadowSystemClock.advanceBy(Duration.ofMinutes(5))
        LockNotifications.showSoft(app, store.read())
        store.checkCompletion(SessionClock(app), SessionCompletion(app))
        val result = manager.activeNotifications.single().notification
        assertEquals("Soft Lock complete", result.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(app.getString(R.string.completion_message), result.extras.getString(Notification.EXTRA_TEXT))
        assertNull(manager.getNotificationChannel("grayscale_routines"))
    }
}

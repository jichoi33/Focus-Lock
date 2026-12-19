package com.focuslock.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Looper
import android.provider.Settings
import android.service.notification.Condition
import android.service.notification.ZenDeviceEffects
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowNotificationManager
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

// Robolectric stores and parcels rules but does not implement condition changes.
@Implements(NotificationManager::class)
class ModeNotifications : ShadowNotificationManager() {
    companion object {
        var last: Condition? = null
    }

    @Implementation
    fun setAutomaticZenRuleState(id: String, condition: Condition) {
        assertEquals(getAutomaticZenRule(id)!!.conditionId, condition.id)
        last = condition
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [ModeNotifications::class])
class SoftGrayscaleTest {
    private val app = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val store = SoftStore(app)

    private fun enable() {
        shadowOf(manager).setNotificationPolicyAccessGranted(true)
        assertTrue(SoftGrayscale.configure(app, true))
        assertFalse(SoftGrayscale.shouldOffer(app))
    }

    private fun assertActive(active: Boolean) {
        assertEquals(if (active) Condition.STATE_TRUE else Condition.STATE_FALSE,
            ModeNotifications.last?.state)
    }

    @Test fun opensAccessForTheInstalledPackageDirectly() {
        val launches = mutableListOf<Intent>()
        SoftGrayscale.openAccessSettings(app.packageName) { launches.add(it) }
        val details = launches.single()
        assertEquals("android.settings.NOTIFICATION_POLICY_ACCESS_DETAIL_SETTINGS", details.action)
        assertEquals("package:${app.packageName}", details.dataString)
    }

    @Test fun opensTheAccessListWhenTheAppPageIsMissingOrRestricted() {
        for (failure in listOf(ActivityNotFoundException(), SecurityException())) {
            val attempts = mutableListOf<Intent>()
            SoftGrayscale.openAccessSettings(app.packageName) {
                attempts.add(it)
                if (attempts.size == 1) throw failure
            }
            assertEquals(2, attempts.size)
            assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, attempts.last().action)
            assertNull(attempts.last().data)
        }
    }

    @Test fun galaxySignalsOnlyTransitionsAndStopsAtExpiry() {
        ShadowBuild.setManufacturer("samsung")
        fun signal() = manager.activeNotifications.singleOrNull {
            it.notification.extras.getString(Notification.EXTRA_TEXT)?.startsWith("Soft Lock ") == true
        }?.notification?.extras?.getString(Notification.EXTRA_TEXT)
        assertFalse(SoftGrayscale.shouldOffer(app))
        assertFalse(SoftGrayscale.hasAccess(app))
        assertNull(signal())
        store.start(5 * Rule.MINUTE, emptySet(), emptySet(), false, true, false)
        SoftGrayscale.started(app)
        assertFalse(SoftGrayscale.hasAccess(app))
        assertEquals("Soft Lock started", signal())
        assertEquals(LockNotifications.SOFT_CHANNEL, manager.activeNotifications.single().notification.channelId)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(4))
        LockNotifications.showSoft(app, store.read())
        assertNull(signal())
        assertTrue(manager.activeNotifications.single().isOngoing)
        manager.cancelAll()
        SoftGrayscale.sync(app)
        assertNull(signal())
        ShadowSystemClock.advanceBy(Duration.ofMinutes(5))
        SoftGrayscale.sync(app)
        assertEquals("Soft Lock ended", signal())
        assertEquals("focus_completion", manager.activeNotifications.single().notification.channelId)
        LockNotifications.showCompletion(app, SessionCompletion.SOFT)
        assertNull(signal())
        manager.cancelAll()
        SoftGrayscale.sync(app)
        assertNull(signal())
    }

    @Test fun galaxyStopsAtEarlyTestEndDespiteOldOptOut() {
        SoftGrayscale.configure(app, false)
        ShadowBuild.setManufacturer("Samsung")
        val controller = Robolectric.buildService(SoftBlocker::class.java).create()
        try {
            controller.get().onServiceConnected()
            assertTrue(SoftBlocker.startTest(emptySet(), emptySet(), false, true, false))
            fun signal() = manager.activeNotifications.single {
                it.notification.extras.getString(Notification.EXTRA_TEXT)?.startsWith("Soft Lock ") == true
            }.notification.extras.getString(Notification.EXTRA_TEXT)
            assertEquals("Soft Lock started", signal())
            SoftBlocker.endTest()
            assertEquals("Soft Lock ended", signal())
            assertEquals("grayscale_routines", manager.activeNotifications.single().notification.channelId)
        } finally {
            controller.destroy()
        }
    }

    @Test fun galaxyCompletionBeforeAlarmAndHardRepostDoNotRepeatSignals() {
        ShadowBuild.setManufacturer("Samsung")
        store.start(5 * Rule.MINUTE, emptySet(), emptySet(), false, true, false)
        SoftGrayscale.started(app)
        manager.cancelAll()
        ShadowSystemClock.advanceBy(Duration.ofMinutes(5))
        store.checkCompletion(SessionClock(app), SessionCompletion(app))
        SoftGrayscale.sync(app)
        assertEquals("Soft Lock ended", manager.activeNotifications.single().notification.extras.getString(Notification.EXTRA_TEXT))
        store.start(5 * Rule.MINUTE, emptySet(), emptySet(), false, true, false)
        SoftGrayscale.started(app)
        LockNotifications.showCompletion(app, SessionCompletion.HARD or SessionCompletion.SOFT)
        assertFalse(manager.activeNotifications.any { it.notification.extras.getString(Notification.EXTRA_TEXT) == "Soft Lock ended" })
        assertTrue(SoftGrayscale.needsSignal(app, false))
    }

    @Test fun galaxyUpdateFinishesAnOlderRoutine() {
        ShadowBuild.setManufacturer("Samsung")
        app.getSharedPreferences("soft_grayscale", 0).edit().putBoolean("routine_started", true).apply()
        SoftGrayscale.sync(app)
        assertEquals("Grayscale stop", manager.activeNotifications.single().notification.extras.getString(Notification.EXTRA_TEXT))
        assertFalse(SoftGrayscale.needsSignal(app, false))
    }

    @Test fun galaxyRetiresOldModeWithoutLosingRoutineSignals() {
        enable()
        store.start(5 * Rule.MINUTE, emptySet(), emptySet(), false, true, false)
        SoftGrayscale.started(app)
        assertActive(true)
        ShadowBuild.setManufacturer("Samsung")
        assertFalse(SoftGrayscale.sync(app))
        assertActive(false)
        assertTrue(manager.activeNotifications.any { it.notification.channelId == LockNotifications.SOFT_CHANNEL })
        assertTrue(shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.any {
            it.triggerAtMs == store.read().timer.elapsedEnd
        })
    }

    @Test fun galaxyRetriesAfterNotificationsAreAllowed() {
        ShadowBuild.setManufacturer("Samsung")
        shadowOf(manager).setNotificationsEnabled(false)
        store.start(5 * Rule.MINUTE, emptySet(), emptySet(), false, true, false)
        SoftGrayscale.started(app)
        assertFalse(manager.activeNotifications.any { it.notification.channelId == LockNotifications.SOFT_CHANNEL })
        shadowOf(manager).setNotificationsEnabled(true)
        SoftGrayscale.sync(app)
        assertTrue(manager.activeNotifications.any { it.notification.channelId == LockNotifications.SOFT_CHANNEL })
    }

    @Test fun permissionAndOptInAreIndependent() {
        assertTrue(SoftGrayscale.shouldOffer(app))
        assertFalse(SoftGrayscale.hasAccess(app))
        assertFalse(SoftGrayscale.configure(app, false))
        assertFalse(SoftGrayscale.shouldOffer(app))
        shadowOf(manager).setNotificationPolicyAccessGranted(true)
        assertFalse(SoftGrayscale.sync(app))
        assertTrue(manager.automaticZenRules.isEmpty())
    }

    @Test fun onlyChangesGrayscaleAndRespectsSystemRemoval() {
        enable()
        assertActive(false)
        val (id, rule) = manager.automaticZenRules.entries.single()
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, rule.interruptionFilter)
        assertEquals(ZenDeviceEffects.Builder().setShouldDisplayGrayscale(true).build(), rule.deviceEffects)
        assertEquals(app.packageName, rule.conditionId.authority)
        assertTrue(app.packageManager.getActivityInfo(rule.configurationActivity!!, 0).enabled)
        assertTrue(manager.removeAutomaticZenRule(id))
        assertFalse(SoftGrayscale.sync(app))
        assertTrue(manager.automaticZenRules.isEmpty())
    }

    @Test fun neverActivatesAModeWithChangedNotificationFilters() {
        enable()
        val (id, rule) = manager.automaticZenRules.entries.single()
        rule.interruptionFilter = NotificationManager.INTERRUPTION_FILTER_NONE
        assertTrue(manager.updateAutomaticZenRule(id, rule))
        store.start(5 * Rule.MINUTE, emptySet(), emptySet(), false, true, false)
        assertFalse(SoftGrayscale.sync(app))
        assertActive(false)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_NONE,
            manager.getAutomaticZenRule(id)!!.interruptionFilter)
    }

    @Test fun extensionAndBreakKeepTheModeUntilTheNewDeadlineEvenAfterDisconnect() {
        enable()
        assertTrue(EmergencyBreaks.configure(app, true, 1, 1, emptySet()))
        val service = Robolectric.buildService(SoftBlocker::class.java).create()
        try {
            service.get().onServiceConnected()
            store.start(5 * Rule.MINUTE, setOf("example.chat"), emptySet(), false, false, false)
            shadowOf(Looper.getMainLooper()).idle()
            assertActive(true)
            val id = store.sessionId()
            assertTrue(EmergencyBreaks.begin(app, id))
            assertActive(true)
            val end = store.read().timer.elapsedEnd
            assertTrue(store.extend(SoftExtension.ONE_HOUR, id, end))
            shadowOf(Looper.getMainLooper()).idle()
            val deadline = store.read().timer.elapsedEnd
            assertTrue(shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.any {
                it.triggerAtMs == deadline && it.getType() == AlarmManager.ELAPSED_REALTIME_WAKEUP
            })
        } finally {
            service.destroy()
        }
        assertActive(true)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(5))
        AlarmReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertActive(true)
        ShadowSystemClock.advanceBy(Duration.ofHours(1))
        AlarmReceiver().onReceive(app, Intent("com.focuslock.app.BOUNDARY"))
        assertActive(false)
    }

    @Test fun testCanEndEarlyAndTurningOffRestoresColorImmediately() {
        enable()
        val service = Robolectric.buildService(SoftBlocker::class.java).create()
        try {
            service.get().onServiceConnected()
            assertTrue(SoftBlocker.startTest(emptySet(), emptySet(), false, true, false))
            assertActive(true)
            assertFalse(SoftGrayscale.configure(app, false))
            assertActive(false)
            enable()
            assertEquals(1, manager.automaticZenRules.size)
            assertActive(true)
            SoftBlocker.endTest()
            assertActive(false)
        } finally {
            service.destroy()
        }
    }
}

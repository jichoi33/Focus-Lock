package com.focuslock.app

import android.app.Notification
import android.os.SystemClock
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HardCountdownTest {
    @Suppress("DEPRECATION")
    @Test fun collapsedAndExpandedTimersUseTheSameRemainingTime() {
        val app = RuntimeEnvironment.getApplication()
        val duration = 28_925_000L
        val base = SystemClock.elapsedRealtime() + duration
        val notice = LockNotifications.timer(app, FocusService.CHANNEL, "Hard Lock",
            System.currentTimeMillis() + duration, false).build()
        assertTrue(notice.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(notice.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertNull(notice.extras.getCharSequence(Notification.EXTRA_TEXT))
        var collapsedBase: Long? = null
        for (body in listOf(notice.contentView, notice.bigContentView)) {
            val view = body.apply(app, FrameLayout(app))
            val timer = view.findViewById<Chronometer>(R.id.lock_remaining)
            assertTrue(timer.isCountDown)
            assertTrue(timer.base in (base - 999)..base)
            if (collapsedBase == null) collapsedBase = timer.base else assertEquals(collapsedBase, timer.base)
            assertEquals("Hard Lock", view.findViewById<TextView>(R.id.lock_title).text)
        }
    }
}

package com.focuslock.app

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w380dp-h820dp-xhdpi")
class ScheduleToggleTest {
    @get:org.junit.Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun softLockAllowsOnlyEnablingAnExistingSchedule() {
        val store = FocusStore(ui.activity)
        val off = Rule().apply {
            name = "Evening"
            enabled = false
            from = System.currentTimeMillis() + 60 * Rule.MINUTE
            to = from + 30 * Rule.MINUTE
        }
        ui.runOnIdle {
            store.put(off)
            SoftStore(ui.activity).start(120 * Rule.MINUTE, setOf("example.app"), emptySet(), false, false, false)
            ui.activity.refreshHard()
            ui.activity.openSchedules()
        }
        ui.onNode(isToggleable()).assertIsOff().assertIsEnabled()
        ui.onNodeWithText("Repeating lock").assertDoesNotExist()
        ui.runOnIdle {
            val activity = ui.activity
            shadowOf(activity.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
            shadowOf(activity.getSystemService(DevicePolicyManager::class.java)).setActiveAdmin(FocusAdmin.component(activity))
            ShadowAlarmManager.setCanScheduleExactAlarms(true)
            activity.refreshHard()
            activity.toggleSchedule(off.copy().apply { to += Rule.MINUTE })
            assertFalse(store.rules().single().enabled)
        }
        ui.onNode(isToggleable()).performClick()
        ui.runOnIdle {
            val activity = ui.activity
            val on = store.rules().single()
            assertTrue(on.enabled)
            assertTrue(on.sameScheduleWindow(off))
            activity.toggleSchedule(on)
            assertTrue(store.rules().single().enabled)
        }
        ui.onNode(isToggleable()).assertIsOn().assertIsNotEnabled()
    }
}

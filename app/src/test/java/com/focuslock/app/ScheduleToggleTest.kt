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

    private fun setupPermissions() {
        val activity = ui.activity
        shadowOf(activity.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        shadowOf(activity.getSystemService(DevicePolicyManager::class.java)).setActiveAdmin(FocusAdmin.component(activity))
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        activity.refreshHard()
    }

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
            setupPermissions()
            activity.toggleSchedule(off.copy().apply { to += Rule.MINUTE })
            assertFalse(store.rules().single().enabled)
        }
        ui.onNode(isToggleable()).performClick()
        ui.onNodeWithText("Enable schedule?").assertIsDisplayed()
        ui.onNodeWithText("until Soft Lock ends", substring = true).assertIsDisplayed()
        assertFalse(store.rules().single().enabled)
        ui.onNodeWithText("Cancel").performClick()
        ui.onNode(isToggleable()).assertIsOff().performClick()
        ui.onNodeWithText("Enable").performClick()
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

    @Test fun immediateActivationShowsFinalUnlockAndRechecksChanges() {
        val store = FocusStore(ui.activity)
        val now = System.currentTimeMillis()
        val off = Rule().apply {
            enabled = false
            from = now - 5 * Rule.MINUTE
            to = now + 30 * Rule.MINUTE
        }
        val next = Rule().apply { from = off.to; to = from + 60 * Rule.MINUTE }
        ui.runOnIdle {
            store.write(listOf(off, next))
            setupPermissions()
            ui.activity.openSchedules()
        }
        ui.onNode(isOff()).performClick()
        ui.onNodeWithText("Lock your phone now?").assertIsDisplayed()
        fun unlock() = ClockLabels.deadline(next.to, now, ui.activity.use24Hour, "Phone unlocks")
        ui.onNodeWithText(unlock(), substring = true).assertIsDisplayed()
        ui.runOnIdle {
            next.to += 10 * Rule.MINUTE
            store.put(next)
        }
        ui.onNodeWithText("Lock now").performClick()
        ui.onNodeWithText(unlock(), substring = true).assertIsDisplayed()
        ui.onNodeWithText("Cancel").performClick()
        assertFalse(store.rules().single { it.id == off.id }.enabled)
    }

    @Test fun hardLockOffersNotificationSettingsForIncomingCallsAndTexts() {
        ui.onNodeWithText(FocusMode.Hard.label).performClick()
        ui.waitForIdle()
        ui.runOnIdle {
            ui.activity.sheet = Sheet.Settings
        }
        ui.onNodeWithText("Incoming calls & texts").performClick()
        ui.onNodeWithText("Phone notifications").assertIsDisplayed()
        ui.onNodeWithText("Message notifications").assertIsDisplayed()
    }

    @Test fun activeScheduleShowsRemainingTime() {
        val now = System.currentTimeMillis()
        val rule = Rule().apply { from = now - Rule.MINUTE; to = now + 28_925_000L }
        ui.runOnIdle {
            FocusStore(ui.activity).write(listOf(rule))
            setupPermissions()
            ui.activity.openSchedules()
        }
        ui.onNodeWithText("08:02:", substring = true).assertIsDisplayed()
    }
}

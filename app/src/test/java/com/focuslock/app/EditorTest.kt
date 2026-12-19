package com.focuslock.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w380dp-h820dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorTest {
    @get:org.junit.Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun select(label: String, step: Int) {
        ui.onNodeWithContentDescription(label).performSemanticsAction(SemanticsActions.SetProgress) {
            it(step.toFloat())
        }
        ui.waitForIdle()
    }

    @Test fun galaxyGuideReplacesTheModeSwitch() {
        org.robolectric.shadows.ShadowBuild.setManufacturer("Samsung")
        ui.runOnIdle { ui.activity.sheet = Sheet.Settings }
        ui.onNodeWithText("Grayscale triggers").assertDoesNotExist()
        ui.onNodeWithText("Soft Lock grayscale").assertDoesNotExist()
        ui.onNodeWithText("Samsung Modes").performClick()
        for (keyword in listOf("Soft Lock started", "Soft Lock ended")) {
            ui.onNodeWithText(keyword).performScrollTo().performClick()
            val clipboard = ui.activity.getSystemService(android.content.ClipboardManager::class.java)
            assertEquals(keyword, clipboard.primaryClip!!.getItemAt(0).text.toString())
        }
        ui.onNodeWithText("Got it").performClick()
        ui.onNodeWithText("Samsung Modes").assertExists()
    }

    @Test fun otherPhonesDoNotShowSamsungInstructions() {
        org.robolectric.shadows.ShadowBuild.setManufacturer("Google")
        ui.runOnIdle { ui.activity.sheet = Sheet.Settings }
        ui.onNodeWithText("Samsung Modes").assertDoesNotExist()
        ui.onNodeWithText("Soft Lock grayscale").performClick()
        ui.onNodeWithText("Support varies by phone", substring = true).assertExists()
    }

    @Test fun durationUsesFiveMinuteStepsAndNeverZero() {
        ui.runOnIdle {
            ui.activity.softEditor.softDuration = DurationInput.of(60)
            ui.activity.sheet = Sheet.Duration
        }
        select("Hours", 0)
        ui.onNodeWithContentDescription("Minutes").assert(hasStateDescription("05"))
        select("Minutes", 10)
        ui.onNodeWithContentDescription("Minutes").assert(hasStateDescription("55"))
        ui.onNodeWithText("Apply").performClick()
        assertEquals(55, ui.activity.softEditor.softDuration.total)
    }

    @Test fun legacyMinutesArePreservedUntilChanged() {
        ui.runOnIdle {
            ui.activity.softEditor.softDuration = DurationInput.of(77)
            ui.activity.sheet = Sheet.Duration
        }
        ui.onNodeWithContentDescription("Minutes").assert(hasStateDescription("17"))
        ui.onNodeWithText("Apply").performClick()
        assertEquals(77, ui.activity.softEditor.softDuration.total)
    }

    @Test fun breakSwitchLabelIsClickableAndDailyLimitStillStepsByOne() {
        ui.runOnIdle { ui.activity.sheet = Sheet.Breaks }
        ui.onNodeWithText("Allow breaks").assertIsOn().performClick()
        ui.onNodeWithContentDescription("Minutes per break").assertDoesNotExist()
        ui.onNodeWithText("Allow breaks").assertIsOff().performClick()
        select("Minutes per break", 1)
        select("Breaks per day", 4)
        ui.onNodeWithText("Save").performClick()
        val breaks = EmergencyBreaks.current(ui.activity)
        assertEquals(10, breaks.minutes)
        assertEquals(4, breaks.limit)
    }

    @Test fun scheduleOnlyChangesTheEditedTime() {
        val draft = Rule().apply { days = 31; startMinute = 602; endMinute = 703 }
        ui.runOnIdle { ui.activity.editSchedule(draft) }
        ui.onNodeWithText("Ends at").performClick()
        ui.onNodeWithContentDescription("Minutes").assert(hasStateDescription("43"))
        select("Minutes", 2)
        ui.onNodeWithText("Apply").performClick()
        ui.onNodeWithText(ui.activity.timeLabel(670)).assertExists()
        ui.onNodeWithText(ui.activity.timeLabel(602)).assertExists()
    }
}

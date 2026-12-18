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

    @Test fun galaxyGuideWorksForExistingUsersWithoutChangingTheSwitch() {
        org.robolectric.shadows.ShadowBuild.setManufacturer("Samsung")
        ui.runOnIdle { ui.activity.sheet = Sheet.Settings }
        ui.onNodeWithText("Grayscale triggers").assertIsOff().performClick()
        ui.onNodeWithText("Enable grayscale triggers?").assertExists()
        ui.onNodeWithText("Create two routines yourself in Samsung", substring = true).assertExists()
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithText("Samsung routine setup").performClick()
        ui.onNodeWithText("Grayscale start", substring = true).assertExists()
        ui.onNodeWithText("Grayscale stop", substring = true).assertExists()
        ui.onNodeWithText("Got it").performClick()
        ui.onNodeWithText("Grayscale triggers").assertIsOff()
    }

    @Test fun otherPhonesDoNotShowSamsungInstructions() {
        org.robolectric.shadows.ShadowBuild.setManufacturer("Google")
        ui.runOnIdle { ui.activity.sheet = Sheet.Settings }
        ui.onNodeWithText("Samsung routine setup").assertDoesNotExist()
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

package com.focuslock.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w380dp-h820dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun openFromSoftLock() {
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Preview celebration").performScrollTo().performClick()
        ui.onNodeWithText("Soft Lock").assertIsDisplayed()
    }

    private fun checkHardLock() {
        ui.onNodeWithText("Hard Lock").assertIsDisplayed()
        ui.onNodeWithText("01:00:00").assertIsDisplayed()
        ui.mainClock.advanceTimeBy(1600)
        ui.onNodeWithText("Done").assertIsDisplayed()
    }

    @Test fun nextThenDone() {
        openFromSoftLock()
        ui.onNodeWithText("Next").performClick()
        checkHardLock()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithText("Preview celebration").assertExists()
    }

    @Test fun shortSwipeRecreatesTheCelebrationOnlyAfterSettling() {
        openFromSoftLock()
        val next = ui.onNodeWithText("Next")
        val original = next.fetchSemanticsNode().id
        ui.onRoot().performTouchInput {
            down(center)
            moveTo(center.copy(x = center.x * .8f), delayMillis = 120)
        }
        org.junit.Assert.assertEquals(original, next.fetchSemanticsNode().id)
        ui.onRoot().performTouchInput {
            advanceEventTime(300)
            up()
        }
        ui.onNodeWithText("Soft Lock").assertIsDisplayed()
        org.junit.Assert.assertNotEquals(original, next.fetchSemanticsNode().id)
    }

    @Test fun swipeBothWaysAndRepeat() {
        openFromSoftLock()
        repeat(2) {
            ui.onRoot().performTouchInput { swipeLeft() }
            checkHardLock()
            ui.onRoot().performTouchInput { swipeRight() }
            ui.onNodeWithText("Soft Lock").assertIsDisplayed()
            ui.onNodeWithText("24:00:00").assertIsDisplayed()
        }
    }
}

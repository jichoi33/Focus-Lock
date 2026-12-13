package com.focuslock.app

import androidx.activity.compose.setContent
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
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

    @Test fun shortSwipeKeepsTheSameScene() {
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
        org.junit.Assert.assertEquals(original, next.fetchSemanticsNode().id)
    }

    @Test fun incomingCelebrationWaitsThenRunsOnce() {
        val playback = mutableStateOf(CelebrationPlayback.Waiting)
        lateinit var progress: State<Float>
        var confirmations = 0
        ui.runOnUiThread {
            ui.activity.setContent {
                progress = rememberCelebrationEntrance(true, playback.value) { confirmations++ }
            }
        }
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        repeat(2) {
            ui.mainClock.advanceTimeBy(400)
            org.junit.Assert.assertEquals(0f, progress.value, 0f)
            ui.runOnIdle { playback.value = CelebrationPlayback.Playing }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            var previous = 0f
            repeat(22) {
                ui.mainClock.advanceTimeBy(100)
                org.junit.Assert.assertTrue(progress.value >= previous)
                previous = progress.value
            }
            org.junit.Assert.assertEquals(1f, progress.value, 0f)
            org.junit.Assert.assertEquals(it + 1, confirmations)
            ui.runOnIdle { playback.value = CelebrationPlayback.Leaving }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            ui.mainClock.advanceTimeBy(300)
            org.junit.Assert.assertEquals(1f, progress.value, 0f)
            ui.runOnIdle { playback.value = CelebrationPlayback.Waiting }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        }
        ui.mainClock.autoAdvance = true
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

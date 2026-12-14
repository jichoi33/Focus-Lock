package com.focuslock.app

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeSceneTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun motionPausesBehindDialogsAndResumesWithoutJumping() {
        val visible = mutableStateOf(false)
        lateinit var time: FloatState
        ui.runOnUiThread { ui.activity.setContent { time = rememberHomeTime(visible.value) } }
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        fun show(value: Boolean) {
            ui.runOnIdle { visible.value = value }
            Snapshot.sendApplyNotifications()
            ui.mainClock.advanceTimeBy(200)
        }
        try {
            show(true)
            assertTrue(time.floatValue > 0f)
            show(false)
            val paused = time.floatValue
            ui.mainClock.advanceTimeBy(5000)
            assertEquals(paused, time.floatValue, 0f)
            show(true)
            assertTrue(time.floatValue - paused in 0.01f..0.3f)
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun bothScenesMoveOnlyBetweenTheTimerAndControls() {
        val motion = HomeMotion()
        val width = 360
        val height = 700
        val top = 200
        val space = 300
        val sky = SkyClock.at(Instant.parse("2026-12-14T12:00:00Z"), ZoneOffset.UTC, emptyMap())
        val frame = LandscapeFrame(width.toFloat(), top.toFloat(), space.toFloat(), sky)
        val buffer = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(android.graphics.Canvas(buffer))
        val painter = CanvasDrawScope()
        fun render(soft: Float, seconds: Float): IntArray {
            buffer.eraseColor(0)
            painter.draw(Density(1f), LayoutDirection.Ltr, canvas, Size(width.toFloat(), height.toFloat())) {
                motion.draw(this, frame, soft, seconds)
            }
            return IntArray(height * width).also { buffer.getPixels(it, 0, width, 0, 0, width, height) }
        }
        for (soft in listOf(0f, .5f, 1f)) {
            val start = render(soft, 0f)
            val next = render(soft, 1f)
            val water = frame.shore.toInt() * width
            assertTrue((water until (top + space) * width).any { start[it] != next[it] })
            if (soft == 0f) assertTrue((top * width until water).any { start[it] != next[it] })
            assertTrue((0 until top * width).all { next[it] == 0 })
            assertTrue(((top + space) * width until next.size).all { next[it] == 0 })
            assertArrayEquals(start, render(soft, 0f))
        }
    }
}

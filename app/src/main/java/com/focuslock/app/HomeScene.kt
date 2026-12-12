package com.focuslock.app

import android.os.SystemClock
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

// Measured between the bottom of the clock and the first action on each page.
// Only the drawing layer observes these values. Scene placement cannot affect layout.
internal class LandscapeSpace {
    var top by mutableFloatStateOf(0f)
        private set
    var height by mutableFloatStateOf(0f)
        private set

    fun place(y: Float, available: Float) {
        top = y
        height = available
    }
}

internal val LocalLandscapeSpace = staticCompositionLocalOf<LandscapeSpace?> { null }

private data class LightCycle(val end: Long, val span: Long) {
    val interval get() = (span / 180).coerceIn(1000L, 60_000L)
    fun at(now: Long): Float = if (span <= 0L || end <= 0L) 0f
        else (1f - (end - now).toFloat() / span).coerceIn(0f, 1f)
}

private fun hardCycle(state: FocusSnapshot, activity: MainActivity): LightCycle {
    if (state.hard.active.isEmpty()) return LightCycle(0L, 0L)
    val end = state.hard.activeEnd()
    val last = activity.releaseAfter(state.hard, end, System.currentTimeMillis()).end
    if (last == 0L) return LightCycle(0L, 0L)
    val first = state.hard.active.minOf { if (it.rule.quick()) it.rule.from else it.start }
    return LightCycle(state.hardEndElapsed + (last - end), last - first)
}

@Composable
internal fun HomeScene(pager: PagerState, slots: List<LandscapeSpace>, state: FocusSnapshot,
                       activity: MainActivity, visible: Boolean, modifier: Modifier) {
    val dark = isSystemInDarkTheme()
    val hard = remember(state.hard) { hardCycle(state, activity) }
    val soft = LightCycle(state.soft.timer.elapsedEnd, state.softSceneSpan)
    // There is no frame clock running at rest. Sample only visible, live sessions.
    val now = produceState(SystemClock.elapsedRealtime(), hard, soft, visible) {
        if (visible) activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val tick = SystemClock.elapsedRealtime()
                value = tick
                val next = minOf(if (hard.end > tick) hard.interval else Long.MAX_VALUE,
                    if (soft.end > tick) soft.interval else Long.MAX_VALUE)
                if (next == Long.MAX_VALUE) break
                delay(next)
            }
        }
    }
    val valley = remember(dark) { FocusLandscape(dark) }
    Spacer(modifier.graphicsLayer().drawWithCache {
        onDrawBehind {
            val t = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
            val left = slots[FocusMode.Hard.ordinal]
            val right = slots[FocusMode.Soft.ordinal]
            val top = lerp(left.top, right.top, t)
            val gap = lerp(left.height, right.height, t)
            valley.paint(this, top, gap, t, hard.at(now.value), soft.at(now.value))
        }
    })
}

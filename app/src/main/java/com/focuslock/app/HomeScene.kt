package com.focuslock.app

import android.animation.ValueAnimator
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive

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

private data class Viewport(val top: Float, val gap: Float, val soft: Float)

@Composable
internal fun HomeScene(pager: PagerState, slots: List<LandscapeSpace>, visible: Boolean, modifier: Modifier) {
    val dark = isSystemInDarkTheme()
    val sky = rememberSky(visible)
    val valley = remember(dark) { FocusLandscape(dark) }
    val motion = remember { HomeMotion() }
    val viewport by remember(pager, slots) {
        derivedStateOf {
            val t = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
            val left = slots[FocusMode.Hard.ordinal]
            val right = slots[FocusMode.Soft.ordinal]
            Viewport(lerp(left.top, right.top, t), lerp(left.height, right.height, t), t)
        }
    }
    BoxWithConstraints(modifier) {
        val minimum = with(LocalDensity.current) { minimumLandscapeSpace.toPx() }
        val fits by remember(minimum, pager, slots) {
            derivedStateOf { viewport.gap >= minimum && viewport.top >= 0f }
        }
        val showScenery = fits && maxWidth <= maxHeight
        val seconds = rememberHomeTime(visible && showScenery)
        // The large panoramas and the sky are independent of the animation clock.
        Spacer(Modifier.matchParentSize().graphicsLayer().drawBehind {
            val view = viewport
            valley.paint(this, view.top, view.gap, view.soft, sky.value, movingWater = true)
        })
        if (showScenery) Canvas(Modifier.matchParentSize().graphicsLayer()) {
            val view = viewport
            val frame = LandscapeFrame(size.width, view.top, view.gap, sky.value)
            motion.draw(this, frame, view.soft, seconds.floatValue)
        }
    }
}

// Keep one phase across swipes and pauses. Never catch up for time spent in the background.
@Composable
internal fun rememberHomeTime(visible: Boolean): FloatState {
    val seconds = remember { mutableFloatStateOf(0f) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, visible) {
        if (!visible) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val motion = coroutineContext[MotionDurationScale]
            snapshotFlow { motion?.scaleFactor ?: 1f }.collectLatest { scale ->
                if (scale <= 0f || !ValueAnimator.areAnimatorsEnabled()) return@collectLatest
                var last = withInfiniteAnimationFrameMillis { it }
                while (isActive) {
                    // Slow scenery needs at most about 30 draws per second on a 60 Hz screen.
                    delay(24)
                    val now = withInfiniteAnimationFrameMillis { it }
                    seconds.floatValue = (seconds.floatValue + (now - last) / (1000f * scale)) % HomeMotion.PERIOD
                    last = now
                }
            }
        }
    }
    return seconds
}

package com.focuslock.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.util.lerp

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

@Composable
internal fun HomeScene(pager: PagerState, slots: List<LandscapeSpace>, visible: Boolean, modifier: Modifier) {
    val dark = isSystemInDarkTheme()
    val sky = rememberSky(visible)
    val valley = remember(dark) { FocusLandscape(dark) }
    Spacer(modifier.graphicsLayer().drawWithCache {
        onDrawBehind {
            val t = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
            val left = slots[FocusMode.Hard.ordinal]
            val right = slots[FocusMode.Soft.ordinal]
            val top = lerp(left.top, right.top, t)
            val gap = lerp(left.height, right.height, t)
            valley.paint(this, top, gap, t, sky.value)
        }
    })
}

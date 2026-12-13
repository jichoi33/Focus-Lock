package com.focuslock.app

import android.content.Context
import android.graphics.Canvas
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

// The accessibility overlay is a native View with no Activity or Compose lifecycle.
// Reuse the same renderer on its canvas. No animation, polling or delayed dismissal.
internal object BlockBackdrop {
    private val painter by lazy { CanvasDrawScope() }
    private val light by lazy { FocusLandscape(false) }
    private val night by lazy { FocusLandscape(true) }

    @JvmStatic fun prepare(context: Context) {
        if (SkySites.cached != null && LandscapeArt.current != null) return
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            SkySites.load(app)
            LandscapeArt.load(app)
        }
    }

    @JvmStatic fun draw(canvas: Canvas, width: Int, height: Int, free: Int, density: Float, dark: Boolean) {
        if (width <= 0 || height <= 0) return
        val sky = SkyClock.at(Instant.now(), ZoneId.systemDefault(), SkySites.cached.orEmpty())
        val valley = if (dark) night else light
        val space = free.coerceIn(0, height) * .93f
        painter.draw(Density(density), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas),
            Size(width.toFloat(), height.toFloat())) {
            valley.paint(this, height - space, space, 1f, sky)
        }
    }
}

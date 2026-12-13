package com.focuslock.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.dp
import kotlin.math.*

private val minSceneHeight = 88.dp
private const val TURN = 6.2831855f
private val ivory = Color(0xFFFFF8DC)

@Composable
internal fun CelebrationScene(soft: Boolean, time: State<Float>?, slot: LandscapeSpace, side: Boolean,
                              base: Color, modifier: Modifier) {
    val dark = isSystemInDarkTheme()
    val sky = rememberSky()
    val valley = remember(dark) { FocusLandscape(dark) }
    val lights = remember { FestivalLights() }
    Box(modifier.clipToBounds()) {
        // Keep the detailed landscape in its own layer. Only the lights animate.
        Spacer(Modifier.matchParentSize().graphicsLayer().drawWithCache {
            val fade = Brush.horizontalGradient(.74f to base.copy(alpha = 0f), 1f to base)
            onDrawBehind {
                val top = if (side) size.height * .1f else slot.top
                val height = if (side) size.height * .86f else slot.height
                // A narrow split window may only have room for the result and its button.
                val space = if (height >= minSceneHeight.toPx()) height else 0f
                valley.paint(this, top, space, if (soft) 1f else 0f, sky.value, wide = true)
                if (side) drawRect(fade)
            }
        })
        Canvas(Modifier.matchParentSize()) {
            val top = if (side) size.height * .1f else slot.top
            val height = if (side) size.height * .86f else slot.height
            if (height < minSceneHeight.toPx() || size.width <= 0f) return@Canvas
            val seconds = time?.value ?: 1.05f
            val unit = min(size.width / 1000f, height / 740f)
            val width = size.width / unit
            val depth = height / unit
            clipRect(top = top, bottom = top + height) {
                withTransform({ translate(0f, top); scale(unit, unit, Offset.Zero) }) {
                    lights.draw(this, width, depth, seconds, soft, dark)
                }
            }
        }
    }
}

private class FestivalLights {
    private val lamp = Path().apply {
        moveTo(-10f, 14f)
        cubicTo(-14f, 7f, -17f, -8f, -13f, -15f)
        quadraticTo(0f, -21f, 13f, -15f)
        cubicTo(17f, -8f, 14f, 7f, 10f, 14f)
        quadraticTo(0f, 18f, -10f, 14f)
        close()
    }
    private val paper = Brush.verticalGradient(
        listOf(Color(0xFFDC4247), Color(0xFFFF843B), Color(0xFFFFE48C)), -18f, 16f)
    private val flame = Brush.radialGradient(listOf(ivory, Color(0x00FFDE46)),
        center = Offset(0f, 10f), radius = 17f)
    private val seam = Path().apply {
        moveTo(-5f, -17f)
        quadraticTo(-8f, -7f, -4f, 12f)
        moveTo(5f, -17f)
        quadraticTo(8f, -7f, 4f, 12f)
    }
    private val seamWidth = Stroke(.9f)
    private val halo = Brush.radialGradient(listOf(Color(0xA8FFCC61), Color(0x00FFB436)),
        center = Offset.Zero, radius = 48f)
    private val gold = Color(0xFFFFAB42)
    private val ice = Color(0xFF92DFFF)
    private val iris = Color(0xFF4F52CB)

    fun draw(scope: DrawScope, w: Float, h: Float, time: Float, soft: Boolean, dark: Boolean) = with(scope) {
        val angle = time / 12f * TURN
        // The lanterns emerge from the far shore and drift upward at different depths.
        if (soft) {
            repeat(12) { i ->
                val travel = (time / 12f + i * .382f + .16f) % 1f
                val x = w * (.08f + (i * .227f) % .84f) + sin(angle + i * 3.1f) * 28f
                val y = h * (.665f - .56f * travel)
                val alpha = (sin(travel * PI).toFloat() * 1.95f).coerceIn(0f, 1f)
                val size = .81f + .52f * (i % 3) + .53f * travel
                withTransform({
                    translate(x, y)
                    rotate(6f * sin(angle * 2 + i), Offset.Zero)
                    scale(size, size, Offset.Zero)
                }) {
                    drawCircle(halo, 48f, Offset.Zero, alpha = alpha)
                    drawPath(lamp, paper, alpha)
                    drawPath(lamp, flame, alpha * (.82f + .16f * sin(angle * 9 + i)))
                    drawPath(seam, ivory, alpha * .38f, style = seamWidth)
                    drawOval(gold, Offset(-10f, 10f), Size(20f, 6f), alpha)
                    drawOval(ivory, Offset(-8f, 11f), Size(16f, 4f), alpha)
                    drawOval(ivory, Offset(-2f, 5f), Size(4f, 8f), alpha)
                }
                reflect(x, h, i, angle, gold, alpha * .64f)
            }
        } else {
            // Each bloom overlaps the next, even when the system requests a still scene.
            val blue = if (dark) ice else iris
            val warm = if (dark) gold else Color(0xFFEE8142)
            firework(Offset(.236f*w, .286f*h), 192f, time % 3f, blue)
            firework(Offset(.764f*w, .27f*h), 173f, (time + 2.22f) % 3f, warm)
            firework(Offset(.50f*w, .188f*h), 109f, (time + 1.2f) % 3f, if (dark) ivory else blue)
            repeat(6) { i ->
                val left = i % 2 == 0
                val age = (if (left) time else time + 2.22f) % 3f
                reflect(w * (if (left) .236f else .764f), h, i, angle, if (left) blue else warm,
                    (.55f - .25f * age).coerceAtLeast(0f))
            }
        }
        repeat(46) { i ->
            val t = (time / 6f + i * .618f) % 1f
            val center = Offset(w * ((i * .277f) % 1f) + 14 * sin(angle * 2 + i),
                h * (if (soft) .76f - .65f * t else .08f + .68f * t))
            val alpha = (.54f + .4f * sin(angle * 5 + i * 13f)) * sin(t * PI).toFloat()
            val radius = 2f + i % 4
            val color = if (!dark && soft) gold else ivory
            drawCircle(color, radius, center, alpha = alpha)
            if (i % 5 == 0) {
                val ray = Offset(0f, radius * 2.8f)
                drawLine(color, center - ray, center + ray, 2f, alpha = alpha)
                drawLine(color, center - Offset(ray.y, 0f), center + Offset(ray.y, 0f), 2f, alpha = alpha)
            }
        }
    }

    private fun DrawScope.reflect(x: Float, height: Float, index: Int, angle: Float, color: Color, alpha: Float) {
        val center = Offset(x + sin(angle * 3 + index) * 23f, height * (.738f + (index % 6) * .014f))
        val half = Offset(17f + cos(angle * 4 + index) * 10f, 0f)
        drawLine(color, center - half, center + half, 3f, StrokeCap.Round, alpha = alpha)
    }

}

// The bursts reuse the same launch directions and speeds at every frame.
private val sparks = Array(39) { i ->
    val outer = i < 24
    val angle = TURN * i / (if (outer) 24f else 15f) + .048f * sin(i * 2.83f)
    val speed = (if (outer) .90f else .47f) + .12f * cos(i * 2.51f) + .05f * sin(i * 4.22f)
    Offset(cos(angle), sin(angle)) * speed
}

// Fast expansion gives way to gravity. Separate trail lengths keep the sparks
// visible at different depths as they fall away from the center.
private fun DrawScope.firework(origin: Offset, radius: Float, age: Float, color: Color) {
    if (age >= 2.25f) return
    val t = age / 2.25f
    val flash = (1f - 2.5f * t).coerceAtLeast(0f)
    if (flash > 0f) {
        drawCircle(color, radius * .28f, origin, alpha = .20f * flash)
        drawCircle(ivory, radius * .036f, origin, alpha = flash)
    }
    val travel = 1f - (1f - t) * (1f - t) * (1f - t)
    val fall = t * t * radius * .62f
    for (i in sparks.indices) {
        val outer = i < 24
        val vector = sparks[i] * radius
        val head = origin + vector * travel + Offset(0f, fall)
        val trail = minOf(travel, (if (outer) .51f else .34f) * (1f - t))
        val tail = head - vector * trail - Offset(0f, fall * .34f)
        val strength = ((1f - t) * 1.65f).coerceAtMost(1f) * (.82f + .18f * cos(i + t * 28f))
        val tint = if (i % 5 == 1) ivory else color
        drawLine(tint, tail, head, 6.8f, StrokeCap.Round, alpha = .23f * strength)
        drawLine(tint, tail, head, 3.4f, StrokeCap.Round, alpha = strength)
        drawLine(ivory, tail + (head - tail) * .6f, head, 1.8f, StrokeCap.Round, alpha = strength * .78f)
        drawCircle(tint, 8f, head, alpha = .28f * strength)
        drawCircle(tint, if (outer) 4.4f else 3f, head, alpha = strength)
    }
}

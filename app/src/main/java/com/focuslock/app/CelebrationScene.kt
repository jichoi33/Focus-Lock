package com.focuslock.app

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalInspectionMode
import kotlin.math.*

private const val TURN = 6.2831855f
private val ivory = Color(0xFFFFF8DC)

@Composable
internal fun CelebrationScene(soft: Boolean, slot: LandscapeSpace, side: Boolean,
                              base: Color, modifier: Modifier) {
    val dark = isSystemInDarkTheme()
    val sky = rememberSky()
    val valley = remember(dark) { FocusLandscape(dark) }
    val lights = remember { FestivalLights() }
    val animate = !LocalInspectionMode.current && ValueAnimator.areAnimatorsEnabled()
    val time = if (animate) rememberInfiniteTransition(label = "Celebration").animateFloat(
        initialValue = 0f, targetValue = 12f,
        animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing)), label = "Lights"
    ) else null
    Box(modifier.clipToBounds()) {
        // Keep the detailed landscape in its own layer. Only the lights animate.
        Spacer(Modifier.matchParentSize().graphicsLayer().drawWithCache {
            val fade = Brush.horizontalGradient(.74f to base.copy(alpha = 0f), 1f to base)
            onDrawBehind {
                val top = if (side) size.height * .1f else slot.top
                val height = if (side) size.height * .86f else slot.height
                valley.paint(this, top, height, if (soft) 1f else 0f, sky.value, wide = true)
                if (side) drawRect(fade)
            }
        })
        Canvas(Modifier.matchParentSize()) {
            val top = if (side) size.height * .1f else slot.top
            val height = if (side) size.height * .86f else slot.height
            if (height <= 0f || size.width <= 0f) return@Canvas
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
        listOf(Color(0xFFEB6150), Color(0xFFFFAB51), Color(0xFFFFE9A1)), -18f, 16f)
    private val halo = Brush.radialGradient(listOf(Color(0xA8FFCC61), Color(0x00FFB436)),
        center = Offset.Zero, radius = 48f)
    private val gold = Color(0xFFFFAB42)
    private val ice = Color(0xFF92DFFF)
    private val iris = Color(0xFF6970E4)

    fun draw(scope: DrawScope, w: Float, h: Float, time: Float, soft: Boolean, dark: Boolean) = with(scope) {
        val angle = time / 12f * TURN
        // The lanterns emerge from the far shore and drift upward at different depths.
        if (soft) {
            repeat(10) { i ->
                val travel = (time / 12f + i * .382f + .16f) % 1f
                val x = w * (.09f + (i * .227f) % .79f) + sin(angle + i * 3.1f) * 28f
                val y = h * (.68f - .68f * travel)
                val alpha = (sin(travel * PI).toFloat() * 2.3f).coerceIn(0f, 1f)
                val size = .54f + .32f * (i % 3) + .35f * travel
                withTransform({
                    translate(x, y)
                    rotate(6f * sin(angle * 2 + i), Offset.Zero)
                    scale(size, size, Offset.Zero)
                }) {
                    drawCircle(halo, 48f, Offset.Zero, alpha = alpha)
                    drawPath(lamp, paper, alpha)
                    drawOval(ivory, Offset(-8f, 11f), androidx.compose.ui.geometry.Size(16f, 5f), alpha)
                    drawCircle(ivory, 3f, Offset(0f, 9f), alpha = alpha)
                }
                val glint = Offset(x, h * .735f + i * 5f)
                drawLine(ivory, glint - Offset(13f, 0f), glint + Offset(13f, 0f), 3f,
                    StrokeCap.Round, alpha = alpha * .72f)
            }
        } else {
            // Stagger the bursts so the foreground stays legible between them.
            val blue = if (dark) ice else iris
            firework(Offset(.26f*w, .32f*h), 175f, time % 4f, blue)
            firework(Offset(.73f*w, .25f*h), 150f, (time + 2.55f) % 4f, if (dark) ivory else gold)
            firework(Offset(.49f*w, .4f*h), 105f, (time + 1.16f) % 4f, if (dark) gold else blue)
        }
        repeat(46) { i ->
            val t = (time / 6f + i * .618f) % 1f
            val center = Offset(w * ((i * .277f) % 1f) + 14 * sin(angle * 2 + i),
                h * (if (soft) .76f - .65f * t else .08f + .68f * t))
            val alpha = (.54f + .4f * sin(angle * 5 + i * 13f)) * sin(t * PI).toFloat()
            val radius = 1.7f + i % 4
            val color = if (soft && !dark) gold else ivory
            drawCircle(color, radius, center, alpha = alpha)
            if (i % 5 == 0) {
                val ray = Offset(0f, radius * 2.8f)
                drawLine(color, center - ray, center + ray, 2f, alpha = alpha)
                drawLine(color, center - Offset(ray.y, 0f), center + Offset(ray.y, 0f), 2f, alpha = alpha)
            }
        }
    }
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
    repeat(43) { i ->
        val outer = i < 27
        val direction = TURN * i / (if (outer) 27f else 16f) + .048f * sin(i * 2.83f)
        val length = radius * ((if (outer) .90f else .47f) + .12f * cos(i * 2.51f) + .05f * sin(i * 4.22f))
        val vector = Offset(cos(direction) * length, sin(direction) * length)
        val head = origin + vector * travel + Offset(0f, fall)
        val trail = minOf(travel, (if (outer) .51f else .34f) * (1f - t))
        val tail = head - vector * trail - Offset(0f, fall * .34f)
        val strength = ((1f - t) * 1.65f).coerceAtMost(1f) * (.82f + .18f * cos(i + t * 28f))
        val tint = if (i % 4 == 1) ivory else color
        drawLine(tint, tail, head, 4.6f, StrokeCap.Round, alpha = .25f * strength)
        drawLine(tint, tail, head, 1.7f, StrokeCap.Round, alpha = .75f * strength)
        drawLine(ivory, (tail + head) * .5f, head, 1.8f, StrokeCap.Round, alpha = strength)
        drawCircle(tint, 7f, head, alpha = .24f * strength)
        drawCircle(tint, if (outer) 3.4f else 2.5f, head, alpha = strength)
    }
}

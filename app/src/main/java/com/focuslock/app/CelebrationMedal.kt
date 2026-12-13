package com.focuslock.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.*

@Composable
internal fun CelebrationMedal(soft: Boolean, time: State<Float>?, modifier: Modifier) {
    val dark = isSystemInDarkTheme()
    val art = remember(soft, dark) { MedalArt(soft, dark) }
    val entrance = remember(time) { Animatable(if (time == null) 1f else 0f) }
    LaunchedEffect(entrance) {
        if (time != null) entrance.animateTo(1f, tween(850, easing = LinearEasing))
    }
    Box(modifier) {
        if (time != null) Canvas(Modifier.fillMaxSize()) { art.rays(this, entrance.value) }
        // Keep the engraving and leaves in a separate layer from the moving highlights.
        Canvas(Modifier.fillMaxSize().graphicsLayer {
            val p = (entrance.value / .75f).coerceAtMost(1f)
            alpha = (.48f + p * 2.8f).coerceAtMost(1f)
            val s = 1f - (1f - p).pow(3) * .45f + .08f * sin(p * PI).toFloat()
            scaleX = s
            scaleY = s
        }) { art.draw(this) }
        Canvas(Modifier.fillMaxSize()) { art.lights(this, entrance.value, time?.value ?: 1.05f) }
    }
}

private class MedalArt(soft: Boolean, dark: Boolean) {
    private fun shape(data: String) = PathParser().parsePathString(data).toPath()
    private val ribbon = shape("M-34 25 L-54 66 Q-55 68 -52 68 L-34 65 L-25 79 Q-23 82 -22 79 L-3 40 Z")
    private val trim = shape("M-30 28 L-49 67 L-45 67 L-26 31 Z M-10 36 L-27 75 L-25 78 L-6 37 Z")
    private val sprig = shape("M-48 48 Q-92 26 -80 -22")
    private val leaf = shape("M0 0 Q-10 -11 0 -25 Q10 -11 0 0Z")
    private val star = shape("M-3 -28 Q0 -34 3 -28 L10 -14 L26 -11 Q33 -10 28 -5 L17 6 L19 22 Q20 29 14 26 L0 19 L-14 26 Q-20 29 -19 22 L-17 6 L-28 -5 Q-33 -10 -26 -11 L-10 -14Z")
    private val facets = shape("M0 -31 L10 -14 L0 0 Z M30 -9 L17 6 L0 0 Z M18 26 L0 19 L0 0 Z M-18 26 L-17 6 L0 0 Z M-30 -9 L-10 -14 L0 0 Z")
    private val glint = shape("M0 -1 Q.1 -.1 .8 0 Q.1 .1 0 1 Q-.1 .1 -.8 0 Q-.1 -.1 0 -1Z")
    private val disc = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset.Zero, 46f)) }
    private val shine = Brush.linearGradient(listOf(Color.Transparent, Color(0x8AFFFFFF), Color.Transparent),
        Offset(-12f, -5f), Offset(12f, 5f))
    private val accent = if (soft) Color(0xFFFFAD29) else Color(0xFF5DAEFF)
    private val glimmer = if (dark) Color(0xFFFFF4C7) else Color(0xFFFDA922)
    private val shade = if (soft) Color(0xFFD07613) else Color(0xFF335FC5)
    private val glow = Brush.radialGradient(listOf(accent.copy(if (dark) .28f else .3f), accent.copy(0f)),
        Offset.Zero, 70f)
    private val gold = Color(0xFFFFDF77)
    private val cream = Color(0xFFFFFCE6)
    private val edge = Brush.linearGradient(
        if (soft) listOf(gold, cream, accent, cream, accent)
        else listOf(Color(0xFF97DDFF), Color.White, Color(0xFF659CFF), Color.White, accent),
        Offset(-39f, -32f), Offset(41f, 36f))
    private val enamel = Brush.verticalGradient(if (soft) listOf(Color(0xFFFFDD63), Color(0xFFFC8C1C))
        else listOf(Color(0xFF75CCFF), Color(0xFF3953D1)), -40f, 40f)
    private val satin = Brush.verticalGradient(listOf(Color(0xFF1A369B), Color(0xFF497FFA), Color(0xFF2951CC)), 37f, 80f)
    private val laurel = Brush.verticalGradient(if (soft) listOf(Color(0xFFFFCB5B), Color(0xFFE2891B))
        else listOf(Color(0xFF84D4FF), Color(0xFF4479E5)), -40f, 44f)
    private val inlay = Brush.verticalGradient(listOf(cream, Color(0xFFFFF4B0), gold), -30f, 26f)

    private inline fun DrawScope.centered(block: DrawScope.() -> Unit) {
        val unit = min(size.width / 312f, size.height / 162f)
        withTransform({
            translate(center.x, center.y - 10f * unit)
            scale(unit, unit, Offset.Zero)
        }, block)
    }

    fun draw(scope: DrawScope) = scope.centered {
        drawCircle(glow, 70f, Offset.Zero)
        for (sign in -1..1 step 2) scale(sign.toFloat(), 1f, Offset.Zero) {
            drawPath(ribbon, satin)
            drawPath(trim, Color(0x55BADCFF))
            drawPath(sprig, laurel, style = Stroke(1.6f, cap = StrokeCap.Round))
            // Paired leaves follow the tangent of the stem from base to tip.
            for (i in 0..3) {
                val t = .14f + i * .21f
                val x = -48f - 88f * t + 56f * t * t
                val y = 48f - 44f * t - 26f * t * t
                translate(x, y) {
                    rotate(-105f + 24f * i, Offset.Zero) { drawPath(leaf, laurel) }
                    rotate(-32f + 23f * i, Offset.Zero) {
                        scale(.73f, .76f, Offset.Zero) { drawPath(leaf, laurel) }
                    }
                }
            }
            translate(-80f, -19f) { rotate(21f, Offset.Zero) { drawPath(leaf, laurel) } }
        }
        drawCircle(shade, 49f, Offset(0f, 3f))
        drawCircle(edge, 49f, Offset.Zero)
        drawCircle(Color.White, 47f, Offset.Zero, .75f, style = Stroke(1.4f))
        drawCircle(shade, 41f, Offset.Zero)
        drawCircle(enamel, 40f, Offset(0f, 1f))
        drawCircle(Color.White, 37f, Offset(0f, 1f), .45f, style = Stroke(1f))
        translate(top = 3f) { drawPath(star, shade, .88f) }
        drawPath(star, inlay)
        drawPath(facets, Color(0xFFEE9126), .45f)
        drawPath(star, cream, style = Stroke(1.5f))
    }

    fun rays(scope: DrawScope, progress: Float) = scope.centered {
        if (progress < 1f) {
            val p = 1f - (1f - progress).pow(3)
            repeat(18) { i ->
                val angle = ((i + .5f) * PI / 9).toFloat()
                val length = if (i % 2 == 0) 1f else .80f
                val tip = Offset((50f + 100f * p) * cos(angle), (46f + 19f * p) * sin(angle)) * length
                drawLine(if (i % 2 == 0) glimmer else accent, tip * (.53f + .47f * progress),
                    tip, 3f, StrokeCap.Round, alpha = 1f - progress)
            }
        }
    }

    fun lights(scope: DrawScope, progress: Float, seconds: Float) = scope.centered {
        val phase = seconds * (PI / 3).toFloat()
        val beam = (seconds % 4f - .65f) * 165f - 67f
        if (beam in -67f..67f) clipPath(disc) {
            translate(beam, 0f) { drawCircle(shine, 120f, Offset.Zero) }
        }
        repeat(10) { i ->
            val pulse = .5f + .5f * sin(phase * 3 + i * 2f)
            val sign = if (i % 2 == 0) -1f else 1f
            val origin = when (i / 2) {
                0 -> Offset(sign * 49f, -50f)
                1 -> Offset(sign * 112f, -21f)
                2 -> Offset(sign * 133f, 14f)
                3 -> Offset(sign * 99f, 51f)
                else -> Offset(sign * 34f, sign * 34f)
            }
            val point = origin + Offset(0f, if (i < 8) 4f * sin(phase + i) else 0f)
            val radius = (if (i in 4..7) 4f else 7f) * (.65f + pulse)
            val color = if (i >= 8) Color.White else if (i % 3 == 0) accent else glimmer
            translate(point.x, point.y) {
                scale(radius, radius, Offset.Zero) { drawPath(glint, color, (.5f + .5f * pulse) * progress) }
            }
        }
    }
}

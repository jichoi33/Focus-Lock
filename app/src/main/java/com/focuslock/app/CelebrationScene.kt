package com.focuslock.app

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.Composable
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val TURN = (2 * PI).toFloat()
private val ivory = Color(0xFFFFF7D9)
private val gold = Color(0xFFFFCC75)

@Composable
internal fun CelebrationScene(result: CompletedLock, base: Color, side: Boolean, modifier: Modifier) {
    val motion = !LocalInspectionMode.current && ValueAnimator.areAnimatorsEnabled()
    Box(modifier.clipToBounds()) {
        CelebrationArt(result, base, side, motion)
        if (motion) HorizonReveal(result.soft, base, side)
    }
}

// Open from the last light of the same valley, then release the transient layer.
// The title and Done action remain available during the entire reveal.
@Composable
private fun HorizonReveal(soft: Boolean, base: Color, side: Boolean) {
    var finished by remember(soft) { mutableStateOf(false) }
    if (finished) return
    val transition = remember(soft) { Animatable(0f) }
    val valley = remember { FocusLandscape(dark = true) }
    LaunchedEffect(soft) {
        transition.animateTo(1f, tween(1250))
        finished = true
    }
    Spacer(Modifier.fillMaxSize().graphicsLayer {
        val phase = transition.value
        alpha = 1f - phase
        scaleX = 1f + .12f * phase
        scaleY = scaleX
    }.drawWithCache {
        val clear = base.copy(alpha = 0f)
        val fade = if (side) Brush.horizontalGradient(.68f to clear, 1f to base)
            else Brush.verticalGradient(.66f to clear, .94f to base, 1f to base)
        onDrawBehind {
            valley.paint(this, size.height * .18f, size.height * .62f, if (soft) 1f else 0f, 1f, 1f)
            drawRect(fade)
        }
    })
}

@Composable
private fun CelebrationArt(result: CompletedLock, base: Color, side: Boolean, motion: Boolean) {
    val clock = if (motion) rememberInfiniteTransition(label = "Celebration").animateFloat(
        initialValue = 0f, targetValue = 12f,
        animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing)), label = "Scene time"
    ) else null
    val soft = result.soft
    val picture = painterResource(result.artwork)
    Image(picture, null, contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -.36f),
        modifier = Modifier.fillMaxSize().clipToBounds().drawWithCache {
            // Work in a 1000-unit viewport. Match the image crop so the light stays
            // on the sun and the water, including in landscape and split screen.
            val unit = size.width.coerceAtLeast(1f) / 1000f
            val height = size.height / unit
            val aspect = picture.intrinsicSize.height / picture.intrinsicSize.width
            val width = maxOf(1000f, height / aspect)
            val top = (height - width * aspect) * .32f
            val sun = Offset(500f + if (soft) .14f * width else 0f, top + width * if (soft) .55f else .44f)
            val light = Brush.radialGradient(listOf(ivory, gold.copy(alpha = .24f), gold.copy(alpha = 0f)),
                center = sun, radius = width * .19f)
            val fade = if (side) Brush.horizontalGradient(
                .66f to base.copy(alpha = 0f), .9f to base.copy(alpha = .48f), 1f to base)
            else Brush.verticalGradient(
                .68f to base.copy(alpha = 0f), .82f to base.copy(alpha = .18f),
                .94f to base.copy(alpha = .8f), 1f to base)
            val shade = Brush.verticalGradient(listOf(Color(0x66071232), Color.Transparent),
                endY = size.height * .15f)
            val shapes = SceneShapes()
            onDrawWithContent {
                drawContent()
                val time = clock?.value ?: 0f
                val angle = TURN * time / 12f
                withTransform({ scale(unit, unit, Offset.Zero) }) {
                    drawCircle(light, width * .19f, sun, alpha = .36f + .17f * cos(angle * 3))
                    if (soft) {
                        shapes.blossoms(this, height, angle)
                    } else {
                        val sky = minOf(height, 1300f)
                        firework(Offset(204f, sky * .187f), 171f, (time + .52f) % 4f, gold)
                        firework(Offset(794f, sky * .227f), 147f, (time + 3.23f) % 4f, Color(0xFFFFB9CE))
                        firework(Offset(624f, sky * .143f), 85f, (time + 1.65f) % 4f, Color(0xFF98FFF3))
                        shapes.stars(this, height, angle)
                    }
                    reflections(sun.x, top + width * .718f * aspect, width, angle)
                }
                drawRect(shade)
                drawRect(fade)
            }
        })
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

private fun DrawScope.reflections(x: Float, y: Float, width: Float, angle: Float) {
    repeat(13) { i ->
        val shimmer = sin(angle * 5 + i * 2.3f)
        val center = Offset(x + width * (.034f * cos(i * 4f) + .012f * shimmer),
            y + width * (i * .010f + .002f * sin(angle * 3 + i)))
        val half = Offset(width * (.014f + .009f * shimmer), 0f)
        drawLine(ivory, center - half, center + half, 2.5f, StrokeCap.Round, alpha = .42f + .35f * shimmer)
    }
}

private class SceneShapes {
    private val star = Path().apply {
        moveTo(0f, -1f)
        quadraticTo(.08f, -.08f, .8f, 0f)
        quadraticTo(.08f, .08f, 0f, 1f)
        quadraticTo(-.08f, .08f, -.8f, 0f)
        quadraticTo(-.08f, -.08f, 0f, -1f)
        close()
    }
    private val petal = Path().apply {
        moveTo(0f, 0f)
        cubicTo(-22f, -9f, -7f, -29f, 0f, -20f)
        cubicTo(9f, -30f, 17f, -8f, 0f, 0f)
        close()
    }
    private val wing = Path().apply {
        moveTo(0f, 0f)
        cubicTo(7f, -20f, 29f, -30f, 27f, -17f)
        quadraticTo(26f, -4f, 13f, 1f)
        cubicTo(29f, 7f, 12f, 26f, 4f, 12f)
        close()
    }

    fun stars(scope: DrawScope, height: Float, angle: Float) = with(scope) {
        repeat(24) { i ->
            val x = 38f + i * 137 % 931
            val y = height * (.06f + (i * 67 % 57) / 100f)
            val shine = .56f + .44f * cos(angle * (3 + i % 3) + i * 2.2f)
            val r = (if (i % 5 == 0) 15f else 7f) * shine
            withTransform({ translate(x, y); scale(r, r, Offset.Zero) }) {
                drawPath(star, ivory, alpha = shine)
            }
        }
    }

    fun blossoms(scope: DrawScope, height: Float, angle: Float) = with(scope) {
        // The petals turn edge-on as they drift. Fade before wrapping to the top.
        repeat(21) { i ->
            val t = (angle / TURN * (1 + i % 2) + i * .618f) % 1f
            val wave = angle * (2 + i % 3) + i * 3.3f
            val x = i * 193 % 1120 - 115f + t * 210f + 56f * sin(wave)
            val y = height * (.08f + t * .85f) + 18f * cos(wave)
            val size = .32f + .17f * (i % 5)
            val opacity = minOf(1f, t * 8f, (1f - t) * 8f)
            withTransform({
                translate(x, y)
                rotate(56f * cos(wave) + 360f * t, Offset.Zero)
                scale(size * (.2f + .8f * abs(sin(wave))), size, Offset.Zero)
            }) {
                drawPath(petal, if (i % 3 == 0) ivory else Color(0xFFFFBDD3), alpha = opacity)
                drawLine(Color(0xFFE87094), Offset.Zero, Offset(0f, -13f), 2.5f, alpha = opacity * .7f)
            }
        }
        repeat(26) { i ->
            val point = Offset(30f + i * 279 % 940 + 24f * cos(angle * 2 + i),
                height * (.23f + (i * 139 % 57) / 100f) + 35f * sin(angle * 3 + i))
            val light = .52f + .48f * sin(angle * (2 + i % 4) + i * 4f)
            drawCircle(gold, 11f, point, alpha = .29f * light)
            drawCircle(ivory, 3.8f, point, alpha = light)
        }
        butterfly(249f + 146f * sin(angle), height * (.245f + .08f * sin(angle * 2)) + 9f * sin(angle * 8),
            angle, 1.30f, Color(0xFFB22A59), Color(0xFFFFB056))
        butterfly(772f - 112f * sin(angle * 2), height * (.40f + .13f * cos(angle)) + 7f * sin(angle * 9),
            angle + 3f, .95f, Color(0xFF683583), Color(0xFFE1BCFF))
    }

    private fun DrawScope.butterfly(x: Float, y: Float, angle: Float, size: Float, edge: Color, fill: Color) {
        val spread = .61f + .39f * sin(34 * angle + 2f * sin(3 * angle))
        withTransform({
            translate(x, y)
            rotate(38f * cos(angle) + 14f * sin(angle * 4), Offset.Zero)
            scale(size, size, Offset.Zero)
        }) {
            for (side in -1..1 step 2) {
                withTransform({ scale(spread * side, 1f, Offset.Zero) }) {
                    drawPath(wing, edge)
                    withTransform({ scale(.82f, .83f, Offset.Zero) }) {
                        drawPath(wing, fill)
                        drawCircle(ivory, 3.4f, Offset(20f, -13f))
                    }
                }
            }
            drawLine(Color(0xFF552746), Offset(0f, -6f), Offset(0f, 11f), 3.6f, StrokeCap.Round)
        }
    }
}

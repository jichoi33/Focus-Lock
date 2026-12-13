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

internal const val ARRIVAL = .58f
private const val TURN = 6.2831855f
private val ivory = Color(0xFFFFF8D8)
private val ice = Color(0xFFA4F7FF)

@Composable
internal fun CelebrationScene(soft: Boolean, time: State<Float>?, entrance: State<Float>,
                              slot: LandscapeSpace, side: Boolean, base: Color, modifier: Modifier) {
    val dark = isSystemInDarkTheme()
    val sky = rememberSky()
    val valley = remember(dark) { FocusLandscape(dark) }
    val effects = remember { SceneEffects() }
    Box(modifier.clipToBounds()) {
        // Motion is layered above the same cached scene as the home timer.
        Spacer(Modifier.matchParentSize().graphicsLayer().drawWithCache {
            val fade = Brush.horizontalGradient(.76f to base.copy(alpha = 0f), 1f to base)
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
            if (height < 88.dp.toPx() || size.width <= 0f) return@Canvas
            val frame = LandscapeFrame(size.width, top, height, sky.value)
            clipRect(top = top, bottom = top + height) {
                effects.draw(this, frame, soft, time?.value ?: 1.35f, entrance.value)
            }
        }
    }
}

private class SceneEffects {
    private val wing = Path()
    private val trail = Path()
    private val veil = Path()
    private val aurora = Path()
    private val star = Path().apply {
        moveTo(0f, -1f)
        quadraticTo(.055f, -.06f, 1f, 0f)
        quadraticTo(.055f, .06f, 0f, 1f)
        quadraticTo(-.055f, .06f, -1f, 0f)
        quadraticTo(-.055f, -.06f, 0f, -1f)
    }
    private fun glow(color: Color) = Brush.radialGradient(
        0f to color, .26f to color.copy(.42f), 1f to color.copy(0f), center = Offset.Zero, radius = 1f)
    private val sunbeam = glow(Color(0xFFFFCE64))
    private val blueGlow = glow(Color(0xFF69E4FF))
    private val whiteGlow = glow(Color.White)
    private val seaLight = Brush.verticalGradient(
        listOf(ice.copy(0f), ice.copy(.12f), Color(0xFF6FEDD8), ice.copy(0f)), -1f, .10f)

    fun draw(scope: DrawScope, f: LandscapeFrame, soft: Boolean, seconds: Float, opening: Float) = with(scope) {
        val phase = seconds * TURN / 12f
        val arrival = (opening / ARRIVAL).coerceAtMost(1f)
        val pulse = (1f - abs(opening - ARRIVAL) * 3.1f).coerceAtLeast(0f)
        if (soft) {
            val warm = f.daylight > .38f
            val center = Offset(f.body.x.coerceIn(size.width * .19f, size.width * .81f), f.shore)
            radiance(center, 156f * f.unit, if (warm) sunbeam else blueGlow, .18f + pulse * .7f)
            if (pulse > 0f) {
                // Let the light fan out once across the water when the flock takes off.
                val radius = size.width * .43f * ((opening - .31f) / .69f).coerceIn(0f, 1f)
                val y = f.shore + .18f * f.space
                val tint = if (warm) ivory else ice
                drawOval(tint, Offset(center.x - radius, y - .18f * radius),
                    Size(radius * 2f, radius * .36f), pulse * .92f, Stroke(2.1f * f.unit))
                repeat(18) { i ->
                    val a = i * TURN / 18f
                    val r = radius * (.72f + .3f * sin(6f * i))
                    val x = center.x + r * cos(a)
                    val height = y + .16f * r * sin(a) - .07f * f.space * pulse * abs(sin(11f * i))
                    val scale = f.unit * (2f + (i % 4)) * pulse
                    withTransform({ translate(x, height); scale(scale, scale, Offset.Zero) }) {
                        drawPath(star, tint, pulse)
                    }
                }
            }
            val drift = sin(phase) * size.width * .06f
            withTransform({ translate(drift, 0f) }) {
                veil.reset()
                veil.moveTo(-.1f * size.width, f.top + f.space * .16f)
                veil.quadraticTo(.17f * size.width, f.top + f.space * .28f, .48f * size.width, f.top + f.space * .29f)
                veil.quadraticTo(.16f * size.width, f.top + f.space * .3f, -.1f * size.width, f.top + f.space * .18f)
                veil.close()
                drawPath(veil, ivory, .09f + f.daylight * .12f)
            }
            birds(f, phase, arrival)
            ripples(f, center.x, phase, arrival, if (warm) ivory else ice)
        } else {
            northernLights(f, phase, arrival)
            summit(f, phase, arrival, pulse)
        }
        // Moving highlights stay in the water, below the coast and clear of the action.
        repeat(48) { i ->
            val y = f.shore + f.space * (.015f + .26f * ((i * .317f) % 1f))
            val x = size.width * ((i * .618f) % 1f) + 8f * f.unit * sin(phase * 2 + i)
            val intensity = .5f + .5f * sin(phase * 3 + i * 7f)
            val half = (2 + 9 * intensity) * f.unit
            drawLine(if (soft) ivory else ice, Offset(x - half, y), Offset(x + half, y),
                f.unit, StrokeCap.Round, alpha = intensity * .78f)
        }
    }

    private fun DrawScope.radiance(p: Offset, r: Float, brush: Brush, strength: Float) {
        withTransform({ translate(p.x, p.y); scale(r, r, Offset.Zero) }) {
            drawCircle(brush, 1f, Offset.Zero, alpha = strength)
        }
    }

    private fun DrawScope.birds(f: LandscapeFrame, phase: Float, arrival: Float) {
        val ink = if (f.daylight > .27f) Color(0xFF172D53) else Color(0xFFFFF3CC)
        // The flock lifts from behind the ridge, then glides. The two wings flex
        // around the body at different rates for nearby and distant swifts.
        repeat(8) { i ->
            val depth = i / 7f
            val p = ((arrival - (1f - depth) * .38f) / .62f).coerceIn(0f, 1f)
            if (p == 0f) return@repeat
            val lift = 1f - (1f - p) * (1f - p)
            // A new flock enters from the valley as the last birds leave the frame.
            val travel = ((phase / TURN + .39f - depth * .16f) % 1f - .32f)
            val flight = (travel + .32f)
            val opacity = (min(flight, 1f - flight) * 6f).coerceIn(0f, 1f)
            val x = size.width * (.19f + (.09f + depth * .6f + .61f * travel) * lift)
            val y = f.top + f.space * (.422f - lift * (.108f + .204f * depth + .19f * travel)
                + .018f * sin(phase * 2 - i * .64f) + .017f * sin(i * 2.63f))
            val span = f.unit * (3.2f + 11.1f * depth * depth) * (.5f + lift * .5f)
            val beat = sin(phase * (12 + i % 3) + i * 2.4f)
            val tip = -.54f - .68f * beat
            val bend = -.59f - .18f * beat
            wing.reset()
            wing.moveTo(-1f, tip)
            wing.quadraticTo(-.52f, bend, -.06f, -.12f)
            wing.lineTo(.02f, -.25f)
            wing.lineTo(.08f, -.13f)
            wing.quadraticTo(.56f, bend - .12f, 1f, tip * .83f)
            wing.quadraticTo(.64f, .01f, .13f, .05f)
            wing.lineTo(.02f, .51f)
            wing.lineTo(-.03f, .16f)
            wing.lineTo(-.26f, .48f)
            wing.lineTo(-.12f, .04f)
            wing.quadraticTo(-.61f, -.01f, -1f, tip)
            wing.close()
            withTransform({
                translate(x, y)
                rotate(28f + 18f * sin(phase + i * 5f), Offset.Zero)
                scale(span, span, Offset.Zero)
            }) { drawPath(wing, ink, opacity * p * (.62f + .38f * depth)) }
        }
    }

    private fun DrawScope.ripples(f: LandscapeFrame, x: Float, phase: Float, arrival: Float, tint: Color) {
        val y = f.shore + f.space * .18f
        val line = Stroke(.96f * f.unit)
        repeat(4) { i ->
            val t = (phase / TURN * 2 + i * .25f) % 1f
            val width = (.03f + .49f * t) * size.width
            val height = (.006f + t * .094f) * f.space
            val alpha = arrival * sin(PI * t).toFloat() * .89f
            repeat(2) { j ->
                drawArc(tint, j * 180f + 8f + 6f * sin(phase + i), 156f, false,
                    Offset(x - width, y - height), Size(2 * width, 2 * height), alpha, line)
            }
        }
    }

    private fun DrawScope.northernLights(f: LandscapeFrame, phase: Float, arrival: Float) {
        if (f.daylight >= 1f) return
        // Sweep translucent ribbons above the left ridge. Their endpoints soften into the sky.
        val strength = (1f - f.daylight) * arrival
        withTransform({ translate(0f, f.top + f.space * .348f); scale(size.width, f.space * .35f, Offset.Zero) }) {
            repeat(16) { i ->
                val offset = .021f * i
                val crest = -.62f + .13f * sin(phase + offset * 7f)
                val tail = .1f * sin(2 * phase + i * .08f)
                aurora.reset()
                aurora.moveTo(-.03f, -.24f - offset)
                aurora.cubicTo(.24f, .15f - offset, .31f, crest - .36f, .86f, -.72f + tail)
                aurora.cubicTo(.34f, crest - .04f, .21f, .38f - offset, -.03f, -.18f - offset)
                aurora.close()
                drawPath(aurora, seaLight, strength * .056f)
            }
        }
    }

    private fun DrawScope.summit(f: LandscapeFrame, phase: Float, arrival: Float, pulse: Float) {
        val a = Offset(size.width * .064f, f.shore - f.ridgeHeight * .465f)
        val c = f.summit
        // Bend the flight under the sun or moon as it crosses the middle of the arc.
        val t = ((f.body.x - a.x) / (c.x - a.x)).coerceIn(0f, 1f)
        val weight = 2f * t * (1f - t)
        val clearance = f.body.y + 32f * f.unit
        val fit = (clearance - a.y * (1f - t).pow(2) - c.y * t * t) / max(.06f, weight)
        val bend = fit.coerceIn(f.top + f.space * .06f, f.top + f.space * .21f)
        val b = Offset((a.x + c.x) * .5f, bend)
        fun point(t: Float) = (a * (1 - t) + b * t) * (1 - t) + (b * (1 - t) + c * t) * t
        val head = point(arrival)
        val control = a * (1 - arrival) + b * arrival
        val tint = lerp(ice, Color(0xFFFFE7A1), f.daylight)
        val u = f.unit
        trail.reset()
        trail.moveTo(a.x, a.y)
        trail.quadraticTo(control.x, control.y, head.x, head.y)
        drawPath(trail, Color(0xFF418BE5), .19f, style = Stroke(5.4f * u))
        drawPath(trail, tint, .75f, style = Stroke(1.55f * u))
        drawPath(trail, Color.White, .88f, style = Stroke(.8f * u))
        repeat(62) { i ->
            val t = (phase / TURN * 3f + i * .3819f) % 1f
            if (t > arrival) return@repeat
            val drift = u * (4f + i % 9) * sin(phase * 2 + i * 11f)
            drawCircle(tint, u * (.6f + .25f * (i % 4)), point(t) + Offset(0f, drift),
                alpha = (.49f + .48f * sin(phase * 5 + i)))
        }
        val size = u * (14f + 4f * sin(phase * 3) + 16f * pulse) * (.45f + arrival * .55f)
        radiance(head, size * 2.7f, blueGlow, .48f + pulse * .5f)
        radiance(head, size * 1.45f, whiteGlow, .8f)
        withTransform({ translate(head.x, head.y); scale(size, size, Offset.Zero) }) {
            drawPath(star, Color.White)
            rotate(45f, Offset.Zero) { scale(.52f, .52f, Offset.Zero) { drawPath(star, tint, .86f) } }
        }
    }
}

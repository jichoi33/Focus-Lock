package com.focuslock.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Motion in the open space between the clock and the controls. All cycles join at PERIOD. */
internal class HomeMotion {
    companion object {
        const val PERIOD = 60f
        private const val TURN = (2 * PI).toFloat()
    }

    // Seed once so changing tabs never reshuffles the wave crests or the snow.
    private class Speck(random: Random) {
        val x = random.nextFloat()
        val y = random.nextFloat()
        val phase = random.nextFloat() * TURN
        val size = random.nextFloat()
    }
    private val waves = Random(104).let { r -> List(104) { Speck(r) } }
    private val highlights = Random(61).let { r -> List(118) { Speck(r) } }
    private val snow = Random(211).let { r -> List(52) { Speck(r) } }
    private val fireflies = Random(712).let { r -> List(15) { Speck(r) } }
    private val plume = Path()
    private val mist = Brush.horizontalGradient(
        0f to Color.Transparent, .18f to Color.White, 1f to Color.Transparent, startX = -5f, endX = 94f)
    private val halo = Brush.radialGradient(
        listOf(Color.White, Color.Transparent), center = Offset.Zero, radius = 1f)

    private val amber = Color(0xFFFFE295)
    private val glow = Brush.radialGradient(
        listOf(amber, Color.Transparent), center = Offset.Zero, radius = 1f)

    fun draw(scope: DrawScope, f: LandscapeFrame, soft: Float, seconds: Float) = with(scope) {
        if (f.unit <= 0f || f.shore >= size.height) return@with
        val cycle = seconds / PERIOD
        val angle = cycle * TURN
        val light = lerp(Color(0xFFCCEFFF), Color(0xFFFFF3CE), f.daylight * soft)
        clipRect(top = f.top, bottom = f.top + f.space) {
            if (soft < 1f) mountainWind(f, cycle, angle, 1f - soft)
            water(f, angle, soft, light)
            if (soft > 0f) {
                rings(f, cycle, soft, light)
                if (f.daylight < 1f) forestLights(f, angle, soft * (1f - f.daylight))
            }
        }
    }

    private fun DrawScope.water(f: LandscapeFrame, angle: Float, soft: Float, light: Color) {
        val depth = f.top + f.space - f.shore
        val u = f.unit
        // A travelling wave and a shorter cross-wave make neighbouring highlights
        // rise together. Foreshortening packs smaller strokes near the shore.
        waves.forEachIndexed { i, s ->
            val d = s.y * s.y
            val wave = angle * (7 + i % 3) + s.x * 11f - s.y * 26f
            val crest = .5f + .5f * sin(wave + .65f * cos(angle * 5f + s.phase))
            val x = s.x * size.width + u * (3f + 8f * d) * cos(wave)
            val y = f.shore + depth * (.018f + d * .94f) + u * (1f + 1.6f * d) * sin(wave)
            val width = u * (2f + 12f * d + 5f * s.size) * (.3f + crest)
            val shade = i % 3 == 0
            val strength = (.19f + .53f * soft) * crest * (1f - d * d)
            val height = u * (.66f + d)
            drawOval(if (shade) Color(0xFF194975) else light,
                Offset(x - width, y - height / 2f), Size(width * 2f, height),
                alpha = if (shade) strength * .48f else strength)
        }

        val shine = f.light * f.visibility
        if (shine == 0f) return
        val tint = lerp(Color(0xFFD6F4FF), Color(0xFFFFFDE9), f.daylight)
        highlights.forEachIndexed { i, s ->
            val d = s.y
            val wave = 12f * angle - 25f * d
            val flash = .5f + .5f * sin(wave + s.phase + .9f * sin(angle * (4 + i % 5) + s.x * 18f))
            val spread = (s.x - .5f) * (17f + 70f * d)
            val x = f.body.x + u * (spread + 4f * sin(wave) + 2f * cos(s.phase + angle * 6f))
            val y = f.shore + depth * (.025f + d * .92f) + u * sin(wave + s.phase)
            val half = u * (1.4f + 5f * d + 4f * s.size) * (.22f + .92f * flash)
            val opacity = shine * (.25f + .75f * flash) * (1f - d * d)
            drawLine(tint, Offset(x - half, y), Offset(x + half, y), u * (.68f + .83f * flash),
                StrokeCap.Round, alpha = opacity)
            if (i % 6 == 0 && flash > .7f) {
                val peak = (flash - .7f) / .3f
                val r = (4f + 8f * peak) * u
                withTransform({ translate(x, y); scale(r, r * .75f, Offset.Zero) }) {
                    drawCircle(halo, 1f, Offset.Zero, alpha = .8f * opacity * peak)
                }
            }
        }
    }

    private fun DrawScope.rings(f: LandscapeFrame, cycle: Float, soft: Float, light: Color) {
        // Two faint wave fronts spread from each disturbance and vanish at the rim.
        repeat(3) { i ->
            val x = size.width * when (i) { 0 -> .236f; 1 -> .785f; else -> .47f }
            val y = f.shore + f.space * when (i) { 0 -> .15f; 1 -> .093f; else -> .222f }
            repeat(2) { j ->
                val age = ((cycle * (5 + i) + .43f * i + 1f - .058f * j) % 1f) * 2.2f
                if (age < 1f) {
                    val radius = (3f + 36f * (1f - (1f - age) * (1f - age))) * f.unit
                    val a = sin(age * PI).toFloat() * (1f - age) * soft
                    drawOval(light, Offset(x - radius, y - radius * .17f), Size(radius * 2f, radius * .34f),
                        alpha = a * (.83f - .26f * j), style = Stroke(.85f * f.unit))
                }
            }
        }
    }

    private fun DrawScope.forestLights(f: LandscapeFrame, angle: Float, dusk: Float) {
        fireflies.forEachIndexed { i, s ->
            val pulse = .5f + .5f * sin((8 + i % 6) * angle + s.phase)
            val brightness = dusk * pulse * pulse * pulse
            if (brightness < .025f) return@forEachIndexed
            val x = s.x * size.width + 10f * f.unit * sin(4f * angle + s.phase)
            val y = f.shore - (.04f + .12f * s.y) * f.space + 5f * f.unit * cos(7f * angle + s.phase)
            val radius = f.unit * (.7f + .8f * s.size)
            withTransform({ translate(x, y); scale(radius, radius, Offset.Zero) }) {
                drawCircle(amber, 1f, Offset.Zero, alpha = brightness)
                withTransform({ scale(6f, 6f, Offset.Zero) }) {
                    drawCircle(glow, 1f, Offset.Zero, alpha = brightness * .45f)
                }
            }
        }
    }

    private fun DrawScope.mountainWind(f: LandscapeFrame, cycle: Float, angle: Float, hard: Float) {
        // Wind shears loose snow off the summit. The trailing edge lags the crest.
        val u = f.unit
        val gust = .5f + .5f * sin(angle * 6f + .75f * sin(angle * 3f))
        withTransform({ translate(f.summit.x, f.summit.y); scale(u, u, Offset.Zero) }) {
            repeat(4) { i ->
                val lift = 4f + i * 3f + 6f * gust
                val tail = -lift + 5f * sin(6f * angle - 1.2f - i * .7f)
                val length = 60f + 9f * i + 9f * sin(6f * angle - .8f * i)
                plume.reset()
                plume.moveTo(-5f, 6f)
                plume.cubicTo(8f, -lift, 28f, tail, length, tail - 7f)
                plume.cubicTo(38f, tail + 7f, 17f, 1f - lift, 3f, 6f)
                plume.close()
                drawPath(plume, mist, hard * (.09f + .16f * gust))
            }
        }
        snow.forEachIndexed { i, s ->
            // Small grains lift from the sunlit lip and disperse downwind.
            if (i < 15) {
                val age = (cycle * (16 + i % 4) + s.x) % 1f
                val rise = sin(age * 2.5f)
                val p = f.summit + Offset((age * 72f - 3f) * u,
                    u * (3f - rise * (4f + s.y * 18f + 6f * gust) + 2f * sin(angle * 8f + s.phase)))
                drawCircle(Color.White, u * (.4f + s.size * .63f), p,
                    alpha = hard * (.3f + .5f * gust) * sin(age * PI).toFloat())
                return@forEachIndexed
            }
            val t = (cycle * (3 + i % 4) + s.x) % 1f
            val alpha = (1f - abs(t * 2f - 1f)).coerceAtMost(.23f) / .23f
            val drift = sin(8f * angle + s.phase)
            val x = t * size.width + u * (8f * drift + 6f * sin(6f * angle))
            val y = f.top + f.space * (.12f + .35f * s.y + .115f * t) +
                u * (7f * cos(5f * angle + s.phase) + 3f * gust)
            val r = (.46f + .94f * s.size * s.size) * u
            drawCircle(Color.White, r, Offset(x, y), alpha = hard * alpha * (.53f + .32f * drift))
        }
    }
}

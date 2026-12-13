package com.focuslock.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as mix
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.PI
import kotlin.random.Random

/** Coordinates use a 342-unit shore, with water at y = 0. Paths are built once per theme. */
internal class FocusLandscape(private val dark: Boolean) {
    private val lakeside = RidgeSet(true, dark)
    private val peaks = RidgeSet(false, dark)
    private val surface = if (dark) Color(0xFF0D1729) else Color(0xFFF4F7FD)
    private val stars = Random(1771).let { r ->
        List(50) { Offset(r.nextFloat() * 342, -25f - r.nextFloat() * 92) }
    }
    // Batch reflections by depth and tint so a drag only replays a few paths.
    private val fine = Stroke(width = .6f)
    private val bright = Stroke(width = .9f)
    private val ripples = Random(89).let { r ->
        List(10) { index ->
            Path().apply {
                repeat(20) {
                    val x = r.nextFloat() * 342
                    val y = (index / 2 + r.nextFloat()) * 10.8f
                    moveTo(x, y)
                    lineTo(x + 2 + r.nextFloat() * 22, y)
                }
            }
        }
    }
    private val glints = Random(91).let { r ->
        List(6) { index ->
            Path().apply {
                repeat(11) { i ->
                    val d = index * 11 + i
                    val x = (r.nextFloat() - .5f) * (14 + d * .52f)
                    val y = 1 + d * .66f
                    val width = 1f + ((d * 29) % 17) * .55f
                    moveTo(x - width, y)
                    lineTo(x + width, y)
                }
            }
        }
    }
    private val litFace = Path()
    private var lastPhase = Float.NaN
    private var lastSouth = false

    // Project the terminator onto the lunar disc. The same path covers crescents,
    // both quarters and gibbous phases. Mirror the lit side south of the equator.
    private fun moonPath(sky: SkyClock): Path {
        if (lastPhase == sky.phase && lastSouth == sky.southern) return litFace
        lastPhase = sky.phase
        lastSouth = sky.southern
        val edge = cos(2 * PI * sky.phase).toFloat()
        val side = if ((sky.phase < .5f) xor sky.southern) 1f else -1f
        litFace.reset()
        litFace.moveTo(0f, -21f)
        for (i in 0..48) {
            val a = (i / 48.0 - .5) * PI
            litFace.lineTo(21f * side * cos(a).toFloat(), 21f * sin(a).toFloat())
        }
        for (i in 48 downTo 0) {
            val a = (i / 48.0 - .5) * PI
            litFace.lineTo(21f * side * edge * cos(a).toFloat(), 21f * sin(a).toFloat())
        }
        litFace.close()
        return litFace
    }
    private val sun = if (dark) Color(0xFFFFE3AA) else Color(0xFFFFFEF1)
    private val moon = Color(0xFFFFFBEB)
    private val haze = glow(if (dark) Color(0x94FF935C) else Color(0xD9FFCF97), 131f)
    private val halo = glow(Color(0x88FFF3C9), 56f)
    private val cool = glow(if (dark) Color(0x707985DF) else Color(0x8CAAB7FF), 125f)
    private fun glow(color: Color, radius: Float) = Brush.radialGradient(
        listOf(color, color.copy(alpha = 0f)), center = Offset.Zero, radius = radius)

    fun paint(scope: DrawScope, top: Float, space: Float, soft: Float, clock: SkyClock,
              wide: Boolean = false) = with(scope) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@with
        val daylight = ((clock.altitude + 7f) / 20f).coerceIn(0f, 1f)
        val twilight = (1f - kotlin.math.abs(clock.altitude - 1f) / 12f).coerceIn(0f, 1f)
        val sky = lerp(if (dark) Color(0xFF111B35) else Color(0xFFDDE8FE),
            if (dark) Color(0xFF101F37) else Color(0xFFE3F0FC), soft)
        val quiet = lerp(if (dark) Color(0xFF142647) else Color(0xFFEAF0FE),
            if (dark) Color(0xFF1A3456) else Color(0xFFF4F8FE), soft)
        if ((!wide && (space < 88.dp.toPx() || w > h)) || top < 0 || space <= 0) {
            drawRect(Brush.verticalGradient(listOf(sky, quiet, surface)))
            return@with
        }
        val horizon = top + space * .705f
        val sy = min(space / 178f, w / 312f)
        val sx = w / 342f
        val unit = min(sx, sy)
        // Keep all of the time-of-day contrast below the timer, even on short screens.
        val night = if (dark) Color(0xFF2E3A6D) else Color(0xFF697AB4)
        val noon = if (dark) Color(0xFF477DA2) else Color(0xFF97CEFA)
        val upper = lerp(lerp(night, noon, daylight),
            if (dark) Color(0xFF765A88) else Color(0xFFB6B5EA), twilight)
        val glacier = lerp(if (dark) Color(0xFF56578E) else Color(0xFFABADE3),
            if (dark) Color(0xFF7EB2C9) else Color(0xFFD3F0FF), daylight)
        val shore = lerp(if (dark) Color(0xFF855F83) else Color(0xFFD5ABCB),
            if (dark) Color(0xFFDFC093) else Color(0xFFFFE8B9), daylight)
        val flare = lerp(if (dark) Color(0xFFC3849F) else Color(0xFFFFCAD3),
            if (dark) Color(0xFFF7986D) else Color(0xFFFFB579), soft)
        val lower = lerp(lerp(glacier, shore, soft), flare, twilight)
        drawRect(surface)
        // A long, eased gradient avoids a horizontal band or a hard edge behind the moon.
        val start = (top - min(104.dp.toPx(), space * .45f)).coerceAtLeast(1f)
        val offset = start / horizon
        fun stop(fraction: Float) = offset + fraction * (1f - offset)
        drawRect(Brush.verticalGradient(
            0f to sky,
            offset to quiet,
            stop(.18f) to lerp(quiet, upper, .085f),
            stop(.35f) to lerp(quiet, upper, .46f),
            stop(.5f) to lerp(quiet, upper, .86f),
            stop(.61f) to upper,
            stop(.7f) to lerp(upper, lower, .1f),
            stop(.86f) to lerp(upper, lower, .62f),
            1f to lower, endY = horizon), size = Size(w, horizon))
        // Both modes share the same sky. Mountains move independently in the foreground.
        val arc = sin(PI * clock.progress).toFloat()
        val x = mix(32f, 310f, clock.progress) * sx
        // Seasonal noon altitude changes the peak. Reserve enough clearance for the
        // hills and let the disc slip behind them at the ends of the arc.
        val elevation = if (clock.day) sin(clock.altitude.coerceAtLeast(0f) * (PI / 180)).toFloat() else arc
        val lift = 37f + 46f * arc + 23f * elevation
        val y = maxOf(top + 22f * unit, horizon - sy * lift)
        val visibility = (kotlin.math.abs(clock.altitude + .833f) / 1.8f).coerceIn(0f, 1f)
        val lakeDepth = space * .295f
        val water = lerp(upper, lower, .66f)
        drawRect(Brush.verticalGradient(listOf(water, surface), startY = horizon, endY = horizon + lakeDepth),
            topLeft = Offset(0f, horizon - 1f), size = Size(w, lakeDepth + 2f))
        val light = if (clock.day) 1f else (.5 - .5 * cos(2 * PI * clock.phase)).toFloat()
        if (daylight < 1f) withTransform({ translate(0f, horizon); scale(sx, sy, Offset.Zero) }) {
            stars.forEachIndexed { i, p ->
                drawCircle(Color.White, if (i % 9 == 0) .98f else .55f, p, .84f * (1f - daylight))
            }
        }
        withTransform({ translate(x, y); scale(unit, unit, Offset.Zero) }) {
            if (clock.day) {
                drawCircle(haze, 131f, Offset.Zero, alpha = visibility * (.4f + .6f * twilight))
                drawCircle(halo, 56f, Offset.Zero, alpha = visibility)
                drawCircle(sun, 21f, Offset.Zero, alpha = visibility)
            } else {
                drawCircle(cool, 125f, Offset.Zero, alpha = visibility * (.4f + .6f * light))
                drawCircle(halo, 56f, Offset.Zero, alpha = visibility * .48f * light)
                drawCircle(night, 21f, Offset.Zero, alpha = .18f * visibility)
                drawPath(moonPath(clock), moon, alpha = visibility)
            }
        }
        withTransform({ translate(0f, horizon); scale(sx, sy, Offset.Zero) }) {
            if (soft < 1f) peaks.draw(this, -soft, 1f - soft)
            if (soft > 0f) lakeside.draw(this, 1f - soft, soft)
            ripples.forEachIndexed { i, path ->
                drawPath(path, if (i % 2 == 0) moon else quiet, .14f - (i / 2) * .03f, style = fine)
            }
            translate(x / sx, 0f) {
                glints.forEachIndexed { i, path ->
                    drawPath(path, moon, (.65f - i * .11f) * light * visibility, style = bright)
                }
            }
        }
    }
}

private class RidgeSet(soft: Boolean, dark: Boolean) {
    private val colors = when {
        soft && dark -> listOf(0xFFB0767D,0xFF916170,0xFF5C4B69,0xFF3E3E5A,0xFF202F4D,0xFF10213A)
        soft -> listOf(0xFFE5B8AA,0xFFD8A4A2,0xFFB797A5,0xFF9294B3,0xFF617DA2,0xFF375B88)
        dark -> listOf(0xFF7973A2,0xFF595985,0xFF424D7A,0xFF303B68,0xFF192C50,0xFF0E1C39)
        else -> listOf(0xFFA8A6D3,0xFF908EC4,0xFF757CB2,0xFF576A9E,0xFF425B8F,0xFF2A426D)
    }.map { Color(it) }
    private val ridges: List<Path>
    private val snow = if (soft) null else Path().apply {
        moveTo(191f,-56f);lineTo(228f,-96f);lineTo(256f,-63f);lineTo(231f,-86f)
        lineTo(231f,-76f);lineTo(225f,-83f);lineTo(217f,-64f);lineTo(216f,-74f);close()
    }
    private val frost = if (dark) Color(0x99DDD8FF) else Color(0xC7F6F3FF)
    private val paints = colors.map { Brush.verticalGradient(listOf(it, it.copy(.68f)), -83f, 0f) }

    init {
        val rows = if (soft) listOf(
            listOf(76,58,70,52,34,42,37,31,35,24,36,49,60), listOf(45,63,43,55,41,27,20,28,19,24,29,40,50),
            listOf(56,49,40,28,26,32,25,16,12,20,13,25,31), listOf(40,36,30,22,16,20,10,12,9,7,14,26,30),
            listOf(35,30,19,18,12,8,3,2,3,6,8,18,19), listOf(22,19,10,9,3,0,0,0,0,0,3,8,13)
        ) else listOf(
            listOf(67,51,33,40,32,53,72,67,95,65,59,67,64), listOf(51,35,33,23,25,42,51,71,57,75,51,40,51),
            listOf(38,27,23,19,34,25,39,28,40,33,53,42,34), listOf(30,21,19,13,19,23,15,21,35,25,33,44,41),
            listOf(18,11,7,5,9,6,12,13,14,19,26,23,29), listOf(8,5,0,0,1,2,2,5,8,9,14,17,27)
        )
        val random = Random(1771)
        ridges = rows.mapIndexed { i, points ->
            Path().apply {
                moveTo(-42f,0f)
                for (x in -42..384) {
                    val pos = x.coerceIn(0,342) / 28.5f
                    val index = min(11, pos.toInt())
                    val fraction = pos - index
                    val blend = if (soft) fraction * fraction * (3 - 2 * fraction) else fraction
                    val rough = (sin(x * .165f + i * 6) + .58f * sin(.4f * x + 2 * i) +
                        (random.nextFloat() - .5f) * .95f) * (if (soft) .7f else 1.9f) * (1 - i * .08f)
                    val height = (mix(points[index].toFloat(), points[index + 1].toFloat(), blend) + rough)
                        .coerceAtLeast(0f)
                    if (i > 3 && height > 3 && random.nextFloat() < .35f) {
                        val r = random.nextFloat()
                        val tree = 1.7f + r*r*(if (i == 4) 4f else 10f)
                        lineTo(x - tree * .2f, -height)
                        lineTo(x.toFloat(), -height - tree)
                        lineTo(x + tree * .2f, -height)
                    } else lineTo(x.toFloat(), -height)
                }
                lineTo(384f,0f);close()
            }
        }
    }

    fun draw(scope: DrawScope, pan: Float, opacity: Float) = with(scope) {
        ridges.forEachIndexed { i, ridge ->
            translate(pan * (6 + 6 * i), 0f) {
                drawPath(ridge, paints[i], alpha = opacity)
                if (i == 0 && snow != null) drawPath(snow, frost, alpha = opacity)
            }
        }
    }
}

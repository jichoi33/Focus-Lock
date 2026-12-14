package com.focuslock.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as mix
import kotlin.math.*
import kotlin.random.Random

internal val minimumLandscapeSpace = 88.dp

/** All scenes share these projection rules, including the point where the trail meets the summit. */
internal class LandscapeFrame(width: Float, val top: Float, val space: Float, clock: SkyClock) {
    val shore = top + space * .625f
    val ridgeHeight = min(space * .50f, width * .392f).roundToInt().coerceAtLeast(1)
    val summit = Offset(width * .715f, shore - ridgeHeight * .865f)
    val unit = min(width / 360f, space / 234f)
    val daylight = ((clock.altitude + 7f) / 20f).coerceIn(0f, 1f)
    val twilight = (1f - abs(clock.altitude - 1f) / 12f).coerceIn(0f, 1f)
    val light = if (clock.day) 1f else (.5 - .5 * cos(2 * PI * clock.phase)).toFloat()
    val visibility = (abs(clock.altitude + .833f) / 1.8f).coerceIn(0f, 1f)
    val body: Offset
    init {
        val arc = sin(PI * clock.progress).toFloat()
        val elevation = if (clock.day) sin(clock.altitude * (PI / 180)).toFloat() else arc
        val lift = ridgeHeight * (.44f + .47f * arc + .22f * elevation) + space * .075f
        body = Offset(width * mix(.083f, .917f, clock.progress), max(top + 20f * unit, shore - lift))
    }
}

internal class FocusLandscape(private val dark: Boolean) {
    private val surface = if (dark) Color(0xFF0D1729) else Color(0xFFF4F7FD)
    private val stars = Random(1771).let { random ->
        List(82) { Offset(random.nextFloat(), random.nextFloat()) }
    }
    private val reflection = Random(62).let { random ->
        List(8) { band ->
            Path().apply {
                repeat(39) {
                    val y = (band + random.nextFloat()) * 12f
                    val x = (random.nextFloat() - .5f) * (22f + y * 1.22f)
                    val length = 1f + random.nextFloat() * (3f + .12f * y)
                    moveTo(x - length, y)
                    quadraticTo(x, y - .23f, x + length, y)
                }
            }
        }
    }
    private val ripples = Random(89).let { r ->
        List(6) { i ->
            Path().apply {
                repeat(72) {
                    val x = r.nextFloat() * 360f
                    val y = (i / 2 + r.nextFloat()) * 32f
                    val l = 1f + r.nextFloat() * (6f + .46f * y)
                    moveTo(x, y)
                    quadraticTo(x + .38f * l, y + .48f, x + l, y)
                }
            }
        }
    }
    private val cloud = Path().apply {
        moveTo(-58f, 61f)
        quadraticTo(-4f, 66f, 24f, 73f)
        quadraticTo(41f, 72f, 51f, 76f)
        quadraticTo(81f, 83f, 113f, 84f)
        quadraticTo(57f, 84f, 19f, 77f)
        quadraticTo(-3f, 77f, -58f, 71f)
        close()
        moveTo(-28f, 80f)
        quadraticTo(13f, 83f, 49f, 89f)
        quadraticTo(11f, 87f, -28f, 83f)
        close()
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
    private fun glow(color: Color, radius: Float) = Brush.radialGradient(
        listOf(color, color.copy(alpha = 0f)), center = Offset.Zero, radius = radius)

    fun paint(scope: DrawScope, top: Float, space: Float, soft: Float, clock: SkyClock,
              wide: Boolean = false, movingWater: Boolean = false) = with(scope) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@with
        val f = LandscapeFrame(w, top, space, clock)
        val day = f.daylight
        val night = 1f - day
        val twilight = f.twilight
        val sky = if (dark) lerp(Color(0xFF081332), Color(0xFF122946), day)
            else lerp(Color(0xFFD6DFFB), Color(0xFFCFE6FF), day)
        val warmth = if (dark) Color(0xFF453954) else Color(0xFFFFC7AD)
        val high = lerp(sky, warmth, soft * (.16f + .59f * twilight + .11f * day))
        val quiet = if (dark) lerp(Color(0xFF0D2250), Color(0xFF183C61), day)
            else lerp(Color(0xFFE5ECFF), Color(0xFFE1F3FF), day)
        val mid = lerp(quiet, if (dark) Color(0xFF514264) else Color(0xFFFFE5CF),
            soft * (.22f + .52f * twilight + .61f * day))
        if ((!wide && w > h) || space < minimumLandscapeSpace.toPx() || top < 0 || f.shore >= h) {
            drawRect(Brush.verticalGradient(listOf(high, mid, surface)))
            return@with
        }
        val blue = lerp(if (dark) Color(0xFF0C367C) else Color(0xFF6577BC),
            if (dark) Color(0xFF296C9E) else Color(0xFF86C8FA), day)
        val pink = lerp(if (dark) Color(0xFF5A558E) else Color(0xFF918DC9),
            if (dark) Color(0xFFCD8082) else Color(0xFFFFAF91), day)
        val upper = lerp(blue, pink, soft)
        val below = lerp(lerp(Color(0xFF598CE2), Color(0xFFE5FAFF), day),
            lerp(Color(0xFFE29AB4), Color(0xFFFFF0B9), day), soft)
        val lower = lerp(below, lerp(Color(0xFFFFAFAC), Color(0xFFFFBF72), soft), twilight)
        // Keep the low-contrast portion of the sky behind the timer and controls.
        val boundary = (top - 28f * f.unit).coerceAtLeast(0f) / f.shore
        fun stop(fraction: Float) = mix(boundary, 1f, fraction)
        drawRect(Brush.verticalGradient(0f to high, boundary to mid,
            stop(.30f) to lerp(mid, upper, .46f), stop(.54f) to upper,
            stop(.80f) to lower, 1f to lower, endY = f.shore))
        // Thin banks of high cloud pick up the light from the horizon.
        if (day > 0f) {
            val light = lerp(Color.White, Color(0xFFFFECD6), soft)
            withTransform({ translate(0f, top); scale(w / 360f, space / 300f, Offset.Zero) }) {
                drawPath(cloud, light, .43f * day)
                translate(42f, 7f) { drawPath(cloud, light, .17f * day) }
                translate(360f, 54f) { scale(-.86f, .74f, Offset.Zero) { drawPath(cloud, light, .47f * day) } }
            }
        }
        if (night > 0f) stars.forEachIndexed { i, star ->
            val fade = (.20f + star.y * 2.4f).coerceAtMost(1f)
            drawCircle(Color.White, (if (i % 8 == 0) 1.05f else .58f) * f.unit,
                Offset(star.x * w, mix(top, f.shore, star.y)), night * fade * .86f)
        }
        withTransform({ translate(f.body.x, f.body.y); scale(f.unit, f.unit, Offset.Zero) }) {
            if (clock.day) {
                drawCircle(haze, 131f, Offset.Zero, alpha = f.visibility * (.5f + .5f * twilight))
                drawCircle(halo, 56f, Offset.Zero, alpha = f.visibility)
                drawCircle(sun, 21f, Offset.Zero, alpha = f.visibility)
            } else {
                // Only the sunlit part obscures the sky. Never paint a full disc under a crescent.
                drawPath(moonPath(clock), moon, alpha = f.visibility)
            }
        }
        val depth = h - f.shore
        val lake = lerp(blue, lower, .27f + soft * .15f)
        val water = lerp(if (dark) Color(0xFF0A2149) else Color(0xFF588BC5), lake, .19f)
        drawRect(Brush.verticalGradient(listOf(lake, water), startY = f.shore, endY = h),
            Offset(0f, f.shore), Size(w, depth))
        LandscapeArt.current?.let { art ->
            val tone = if (dark) .33f + night * .44f else night * .46f
            val filter = if (tone < .006f) null else
                ColorFilter.tint(Color(0xFF001339).copy(alpha = tone * .73f), BlendMode.SrcAtop)
            val ridgeSize = IntSize(w.roundToInt(), f.ridgeHeight)
            // The two transparent panoramas align at the waterline, even mid-swipe.
            fun ridges(alpha: Float) {
                if (soft < 1f) drawImage(art.summit, dstSize = ridgeSize, alpha = (1f - soft) * alpha, colorFilter = filter)
                if (soft > 0f) drawImage(art.lake, dstSize = ridgeSize, alpha = soft * alpha, colorFilter = filter)
            }
            translate(top = f.shore - f.ridgeHeight) { ridges(1f) }
            val squash = min(.53f, depth / f.ridgeHeight)
            withTransform({
                translate(0f, f.shore + f.ridgeHeight * squash)
                scale(1f, -squash, Offset.Zero)
            }) { ridges(.34f) }
        }
        val shine = f.light * f.visibility
        val radius = min(w * .27f, depth * .71f)
        val shimmer = if (clock.day) lerp(moon, Color(0xFFFFB24E), soft) else Color(0xFFCEEAFF)
        val center = Offset(f.body.x, f.shore + radius * .23f)
        clipRect(top = f.shore) {
            drawCircle(Brush.radialGradient(listOf(shimmer.copy(.67f), shimmer.copy(0f)), center, radius),
                radius, center, alpha = shine)
        }
        withTransform({ translate(0f, f.shore); scale(w / 360f, depth / 100f, Offset.Zero) }) {
            // Home draws the bright crests in a separate layer. Keep a quieter texture below.
            val texture = if (movingWater) .12f else .25f
            ripples.forEachIndexed { i, path ->
                drawPath(path, if (i % 2 == 0) Color.White else Color(0xFF041C42), texture, style = Stroke(.38f))
            }
            if (!movingWater) translate(f.body.x * 360f / w, 0f) {
                reflection.forEachIndexed { i, path ->
                    drawPath(path, moon, (.96f - .07f * i) * shine, style = Stroke(.57f, cap = StrokeCap.Round))
                }
            }
        }
        // Leave a clear backdrop for the navigation row and the primary action.
        val actions = (top + space).coerceIn(f.shore, h)
        val fade = if (wide) .29f else .90f
        drawRect(Brush.verticalGradient(0f to surface.copy(0f), .46f to surface.copy(.08f),
            .8f to surface.copy(fade * .63f), 1f to surface.copy(fade),
            startY = f.shore, endY = actions))
    }
}

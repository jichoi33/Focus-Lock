package com.focuslock.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

// Both horizons follow the actual drag, including an interrupted swipe. The short
// sunrise settles to a static layer so an idle clock does not drive a render loop.
@Composable
internal fun HomeScene(pager: PagerState, modifier: Modifier) {
    val dark = isSystemInDarkTheme()
    val rise = remember { Animatable(0f) }
    LaunchedEffect(pager.settledPage) {
        rise.animateTo(if (pager.settledPage == 1) 1f else 0f, tween(1600))
    }
    Spacer(modifier.graphicsLayer().drawWithCache {
        val w = size.width
        val h = size.height
        val horizon = h * .684f
        val unit = minOf(w, h * .56f, 500.dp.toPx())
        val compact = h < 500.dp.toPx() || h < w
        val dusk = if (dark) listOf(0xFF10172D, 0xFF18264A, 0xFF494E88, 0xFF252D50, 0xFF101725)
                   else listOf(0xFFE4ECFF, 0xFFF0F3FF, 0xFFCECAFF, 0xFFDDE4FF, 0xFFEDF2FC)
        val dawn = if (dark) listOf(0xFF101B32, 0xFF1D3052, 0xFF805675, 0xFF303857, 0xFF101A2D)
                   else listOf(0xFFDFEFFF, 0xFFF6F9FF, 0xFFFFD5B6, 0xFFE3E9FC, 0xFFF0F5FF)
        fun sky(c: List<Long>) = Brush.verticalGradient(
            0f to Color(c[0]), .415f to Color(c[1]), .67f to Color(c[2]),
            .79f to Color(c[3]), 1f to Color(c[4]))
        val evening = sky(dusk)
        val morning = sky(dawn)
        // Layered ridges are drawn wider than the viewport for parallax.
        fun ridge(vararg points: Float): Path = Path().apply {
            moveTo(-w * .15f, horizon)
            lineTo(-w * .15f, horizon - unit * points[0])
            for (i in 1 until points.size step 6) {
                cubicTo(w * points[i], horizon - unit * points[i+1],
                    w * points[i+2], horizon - unit * points[i+3],
                    w * points[i+4], horizon - unit * points[i+5])
            }
            lineTo(w * 1.15f, horizon)
            close()
        }
        val distant = ridge(.17f, .04f,.24f,.16f,.08f,.29f,.135f,
            .45f,.215f,.53f,.052f,.69f,.077f, .89f,.105f,.91f,.2f,1.15f,.2f)
        val peaks = ridge(.24f, .05f,.12f,.14f,.085f,.27f,.117f,
            .34f,.149f,.4f,.034f,.49f,.074f, .6f,.14f,.7f,.14f,.78f,.234f,
            .806f,.263f,.84f,.199f,.88f,.18f, .99f,.14f,1.05f,.23f,1.15f,.22f)
        val near = ridge(.19f, .13f,.144f,.16f,.052f,.39f,.04f,
            .49f,.035f,.51f,.016f,.64f,.024f, .82f,.028f,.9f,.125f,1.15f,.14f)
        val shore = ridge(.098f, .025f,.112f,.058f,.044f,.22f,.03f,
            .35f,.018f,.34f,0f,.53f,0f, .74f,0f,.92f,.084f,1.15f,.08f)
        val blue = if (dark) Color(0xFF101F43) else Color(0xFF597DBB)
        val warm = if (dark) Color(0xFFFFC689) else Color(0xFFFFFCDE)
        val moon = if (dark) Color(0xFFFFF3DD) else Color.White
        val radius = unit * .063f
        val crescent = Path().apply {
            moveTo(.32f * radius, -.95f * radius)
            cubicTo(-1.15f*radius,-1.22f*radius,-1.52f*radius,1.08f*radius,0f,radius)
            cubicTo(.55f*radius,radius,.9f*radius,.63f*radius,radius,.19f*radius)
            cubicTo(.06f*radius,.6f*radius,-.41f*radius,-.57f*radius,.32f*radius,-.95f*radius)
            close()
        }
        val haze = Brush.radialGradient(listOf(warm.copy(.68f), warm.copy(0f)), Offset.Zero, unit * .34f)
        val halo = Brush.radialGradient(listOf(moon.copy(.33f), moon.copy(0f)), Offset.Zero, unit * .23f)
        fun DrawScope.lights(x: Float, y: Float, brush: Brush) {
            translate(x, y) { drawCircle(brush, unit * .36f, Offset.Zero) }
        }
        onDrawBehind {
            val t = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f,1f)
            if (t < 1f) drawRect(evening)
            if (t > 0f) drawRect(morning, alpha = t)
            if (compact) return@onDrawBehind
            val x = w * (.29f + .43f*t)
            val y = horizon - unit * (.196f - .066f*t + .025f * rise.value)
            if (t < 1f) {
                lights(x,y,halo)
                translate(x,y) { drawPath(crescent, moon, alpha = 1f-t) }
                for (i in 1..22) {
                    val sx = w * ((i * 157) % 113) / 113f
                    val sy = horizon - unit * (.135f + ((i * 71) % 109) * .0024f)
                    drawCircle(moon, if (i % 4 == 0) 1.45.dp.toPx() else .8.dp.toPx(),
                        Offset(sx,sy), (1f-t)*.78f)
                }
                drawPath(peaks, blue, alpha = .4f*(1f-t))
            }
            if (t > 0f) {
                lights(x,y,haze)
                drawCircle(warm,radius,Offset(x,y),alpha=t)
                translate(left = w * (1f-t)*.042f) { drawPath(distant, blue, alpha = .34f*t) }
            }
            translate(left = w * (.5f-t)*.1f) { drawPath(near, blue, alpha = .48f) }
            translate(left = w * (.5f-t)*.2f) { drawPath(shore, blue, alpha = .64f) }
            for (i in 0..9) {
                val cy = horizon + unit * (.008f + i * .009f)
                val cx = x + unit * ((i * 17 % 7)-3)*.006f
                val dx = unit * (.064f - i*.004f)
                drawLine(moon, Offset(cx-dx,cy), Offset(cx+dx,cy),
                    unit*.0035f, cap = StrokeCap.Round, alpha = .59f-i*.055f)
            }
        }
    })
}

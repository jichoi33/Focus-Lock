package com.focuslock.app

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

internal data class CompletedLock(val mode: Int, val millis: Long, val hasNext: Boolean = false) {
    val soft = mode == SessionCompletion.SOFT
    val stage: CompletionStage = CompletionStage.forTime(millis)
}

private val mountain = intArrayOf(
    R.drawable.celebration_hard_0, R.drawable.celebration_hard_1,
    R.drawable.celebration_hard_2, R.drawable.celebration_hard_3,
    R.drawable.celebration_hard_4, R.drawable.celebration_hard_5,
    R.drawable.celebration_hard_6, R.drawable.celebration_hard_7
)
private val garden = intArrayOf(
    R.drawable.celebration_soft_0, R.drawable.celebration_soft_1,
    R.drawable.celebration_soft_2, R.drawable.celebration_soft_3,
    R.drawable.celebration_soft_4, R.drawable.celebration_soft_5,
    R.drawable.celebration_soft_6, R.drawable.celebration_soft_7
)

@Composable
internal fun CompletionScreen(result: CompletedLock, onDone: () -> Unit) {
    val dark = isSystemInDarkTheme()
    val accent = when {
        result.soft -> if (dark) Color(0xFFFFC6DA) else Color(0xFF723454)
        else -> if (dark) Color(0xFFC1D2FF) else Color(0xFF303D76)
    }
    val motion = !LocalInspectionMode.current && ValueAnimator.areAnimatorsEnabled()
    val phase = if (motion) rememberInfiniteTransition(label = "Celebration").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "Light"
    ) else null

    Box(Modifier.fillMaxSize().clipToBounds().focusRainbow(phase).safeDrawingPadding(),
        contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 440.dp).fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val height = maxHeight
                val target = (230 + 7 * result.stage.ordinal).dp
                val artSize = minOf(maxWidth, target, (height * .46f).coerceAtLeast(128.dp))
                key(result.mode) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        .heightIn(min = height).padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        val art = if (result.soft) garden else mountain
                        Image(painterResource(art[result.stage.ordinal]), contentDescription = null,
                            modifier = Modifier.size(artSize).glints(phase, result.stage.ordinal, accent))
                        Spacer(Modifier.height(8.dp))
                        Text(if (result.soft) "Soft Lock complete" else "Hard Lock complete",
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium, color = accent, textAlign = TextAlign.Center)
                        if (result.millis >= 1000) {
                            Spacer(Modifier.height(6.dp))
                            TimerValue(DurationLabels.elapsed(result.millis), size = 54, centered = true)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(result.stage.message(result.soft), style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            PrimaryButton(if (result.hasNext) "Next" else "Done", onDone,
                colors = ButtonDefaults.buttonColors(containerColor = accent,
                    contentColor = if (dark) Color(0xFF17172D) else Color.White))
        }
    }
}

// Keep the illustration and type still. Only the light and the background move.
// Read animation state during drawing so frames do not recompose or decode the image.
private fun Modifier.glints(phase: State<Float>?, level: Int, accent: Color) = drawWithCache {
    val points = listOf(
        Offset(.82f, .23f), Offset(.125f, .615f), Offset(.225f, .18f),
        Offset(.91f, .59f), Offset(.11f, .36f), Offset(.745f, .11f),
        Offset(.906f, .325f), Offset(.30f, .095f), Offset(.064f, .492f)
    )
    val glint = Path().apply {
        moveTo(0f, -1f)
        quadraticTo(.08f, -.1f, .82f, 0f)
        quadraticTo(.08f, .1f, 0f, 1f)
        quadraticTo(-.08f, .1f, -.82f, 0f)
        quadraticTo(-.08f, -.1f, 0f, -1f)
        close()
    }
    val tint = if (level >= CompletionStage.SIX_HOURS.ordinal) Color(0xFFFFAE36) else accent
    onDrawWithContent {
        drawContent()
        val t = phase?.value
        repeat(minOf(points.size, 2 + level)) { i ->
            val light = if (t == null) .75f else
                .62f + .38f * sin(2 * PI * (t * (2 + i % 2) + i * .381)).toFloat()
            val p = points[i]
            val r = size.width * (if (i % 3 == 0) .041f else .023f) * light
            withTransform({
                translate(size.width * p.x, size.height * p.y)
                scale(r, r, Offset.Zero)
            }) {
                drawPath(glint, tint, alpha = light)
                drawCircle(Color.White, radius = .12f, center = Offset.Zero, alpha = light)
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 740)
@Composable
private fun SummitPreview() {
    FocusTheme { CompletionScreen(CompletedLock(SessionCompletion.HARD, 120L * 60 * Rule.MINUTE)) {} }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 700)
@Composable
private fun GardenPreview() {
    FocusTheme { CompletionScreen(CompletedLock(SessionCompletion.SOFT, 24L * 60 * Rule.MINUTE)) {} }
}

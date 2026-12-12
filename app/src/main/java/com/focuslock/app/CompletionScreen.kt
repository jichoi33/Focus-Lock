package com.focuslock.app

import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun CompletionScreen(protectedMillis: Long, onDone: () -> Unit) {
    Box(
        Modifier.fillMaxSize().clipToBounds().focusRainbow().safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(Modifier.widthIn(max = 420.dp).fillMaxSize().padding(horizontal = 28.dp, vertical = 20.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val availableHeight = maxHeight
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        .heightIn(min = availableHeight).padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CompletionMark()
                    Spacer(Modifier.height(20.dp))
                    if (protectedMillis > 0) {
                        TimerValue(DurationLabels.elapsed(protectedMillis),
                            Modifier.semantics { heading() }, size = 52, centered = true)
                        Text("Focused", style = MaterialTheme.typography.titleMedium)
                    } else {
                        Text("Nicely done.", Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Done", onDone, colors = rainbowButtonColors())
        }
    }
}

@Composable
private fun CompletionMark() {
    Box(Modifier.size(88.dp).drawWithCache {
        val r = size.minDimension * 0.5f
        val cx = size.width / 2
        val cy = size.height / 2
        val enamel = Brush.linearGradient(listOf(Color(0xFF965C80), Color(0xFF56354D)),
            Offset(cx, cy - r * .95f), Offset(cx, cy + r * .95f))
        val check = Path().apply {
            moveTo(cx - r * 0.36f, cy)
            lineTo(cx - r * 0.09f, cy + r * 0.26f)
            lineTo(cx + r * 0.40f, cy - r * 0.28f)
        }
        val stroke = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        onDrawBehind {
            drawCircle(enamel, radius = r)
            drawPath(check, Color.White, style = stroke)
        }
    })
}

@Preview(showBackground = true, widthDp = 390, heightDp = 740)
@Composable
private fun CompletionPreview() {
    FocusTheme { CompletionScreen(45 * Rule.MINUTE) {} }
}

package com.focuslock.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// Inter, tabular numerals and colon only. The OFL is bundled with the application.
internal val timerFace = FontFamily(Font(R.font.focus_timer))

@Composable
internal fun TimerValue(clock: String, modifier: Modifier = Modifier,
                        size: Int = 44, centered: Boolean = false, accentSeconds: Boolean = false,
                        ink: Color = MaterialTheme.colorScheme.onSurface, ticking: Boolean = false) {
    val measurer = rememberTextMeasurer()
    val secondsInk = if (ink == MaterialTheme.colorScheme.onSurface) MaterialTheme.colorScheme.secondary else ink
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart) {
        val width = constraints.maxWidth
        val styles = remember(clock.length, size, width, measurer, LocalDensity.current, accentSeconds) {
            // Measure individual cells to include rounding at non-integer display scales.
            val sample = "8".repeat(clock.length - 6) + ":88:88"
            var points = size.toFloat()
            fun style(scale: Float) = TextStyle(fontFamily = timerFace, fontFeatureSettings = "'tnum'",
                fontSize = (points * scale).sp, lineHeight = (points * scale * 1.17f).sp, letterSpacing = (-.02f).em)
            var main: TextStyle
            var seconds: TextStyle
            do {
                main = style(1f)
                seconds = if (accentSeconds) style(.82f) else main
                val measured = sample.indices.sumOf { i ->
                    measurer.measure(sample[i].toString(), if (i >= sample.length - 3) seconds else main,
                        softWrap = false).size.width
                }
                if (measured <= width || points <= 6f) break
                points *= (.985f * width / measured).coerceIn(.1f, .96f)
            } while (true)
            main to seconds
        }
        // Announce a single clock, including during the overlap between outgoing and incoming digits.
        Row(Modifier.clearAndSetSemantics { text = AnnotatedString(clock) },
            verticalAlignment = Alignment.Bottom) {
            clock.forEachIndexed { index, digit ->
                val tail = accentSeconds && index >= clock.length - 3
                val style = if (tail) styles.second else styles.first
                val tint = if (tail || (accentSeconds && digit == ':')) secondsInk else ink
                if (ticking && digit != ':') {
                    AnimatedContent(digit, modifier = Modifier.alignByBaseline(), transitionSpec = {
                        (slideInVertically(tween(170)) { -it / 4 } + fadeIn(tween(160))) togetherWith
                            (slideOutVertically(tween(140)) { it / 4 } + fadeOut(tween(115)))
                    }, label = "Countdown digit") {
                        Text(it.toString(), style = style, color = tint, softWrap = false)
                    }
                } else Text(digit.toString(), Modifier.alignByBaseline(), style = style, color = tint, softWrap = false)
            }
        }
    }
}

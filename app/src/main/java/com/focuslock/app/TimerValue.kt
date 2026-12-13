package com.focuslock.app

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

@Composable
internal fun TimerValue(clock: String, modifier: Modifier = Modifier,
                        size: Int = 44, centered: Boolean = false, accentSeconds: Boolean = false,
                        ink: Color = MaterialTheme.colorScheme.onSurface, ticking: Boolean = false) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val secondary = if (ink == MaterialTheme.colorScheme.onSurface) MaterialTheme.colorScheme.secondary else ink
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart) {
        val width = constraints.maxWidth
        val (face, cell) = remember(clock.length, size, width, measurer, density, accentSeconds) {
            // Use the system typeface and one fixed cell for every digit. Some OEM fonts
            // ignore tabular figures, so size the cells from all ten glyphs once.
            var points = size.toFloat()
            var style: TextStyle
            var digitWidth: Int
            do {
                style = TextStyle(fontSize = points.sp, lineHeight = (points * 1.2f).sp,
                    fontWeight = FontWeight.Medium, fontFeatureSettings = "'tnum'",
                    letterSpacing = (-.028).em, textAlign = TextAlign.Center)
                digitWidth = ('0'..'9').maxOf { measurer.measure(it.toString(), style, softWrap = false).size.width }
                val colon = if (accentSeconds) style.copy(fontWeight = FontWeight.Light) else style
                val measured = (clock.length - 2) * digitWidth + 2 * measurer.measure(":", colon).size.width
                if (measured <= width || points <= 6f) break
                points *= (.985f * width / measured).coerceIn(.1f, .96f)
            } while (true)
            style to with(density) { digitWidth.toDp() }
        }
        Row(Modifier.clearAndSetSemantics { text = AnnotatedString(clock) },
            verticalAlignment = Alignment.CenterVertically) {
            key(clock.length) {
                clock.forEachIndexed { i, digit ->
                    val colon = digit == ':'
                    val color = if (accentSeconds && (colon || i >= clock.length - 2)) secondary else ink
                    if (colon) {
                        Text(":", style = face, color = color,
                            fontWeight = if (accentSeconds) FontWeight.Light else FontWeight.Medium)
                    } else if (ticking) {
                        Crossfade(digit, Modifier.width(cell), animationSpec = tween(140), label = "Digit opacity") {
                            Text(it.toString(), Modifier.fillMaxWidth(), style = face, color = color, softWrap = false)
                        }
                    } else {
                        Text(digit.toString(), Modifier.width(cell), style = face, color = color, softWrap = false)
                    }
                }
            }
        }
    }
}

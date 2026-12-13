package com.focuslock.app

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class CompletedLock(val mode: Int, val millis: Long, val hasNext: Boolean = false) {
    val soft = mode == SessionCompletion.SOFT
    val name = if (soft) FocusMode.Soft.label else FocusMode.Hard.label
}

@Composable
internal fun CompletionScreen(result: CompletedLock, onDone: () -> Unit) = key(result) {
    val animate = !LocalInspectionMode.current && ValueAnimator.areAnimatorsEnabled()
    val time = if (animate) rememberInfiniteTransition(label = "Celebration").animateFloat(
        initialValue = 0f, targetValue = 12f,
        animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing)), label = "Lights"
    ) else null
    val slot = remember { LandscapeSpace() }
    val base = if (isSystemInDarkTheme()) Color(0xFF0D1729) else Color(0xFFF4F7FD)
    BoxWithConstraints(Modifier.fillMaxSize().background(base), contentAlignment = Alignment.TopCenter) {
        val side = maxWidth > maxHeight && maxWidth >= 480.dp
        val short = maxHeight < 396.dp && !side
        val compact = maxHeight < 610.dp || LocalDensity.current.fontScale > 1.35f
        val medalHeight = (maxHeight * if (side) .29f else .20f).coerceIn(64.dp, 172.dp)
        val limit = maxHeight * if (compact) .68f else .58f
        val details: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier.safeDrawingPadding().padding(horizontal = FocusDesign.gutter)
                .padding(top = 12.dp, bottom = FocusDesign.gutter),
                horizontalAlignment = Alignment.CenterHorizontally) {
                // Give the action its full height before fitting the illustration and text.
                Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!side) Spacer(Modifier.weight(.14f))
                    Column(Modifier.fillMaxWidth().then(if (side) Modifier.weight(1f) else Modifier.heightIn(max = limit))
                        .verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        if (!short) {
                            CelebrationMedal(result.soft, time, Modifier.fillMaxWidth().height(medalHeight))
                            Spacer(Modifier.height(if (compact) 4.dp else 12.dp))
                        }
                        Text(stringResource(R.string.completion_message), Modifier.semantics { heading() },
                            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold,
                            fontSize = if (compact) 34.sp else 44.sp, letterSpacing = (-1.4).sp,
                            lineHeight = if (compact) 40.sp else 52.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(8.dp))
                        CompletionDetails(result)
                    }
                    if (!side) Spacer(Modifier.fillMaxWidth().weight(.86f).onGloballyPositioned {
                        slot.place(it.positionInRoot().y, it.size.height.toFloat())
                    })
                }
                PrimaryButton(if (result.hasNext) "Next" else "Done", onDone)
            }
        }
        if (side) {
            Row(Modifier.fillMaxSize()) {
                CelebrationScene(result.soft, time, slot, true, base, Modifier.weight(1f).fillMaxHeight())
                details(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            CelebrationScene(result.soft, time, slot, false, base, Modifier.matchParentSize())
            details(Modifier.widthIn(max = 540.dp).fillMaxSize())
        }
    }
}

@Composable
private fun CompletionDetails(result: CompletedLock) {
    val colors = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        contentAlignment = Alignment.Center) {
        val mode = @Composable {
            Text(result.name, color = colors.secondary, style = MaterialTheme.typography.titleMedium)
        }
        val duration = @Composable {
            Text(DurationLabels.elapsed(result.millis), color = colors.onSurface,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "'tnum'"))
        }
        if (result.millis < 1000) mode()
        else if (maxWidth < 244.dp * fontScale) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                mode()
                duration()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                mode()
                Spacer(Modifier.size(1.dp, 16.dp).background(colors.secondary.copy(alpha = .45f)))
                duration()
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 800)
@Composable
private fun SummitPreview() {
    FocusTheme { CompletionScreen(CompletedLock(SessionCompletion.HARD, 60L * Rule.MINUTE)) {} }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 700)
@Composable
private fun LakePreview() {
    FocusTheme { CompletionScreen(CompletedLock(SessionCompletion.SOFT, 24L * 60 * Rule.MINUTE)) {} }
}

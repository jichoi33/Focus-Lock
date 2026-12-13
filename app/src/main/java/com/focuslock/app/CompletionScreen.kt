package com.focuslock.app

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
internal fun CompletionScreen(result: CompletedLock, onDone: () -> Unit) {
    val slot = remember { LandscapeSpace() }
    val base = if (isSystemInDarkTheme()) Color(0xFF0D1729) else Color(0xFFF4F7FD)
    BoxWithConstraints(Modifier.fillMaxSize().background(base), contentAlignment = Alignment.TopCenter) {
        val side = maxWidth > maxHeight && maxWidth >= 480.dp
        val limit = maxHeight * .48f
        val details: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier.safeDrawingPadding().padding(horizontal = FocusDesign.gutter)
                .padding(top = 12.dp, bottom = FocusDesign.gutter),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (!side) Spacer(Modifier.weight(.24f))
                Column(Modifier.fillMaxWidth().then(if (side) Modifier.weight(1f) else Modifier.heightIn(max = limit))
                    .verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(result.name, color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.completion_message), Modifier.semantics { heading() },
                        color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold,
                        fontSize = 44.sp, letterSpacing = (-1.4).sp, lineHeight = 52.sp, textAlign = TextAlign.Center)
                    if (result.millis >= 1000) {
                        Spacer(Modifier.height(10.dp))
                        TimerValue(DurationLabels.elapsed(result.millis), size = 32, centered = true,
                            ink = MaterialTheme.colorScheme.secondary)
                    }
                }
                if (!side) Spacer(Modifier.fillMaxWidth().weight(.76f).onGloballyPositioned {
                    slot.place(it.positionInRoot().y, it.size.height.toFloat())
                })
                PrimaryButton(if (result.hasNext) "Next" else "Done", onDone)
            }
        }
        if (side) {
            Row(Modifier.fillMaxSize()) {
                CelebrationScene(result.soft, slot, true, base, Modifier.weight(1f).fillMaxHeight())
                details(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            CelebrationScene(result.soft, slot, false, base, Modifier.matchParentSize())
            details(Modifier.widthIn(max = 540.dp).fillMaxSize())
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

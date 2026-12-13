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
import androidx.compose.ui.graphics.graphicsLayer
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

internal enum class CelebrationPlayback { Waiting, Leaving, Playing }

@Composable
internal fun rememberCelebrationEntrance(animate: Boolean, playback: CelebrationPlayback,
                                         confirm: () -> Unit): State<Float> {
    val entrance = remember(animate) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(entrance, playback) {
        if (!animate) return@LaunchedEffect
        // Hold the outgoing pose and keep the incoming page at frame zero until settled.
        if (playback == CelebrationPlayback.Leaving) return@LaunchedEffect
        entrance.snapTo(0f)
        if (playback == CelebrationPlayback.Waiting) return@LaunchedEffect
        var felt = false
        entrance.animateTo(1f, tween(2000, easing = LinearEasing)) {
            if (!felt && value >= ARRIVAL) {
                felt = true
                confirm()
            }
        }
    }
    return entrance.asState()
}

@Composable
internal fun CompletionScreen(result: CompletedLock, playback: CelebrationPlayback = CelebrationPlayback.Playing,
                              onDone: () -> Unit) = key(result) {
    val animate = !LocalInspectionMode.current && ValueAnimator.areAnimatorsEnabled()
    val entrance = rememberCelebrationEntrance(animate, playback, rememberCelebrationHaptic())
    val time = if (animate) rememberInfiniteTransition(label = "Celebration").animateFloat(
        initialValue = 0f, targetValue = 12f,
        animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing)), label = "Sky and water"
    ) else null
    val slot = remember { LandscapeSpace() }
    val base = if (isSystemInDarkTheme()) Color(0xFF0D1729) else Color(0xFFF4F7FD)
    BoxWithConstraints(Modifier.fillMaxSize().background(base), contentAlignment = Alignment.TopCenter) {
        val side = maxWidth > maxHeight && maxWidth >= 480.dp
        val short = maxHeight < 396.dp && LocalDensity.current.fontScale > 1.2f
        val compact = maxHeight < 610.dp || LocalDensity.current.fontScale > 1.35f
        val limit = maxHeight * if (compact) .68f else .58f
        val details: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier.safeDrawingPadding().padding(horizontal = FocusDesign.gutter)
                .padding(top = 12.dp, bottom = FocusDesign.gutter),
                horizontalAlignment = Alignment.CenterHorizontally) {
                // Give the action its full height before fitting the illustration and text.
                Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!side) Spacer(Modifier.weight(.255f))
                    Column(Modifier.fillMaxWidth().then(if (side) Modifier.weight(1f) else Modifier.heightIn(max = limit))
                        .verticalScroll(rememberScrollState()).padding(vertical = if (short) 3.dp else 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(stringResource(R.string.completion_message),
                            Modifier.semantics { heading() }.graphicsLayer {
                                val progress = (entrance.value / ARRIVAL).coerceAtMost(1f)
                                alpha = .45f + .55f * progress
                                translationY = (1f - progress) * 6.dp.toPx()
                            },
                            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold,
                            fontSize = when { short -> 22.sp; compact -> 30.sp; else -> 38.sp },
                            letterSpacing = (-1.2).sp,
                            lineHeight = when { short -> 26.sp; compact -> 36.sp; else -> 46.sp },
                            textAlign = TextAlign.Center)
                        if (result.millis >= 1000) {
                            Spacer(Modifier.height(if (compact) 4.dp else 10.dp))
                            TimerValue(DurationLabels.elapsed(result.millis), size = if (short) 32 else 64,
                                centered = true, accentSeconds = true)
                        }
                        Spacer(Modifier.height(if (short) 2.dp else 8.dp))
                        Text(result.name, style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.secondary, textAlign = TextAlign.Center)
                    }
                    if (!side) Spacer(Modifier.fillMaxWidth().weight(.745f).onGloballyPositioned {
                        slot.place(it.positionInRoot().y, it.size.height.toFloat())
                    })
                }
                PrimaryButton(if (result.hasNext) "Next" else "Done", onDone)
            }
        }
        if (side) {
            Row(Modifier.fillMaxSize()) {
                CelebrationScene(result.soft, time, entrance, slot, true, base, Modifier.weight(1f).fillMaxHeight())
                details(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            CelebrationScene(result.soft, time, entrance, slot, false, base, Modifier.matchParentSize())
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

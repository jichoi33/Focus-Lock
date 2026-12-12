package com.focuslock.app

import android.app.Activity
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

internal data class CompletedLock(val mode: Int, val millis: Long, val hasNext: Boolean = false) {
    val soft = mode == SessionCompletion.SOFT
    val artwork = if (soft) R.drawable.celebration_blossom else R.drawable.celebration_summit
    val name = if (soft) FocusMode.Soft.label else FocusMode.Hard.label
}

// Both illustrations have dark edges. Scope the white system icons to the window,
// not to individual pages, so swiping between previews never resets the bars.
@Composable
internal fun CelebrationBars(activity: Activity) {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: activity.window
    val controller = remember(window, view) { WindowCompat.getInsetsController(window, view) }
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    DisposableEffect(controller, dark) {
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        onDispose {
            val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            val light = night != Configuration.UI_MODE_NIGHT_YES
            controller.isAppearanceLightStatusBars = light
            controller.isAppearanceLightNavigationBars = light
        }
    }
}

@Composable
internal fun CompletionScreen(result: CompletedLock, onDone: () -> Unit) {
    val base = if (result.soft) Color(0xFF391932) else Color(0xFF091636)
    val highlight = if (result.soft) Color(0xFFFFCEB7) else Color(0xFF9CF3E4)
    val tint = if (result.soft) Color(0xFFFFB8D6) else Color(0xFFB3D0FF)
    BoxWithConstraints(Modifier.fillMaxSize().background(base)) {
        if (maxWidth >= 560.dp && maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize()) {
                CelebrationScene(result, base, side = true, Modifier.weight(1f).fillMaxHeight())
                ResultDetails(result, base, highlight, tint, onDone,
                    Modifier.weight(1f).fillMaxHeight().safeDrawingPadding())
            }
        } else {
            val limit = maxHeight * .56f
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                CelebrationScene(result, base, side = false, Modifier.fillMaxWidth().weight(1f))
                ResultDetails(result, base, highlight, tint, onDone,
                    Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(max = limit).windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)))
            }
        }
    }
}

@Composable
private fun ResultDetails(result: CompletedLock, base: Color, highlight: Color, tint: Color,
                          onDone: () -> Unit, modifier: Modifier) {
    Column(modifier.padding(horizontal = 24.dp).padding(bottom = 20.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(top = 4.dp, bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(result.name, color = highlight, style = MaterialTheme.typography.titleMedium,
                letterSpacing = .6.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.completion_message), Modifier.semantics { heading() },
                color = Color(0xFFFFFAF3), fontSize = 44.sp, lineHeight = 52.sp,
                letterSpacing = (-1.4).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (result.millis >= 1000) {
                Spacer(Modifier.height(8.dp))
                CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color(0xFFF3EEFC)) {
                    TimerValue(DurationLabels.elapsed(result.millis), size = 32, centered = true)
                }
            }
        }
        val shape = RoundedCornerShape(20.dp)
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .background(Brush.horizontalGradient(listOf(highlight, tint)), shape),
            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = base),
            shape = shape) {
            Text(if (result.hasNext) "Next" else "Done", style = MaterialTheme.typography.titleMedium)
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
private fun BlossomPreview() {
    FocusTheme { CompletionScreen(CompletedLock(SessionCompletion.SOFT, 24L * 60 * Rule.MINUTE)) {} }
}

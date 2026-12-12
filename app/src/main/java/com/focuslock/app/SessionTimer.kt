package com.focuslock.app

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// The two equal gaps centre the clock above the controls. They collapse before the
// page scrolls, so the buttons remain reachable in landscape and at large font sizes.
@Composable
private fun TimerLayout(
    face: @Composable ColumnScope.() -> Unit,
    controls: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = height).padding(start = FocusDesign.gutter, end = FocusDesign.gutter, bottom = FocusDesign.gutter),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.height(0.dp))
            Column(Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                face()
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(FocusDesign.gap),
                horizontalAlignment = Alignment.CenterHorizontally, content = controls)
        }
    }
}

@Composable
internal fun SessionTimer(
    duration: DurationInput, edit: () -> Unit, label: String, start: () -> Unit,
    option: String?, icon: String, open: () -> Unit, test: (() -> Unit)? = null
) {
    TimerLayout(face = {
        Column(Modifier.fillMaxWidth().clip(FocusDesign.card)
            .clickable(role = Role.Button, onClickLabel = "Edit duration", onClick = edit)
            .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val total = duration.total
            if (total != null) TimerValue(durationLabel(total), size = 64, centered = true, accentSeconds = true)
            val colors = MaterialTheme.colorScheme
            Row(Modifier.padding(top = 12.dp)
                .background(colors.surface.copy(.76f), FocusDesign.pill)
                .border(1.dp, colors.outlineVariant.copy(.65f), FocusDesign.pill)
                .padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Symbol("Edit", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(if (total == null) "Set time" else "Edit time", color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge)
            }
        }
    }) {
        if (option != null) GroupCard { ActionRow(option, icon = icon, onClick = open) }
        PrimaryButton(label, start)
        if (test != null) TextButton(onClick = test, modifier = Modifier.fillMaxWidth()) {
            Text("Try a 1-minute test")
        }
    }
}

@Composable
internal fun RunningTimer(
    title: String?, end: Long, detail: String?, showCountdown: Boolean = true,
    paused: Boolean = false, warning: Boolean = false,
    controls: @Composable ColumnScope.() -> Unit
) {
    TimerLayout(face = {
        val ink = when {
            warning -> MaterialTheme.colorScheme.error
            paused -> breakColor()
            else -> MaterialTheme.colorScheme.onSurface
        }
        if (title != null) Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, color = ink)
        if (showCountdown) {
            val time by produceState(initialValue = SystemClock.elapsedRealtime(), end) {
                value = SystemClock.elapsedRealtime()
                while (value < end) {
                    delay((end - value - 1) % 1000 + 1)
                    value = SystemClock.elapsedRealtime()
                }
            }
            TimerValue(DurationLabels.remaining(end - time), size = 64, centered = true, accentSeconds = true, ink = ink)
        }
        if (detail != null) Text(detail, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }, controls = controls)
}

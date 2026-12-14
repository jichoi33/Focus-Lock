package com.focuslock.app

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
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

// Let the lake occupy the larger gap. Both gaps collapse before the page needs to scroll.
@Composable
private fun TimerLayout(
    face: @Composable ColumnScope.() -> Unit,
    controls: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        val space = LocalLandscapeSpace.current
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = height).padding(start = FocusDesign.gutter, end = FocusDesign.gutter, bottom = FocusDesign.gutter),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.weight(.28f))
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                face()
            }
            Spacer(Modifier.fillMaxWidth().weight(.72f).onGloballyPositioned {
                space?.place(it.positionInRoot().y, it.size.height.toFloat())
            })
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally, content = controls)
        }
    }
}

@Composable
internal fun TimerOption(label: String, icon: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(FocusDesign.segment).clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 54.dp).padding(start = 6.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(colors.primary.copy(.10f), FocusDesign.pill),
            contentAlignment = Alignment.Center) {
            Symbol(icon, tint = colors.primary)
        }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Symbol("Chev", modifier = Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}

@Composable
internal fun SessionTimer(
    duration: DurationInput, edit: () -> Unit, label: String, start: () -> Unit,
    option: String?, icon: String, open: () -> Unit, test: (() -> Unit)? = null,
    startEnabled: Boolean = true
) {
    TimerLayout(face = {
        Column(Modifier.fillMaxWidth().clip(FocusDesign.card)
            .clickable(role = Role.Button, onClickLabel = "Edit duration", onClick = edit)
            .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val total = duration.total
            if (total != null) TimerValue(durationLabel(total), size = 64, centered = true, accentSeconds = true)
            Row(Modifier.padding(top = 8.dp)
                .background(MaterialTheme.colorScheme.surface.copy(.76f), FocusDesign.pill)
                .heightIn(min = 36.dp).padding(horizontal = 15.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Symbol("Edit", modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.primary)
                Text(if (total == null) "Set time" else "Edit time", color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge)
            }
        }
    }) {
        if (option != null) TimerOption(option, icon, open)
        PrimaryButton(label, start, enabled = startEnabled)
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
            TimerValue(DurationLabels.remaining(end - time), size = 64, centered = true, accentSeconds = true, ink = ink, ticking = true)
        }
        if (detail != null) Text(detail, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }, controls = controls)
}

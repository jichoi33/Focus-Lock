package com.focuslock.app

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs

// The two equal gaps centre the clock above the controls. They collapse before the
// page scrolls, so the buttons remain reachable in landscape and at large font sizes.
@Composable
private fun TimerLayout(
    face: @Composable ColumnScope.(Boolean) -> Unit,
    controls: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        val showDial = height >= 410.dp
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = height).padding(start = 22.dp, end = 22.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.height(0.dp))
            Column(Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                face(showDial)
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally, content = controls)
        }
    }
}

@Composable
private fun LockDial(locked: Boolean) {
    val tint = MaterialTheme.colorScheme.primary
    Box(Modifier.widthIn(max = 224.dp).fillMaxWidth().height(104.dp),
        contentAlignment = Alignment.TopCenter) {
        Canvas(Modifier.matchParentSize()) {
            val radius = minOf(size.width * .48f, size.height)
            val pivot = Offset(center.x, radius)
            drawCircle(Brush.radialGradient(
                listOf(tint.copy(alpha = .12f), tint.copy(alpha = 0f)),
                center = pivot, radius = radius * 1.18f
            ), radius * 1.18f, pivot)
            for (tick in -20..20) {
                val strength = 1f - abs(tick) / 20f
                val major = tick % 5 == 0
                val length = when {
                    tick == 0 -> 19.dp
                    major -> 14.dp
                    else -> 7.dp
                }
                rotate(tick * 3.8f, pivot) {
                    drawLine(tint.copy(alpha = .18f + .82f * strength * strength),
                        Offset(center.x, 2.dp.toPx()), Offset(center.x, length.toPx()),
                        (if (major) 3.dp else 2.dp).toPx(), StrokeCap.Round)
                }
            }
        }
        Box(Modifier.padding(top = 40.dp).size(48.dp).background(
            Brush.linearGradient(listOf(Color(0xFF41B4FF), Color(0xFF2179F2), Color(0xFF1659CD))),
            RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
            Symbol(if (locked) "Lock" else "Unlocked", modifier = Modifier.size(26.dp), tint = Color.White)
        }
    }
}

@Composable
internal fun SessionTimer(
    duration: DurationInput, edit: () -> Unit, label: String, start: () -> Unit,
    option: String?, icon: String, open: () -> Unit, test: (() -> Unit)? = null
) {
    TimerLayout(face = { showDial ->
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClickLabel = "Edit duration", onClick = edit)
            .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (showDial) LockDial(locked = false)
            val total = duration.total
            if (total != null) TimerValue(durationLabel(total), size = 64, centered = true, accentSeconds = true)
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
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
    controls: @Composable ColumnScope.() -> Unit
) {
    TimerLayout(face = { showDial ->
        if (showDial) LockDial(locked = true)
        if (title != null) Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (showCountdown) {
            val time by produceState(initialValue = SystemClock.elapsedRealtime(), end) {
                value = SystemClock.elapsedRealtime()
                while (value < end) {
                    delay((end - value - 1) % 1000 + 1)
                    value = SystemClock.elapsedRealtime()
                }
            }
            TimerValue(DurationLabels.remaining(end - time), size = 64, centered = true, accentSeconds = true)
        }
        if (detail != null) Text(detail, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }, controls = controls)
}

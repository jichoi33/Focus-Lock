@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.focuslock.app

import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun SettingsDialog(activity: MainActivity, state: FocusSnapshot, close: () -> Unit) {
    val height = dialogBodyHeight()
    FocusDialog("Settings", close) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = height).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val b = state.breaks
            Caption("Lock settings")
            GroupCard {
                ActionRow("Emergency breaks", icon = "Clock", value = if (b.enabled) "${b.limit} per day" else "Off") {
                    activity.sheet = Sheet.Breaks
                }
                InsetDivider()
                ActionRow("Schedule reminders", icon = "Calendar", onClick = activity::openScheduleReminderSettings)
                state.notificationSetup?.let { missing ->
                    InsetDivider()
                    ActionRow(missing.label, icon = "Lock") { activity.openNotificationSetup(missing) }
                }
            }
            Caption("Celebrations")
            GroupCard {
                ActionRow("Celebration on unlock", icon = "Check", value = if (activity.autoCelebration) "On" else "Off") {
                    activity.sheet = Sheet.Celebration
                }
                InsetDivider()
                ActionRow("Preview celebration", icon = "Play") { activity.sheet = Sheet.Preview }
            }
            Caption("Support")
            GroupCard {
                ActionRow("Check for updates", icon = "Download") { activity.sheet = Sheet.Updates }
                val soft = activity.mode == FocusMode.Soft
                val active = if (soft) state.soft.active(SystemClock.elapsedRealtime()) else state.hard.active.isNotEmpty()
                if (!active) {
                    InsetDivider()
                    ActionRow("1-minute test", value = activity.mode.label) {
                        close()
                        if (soft) activity.startSoft(test = true) else activity.startHard(test = true)
                    }
                }
                DiagnosticsRows(activity, state, Sheet.Settings)
                if (!state.accessibility && Build.VERSION.SDK_INT >= 33 && soft) {
                    InsetDivider()
                    ActionRow("Accessibility setup help") { activity.sheet = Sheet.AccessibilityHelp }
                }
            }
        }
    }
}

@Composable
internal fun DiagnosticsRows(activity: MainActivity, state: FocusSnapshot, origin: Sheet) {
    val hasReport = SoftBlocker.testReport() != null
    val live = hasReport && SoftBlocker.liveReport()
    val now = SystemClock.elapsedRealtime()
    if (state.soft.active(now) && !state.soft.test && state.blockingConnected && !live && state.breaks.until <= now) {
        InsetDivider()
        ActionRow("Live diagnostics") {
            activity.diagnosticsOrigin = origin
            activity.sheet = Sheet.Diagnostics
        }
    }
    if (hasReport) {
        InsetDivider()
        ActionRow(if (live) "Live report" else "Test report") {
            activity.diagnosticsOrigin = origin
            activity.sheet = Sheet.Report
        }
    }
}

@Composable
internal fun BreaksDialog(activity: MainActivity, state: FocusSnapshot, close: () -> Unit) {
    val b = state.breaks
    val locked = b.sessionEnd > 0 || state.soft.test
    var enabled by remember { mutableStateOf(b.enabled) }
    var minutes by remember { mutableStateOf(b.minutes.toString()) }
    var uses by remember { mutableStateOf(b.limit.toString()) }
    FocusDialog("Emergency breaks", close) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = dialogBodyHeight()).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SwitchRow("Allow breaks", enabled, { enabled = it }, !locked)
            if (enabled) {
                val keyboard = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
                OutlinedTextField(minutes, { if (it.length <= 2 && it.all(Char::isDigit)) minutes = it },
                    label = { Text("Minutes per break") }, enabled = !locked, singleLine = true, keyboardOptions = keyboard, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(uses, { if (it.length <= 2 && it.all(Char::isDigit)) uses = it },
                    label = { Text("Breaks per day") }, enabled = !locked, singleLine = true, keyboardOptions = keyboard, modifier = Modifier.fillMaxWidth())
            }
            if (locked) Caption("Editable after Soft Lock ends.")
            else if (enabled) Caption("Refills at midnight.")
        }
        if (locked) PrimaryButton("Done", close)
        else PrimaryButton("Save", { activity.configureBreaks(enabled, if (enabled) minutes.toIntOrNull() ?: 0 else b.minutes,
            if (enabled) uses.toIntOrNull() ?: 0 else b.limit) })
    }
}

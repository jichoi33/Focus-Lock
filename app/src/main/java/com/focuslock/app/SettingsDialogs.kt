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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = FocusDesign.card, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(content = content)
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(.6f))
}

@Composable
internal fun SettingsDialog(activity: MainActivity, state: FocusSnapshot, close: () -> Unit) {
    val height = dialogBodyHeight()
    FocusDialog("Settings", close) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = height).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val b = state.breaks
            Caption("Locks")
            SettingsGroup {
                ActionRow("Emergency breaks", icon = "Clock", value = if (b.enabled) "${b.limit} per day" else "Off") {
                    activity.sheet = Sheet.Breaks
                }
                SettingsDivider()
                ActionRow("Schedule reminders", icon = "Calendar", onClick = activity::openScheduleReminderSettings)
                state.notificationSetup?.let { missing ->
                    SettingsDivider()
                    ActionRow(missing.label, icon = "Lock") { activity.openNotificationSetup(missing) }
                }
            }
            Caption("Celebrations")
            SettingsGroup {
                ActionRow("Celebration on unlock", icon = "Check", value = if (activity.autoCelebration) "On" else "Off") {
                    activity.sheet = Sheet.Celebration
                }
                SettingsDivider()
                ActionRow("Preview celebration", icon = "Play") { activity.sheet = Sheet.Preview }
            }
            Caption("Support")
            SettingsGroup {
                ActionRow("Check for updates", icon = "Download") { activity.sheet = Sheet.Updates }
                val soft = activity.mode == FocusMode.Soft
                val active = if (soft) state.soft.active(SystemClock.elapsedRealtime()) else state.hard.active.isNotEmpty()
                if (!active) {
                    SettingsDivider()
                    ActionRow("1-minute test", value = activity.mode.label) {
                        close()
                        if (soft) activity.startSoft(test = true) else activity.startHard(test = true)
                    }
                }
                DiagnosticsRows(activity, state, Sheet.Settings)
                if (!state.accessibility && Build.VERSION.SDK_INT >= 33 && soft) {
                    SettingsDivider()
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
        SettingsDivider()
        ActionRow("Live diagnostics") {
            activity.diagnosticsOrigin = origin
            activity.sheet = Sheet.Diagnostics
        }
    }
    if (hasReport) {
        SettingsDivider()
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
    var enabled by rememberSaveable(locked) { mutableStateOf(b.enabled) }
    var minutes by rememberSaveable(locked) { mutableIntStateOf(b.minutes.coerceIn(1, 60)) }
    var uses by rememberSaveable(locked) { mutableIntStateOf(b.limit.coerceIn(1, 20)) }
    FocusDialog("Emergency breaks", close, onConfirm = {
        if (locked) close() else activity.configureBreaks(enabled, minutes, uses)
    }, confirmLabel = if (locked) "Done" else "Save", bottom = true) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (locked) {
                SettingsGroup {
                    if (b.enabled) {
                        BreakValue("Minutes per break", b.minutes.toString())
                        SettingsDivider()
                        BreakValue("Breaks per day", b.limit.toString())
                    } else BreakValue("Allow breaks", "Off")
                }
                Caption("Editable after Soft Lock ends.")
            } else {
                SwitchRow("Allow breaks", enabled, { enabled = it })
                if (enabled) {
                    WheelLabels("Minutes per break", "Breaks per day")
                    WheelRow(Modifier.widthIn(max = 320.dp)) { height ->
                        NumberWheel("Minutes per break", minutes, 1..60, height,
                            Modifier.weight(1f), Int::toString) { minutes = it }
                        NumberWheel("Breaks per day", uses, 1..20, height,
                            Modifier.weight(1f), Int::toString) { uses = it }
                    }
                    Caption("Refills at midnight.")
                }
            }
        }
    }
}

@Composable
private fun BreakValue(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

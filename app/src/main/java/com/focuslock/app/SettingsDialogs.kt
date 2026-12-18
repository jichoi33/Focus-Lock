@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.focuslock.app

import android.os.Build
import android.os.SystemClock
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
                if (Build.VERSION.SDK_INT >= 35) {
                    SettingsDivider()
                    SwitchRow("Soft Lock grayscale", activity.grayscale, activity::toggleGrayscale, icon = "Contrast")
                    if (activity.grayscale && state.soft.active(SystemClock.elapsedRealtime())) {
                        SettingsDivider()
                        ActionRow("Retry grayscale", description = "Use if the screen is still in color.") {
                            SoftGrayscale.reapply(activity)
                        }
                    }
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
                if (!state.blockingConnected && soft) {
                    SettingsDivider()
                    ActionRow("Accessibility setup help") { activity.sheet = Sheet.AccessibilityHelp }
                }
            }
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
    var selected by rememberSaveable(locked) { mutableStateOf(ArrayList(b.blockedApps)) }
    var picking by rememberSaveable(locked) { mutableStateOf(false) }
    val title = "Blocked during breaks"
    if (picking && !locked) {
        val back = { picking = false }
        LoadApps(activity, title, back, false) { entries ->
            val initial = remember(entries, selected) { selected.intersect(entries.map { it.id }.toSet()) }
            AppPickerDialog(activity, title, entries, initial, close = back) {
                selected = ArrayList(it)
                back()
            }
        }
        return
    }
    FocusDialog("Emergency breaks", close, onConfirm = {
        if (locked) close() else activity.configureBreaks(enabled, minutes, uses, selected.toSet())
    }, confirmLabel = if (locked) "Done" else "Save", bottom = true) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (locked) {
                SettingsGroup {
                    if (b.enabled) {
                        BreakValue("Minutes per break", b.minutes.toString())
                        SettingsDivider()
                        BreakValue("Breaks per day", b.limit.toString())
                        SettingsDivider()
                        val apps = if (b.blockedApps.isEmpty()) emptyList() else
                            appChoices(activity, false)?.filter { it.id in b.blockedApps }
                        BreakValue(title, apps?.size?.toString() ?: "…")
                        if (!apps.isNullOrEmpty()) {
                            Caption(apps.joinToString { it.label },
                                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
                        }
                    } else BreakValue("Allow breaks", "Off")
                }
                Caption("Editable after Soft Lock ends.")
            } else {
                SwitchRow("Allow breaks", enabled, { enabled = it })
                if (enabled) {
                    WheelLabels("Minutes per break", "Breaks per day")
                    WheelRow(Modifier.widthIn(max = 320.dp)) { height ->
                        MinuteWheel("Minutes per break", minutes, 5..60, height, Modifier.weight(1f)) { minutes = it }
                        NumberWheel("Breaks per day", uses, 1..20, height,
                            Modifier.weight(1f), Int::toString) { uses = it }
                    }
                    Caption("Refills at midnight.")
                    SettingsGroup {
                        ActionRow(title, description = "Only these apps are blocked on a break.",
                            value = appCount(activity, selected.toSet(), false), icon = "Lock") {
                            picking = true
                        }
                    }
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

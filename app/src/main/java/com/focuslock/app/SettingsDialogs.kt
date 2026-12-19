@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.focuslock.app

import android.content.ClipData
import android.content.ClipboardManager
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
                if (SoftGrayscale.galaxy) {
                    SettingsDivider()
                    GalaxyRoutineGuide(activity)
                } else if (Build.VERSION.SDK_INT >= 35) {
                    SettingsDivider()
                    SwitchRow("Soft Lock grayscale", activity.grayscale, activity::toggleGrayscale, icon = "Contrast")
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
private fun GalaxyRoutineGuide(activity: MainActivity) {
    var open by rememberSaveable { mutableStateOf(false) }
    ActionRow("Samsung Modes", icon = "Contrast",
        description = "Link Soft Lock to a mode for grayscale or other settings.") {
        open = true
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Samsung Modes") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("1. Choose a mode", style = MaterialTheme.typography.titleMedium)
                Text("In Modes and Routines, create a custom mode. Add Grayscale or any settings you want during Soft Lock.")
                Text("2. Create two routines", style = MaterialTheme.typography.titleMedium)
                Text("For each routine, choose If → Notification received → Focus Lock → Specific keyword. Copy a phrase below. Under Then, turn your mode on or off.")
                RoutineKeyword(activity, SoftGrayscale.START_TEXT, "Turn mode on")
                RoutineKeyword(activity, SoftGrayscale.STOP_TEXT, "Turn mode off")
                Caption("Allow Focus Lock notifications, then try a 1-minute test. Keep the mode actions in your routines and update both keywords if you used an older version.")
            }
        },
        dismissButton = { TextButton(onClick = activity::openRoutineNotifications) { Text("Notifications") } },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Got it") } }
    )
}

@Composable
private fun RoutineKeyword(activity: MainActivity, keyword: String, action: String) {
    Surface(
        onClick = {
            activity.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Focus Lock", keyword))
            if (Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(
                activity, "Keyword copied", android.widget.Toast.LENGTH_SHORT).show()
        },
        shape = FocusDesign.card,
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(keyword, style = MaterialTheme.typography.titleSmall)
                Caption(action)
            }
            Text("Copy", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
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
    val addOnly = locked && b.enabled && !state.soft.test
    var picking by rememberSaveable(locked, state.softSessionId) { mutableStateOf(false) }
    val title = "Blocked during breaks"
    if (picking && addOnly) {
        val back = { picking = false }
        val pickerTitle = "Add apps to block on breaks"
        LoadApps(activity, pickerTitle, back, false) { entries ->
            val available = remember(entries, b.blockedApps) { entries.filterNot { it.id in b.blockedApps } }
            AppPickerDialog(activity, pickerTitle, available, emptySet(), close = back, action = "Add") { ids ->
                if (ids.isEmpty()) return@AppPickerDialog back()
                val names = available.filter { it.id in ids }.joinToString("\n") { it.label }
                activity.prompt = Prompt("Block during breaks?",
                    "$names\n\nApplies to current and future breaks. You can remove apps after Soft Lock ends.",
                    "Block") {
                    activity.addBreakApps(state.softSessionId, ids)
                    back()
                }
            }
        }
        return
    }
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
                        val count = apps?.size?.toString() ?: "…"
                        if (addOnly) {
                            ActionRow(title, description = "Add apps", value = count, icon = "Lock") {
                                picking = true
                            }
                        } else BreakValue(title, count)
                        if (!apps.isNullOrEmpty()) {
                            Caption(apps.joinToString { it.label },
                                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
                        }
                    } else BreakValue("Allow breaks", "Off")
                }
                Caption(if (addOnly) "You can only add apps until Soft Lock ends."
                    else "Editable after Soft Lock ends.")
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

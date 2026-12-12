@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.focuslock.app

import androidx.compose.ui.draw.clip
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@Composable
internal fun ScheduleDialog(activity: MainActivity, rule: Rule) {
    val repeating = rule.repeats()
    val originalDuration = DurationInput.of(rule.requestedDuration().coerceIn(1, Rule.MAX_LOCK_MINUTES))
    var preset by rememberSaveable { mutableStateOf(rule.days.takeIf { it in repeatDayPresets }) }
    var customDays by rememberSaveable { mutableStateOf(rule.days.takeUnless { it in repeatDayPresets }) }
    val days = preset ?: customDays ?: rule.days
    var startMinute by rememberSaveable { mutableIntStateOf(rule.startMinute) }
    var endMinute by rememberSaveable { mutableIntStateOf(rule.repeatEndMinute()) }
    var firstAt by rememberSaveable { mutableLongStateOf(rule.from) }
    var duration by rememberSaveable(stateSaver = listSaver(
        save = { listOf(it.hours, it.minutes) },
        restore = { DurationInput(it[0], it[1]) }
    )) { mutableStateOf(originalDuration) }
    var dateDialog by rememberSaveable { mutableStateOf(false) }
    var timeField by rememberSaveable { mutableStateOf<String?>(null) }
    var dateDay by rememberSaveable {
        mutableLongStateOf(Instant.ofEpochMilli(firstAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay())
    }
    val date = LocalDate.ofEpochDay(dateDay)
    val changed = if (repeating) {
        days != rule.days || startMinute != rule.startMinute || endMinute != rule.repeatEndMinute()
    } else {
        firstAt != rule.from || duration != originalDuration
    }
    val close = {
        if (changed) activity.prompt = Prompt("Discard schedule edits?", "Your unsaved changes will be lost.",
            "Discard changes", confirm = activity::dismissSchedule)
        else activity.dismissSchedule()
    }
    val saved = activity.snapshot?.rules.orEmpty()
    val draft = remember(rule, days, startMinute, endMinute) {
        rule.withRepeatTimes(days, startMinute, endMinute).also {
            if (!rule.sameScheduleWindow(it)) it.skippedThrough = 0
        }
    }
    val conflicts = remember(saved, draft) {
        if (repeating && days != 0) Rule.continuousSchedule(saved, draft) else emptyList()
    }
    FocusDialog(if (repeating) "Repeating lock" else "One-time lock", close, {
        if (repeating) activity.saveRepeatingSchedule(rule, days, startMinute, endMinute)
        else activity.saveOneTimeSchedule(rule, firstAt, duration)
    }, "Save", bottom = true, sidePadding = 16.dp,
        confirmEnabled = if (repeating) days != 0 && conflicts.isEmpty() else duration.total != null) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = dialogBodyHeight())
            .verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (repeating) {
                val startField: @Composable (Modifier) -> Unit = { modifier ->
                    ScheduleTimeField("Starts at", activity.timeLabel(startMinute), modifier) {
                        timeField = "Start time"
                    }
                }
                val endField: @Composable (Modifier) -> Unit = { modifier ->
                    ScheduleTimeField("Ends at", activity.timeLabel(endMinute), modifier,
                        nextDay = endMinute <= startMinute) { timeField = "End time" }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val threshold = if (activity.use24Hour) 224.dp else 276.dp
                    if (maxWidth < threshold * LocalDensity.current.fontScale) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            startField(Modifier.fillMaxWidth())
                            endField(Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            startField(Modifier.weight(1f).fillMaxHeight())
                            endField(Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }
                ScheduleDayPresets(preset) { selection ->
                    if (selection == null && customDays == null) customDays = days
                    preset = selection
                }
                if (preset == null) {
                    ScheduleDayPicker(days) { customDays = it }
                }
                when {
                    days == 0 -> Caption("Choose at least one start day.")
                    conflicts.isNotEmpty() -> {
                        Text("No unlock time. Leave a gap in your weekly schedules.",
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        conflicts.drop(1).forEach { Caption(activity.scheduleDescription(it)) }
                    }
                    draft.enabled -> ScheduleNotice(activity, saved, draft)
                }
            } else {
                GroupCard {
                    ActionRow("Start", value = activity.dateLabel(firstAt)) { dateDialog = true }
                }
                DurationFields(duration) { duration = it }
            }
            if (rule.name != null) {
                TextButton(onClick = { activity.deleteSchedule(rule) }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (dateDialog) {
        DateDialog(date, { dateDialog = false }) { selected ->
            dateDay = selected.toEpochDay()
            dateDialog = false
            timeField = "Start time"
        }
    }
    timeField?.let { title ->
        val localTime = Instant.ofEpochMilli(firstAt).atZone(ZoneId.systemDefault())
        val initial = when {
            !repeating -> localTime.hour * 60 + localTime.minute
            title == "End time" -> endMinute
            else -> startMinute
        }
        ScheduleTimeDialog(title, initial, activity.use24Hour, { timeField = null }) { selected ->
            when {
                !repeating -> firstAt = Rule.atMinute(date, selected, ZoneId.systemDefault())
                title == "End time" -> endMinute = selected
                else -> startMinute = selected
            }
            timeField = null
        }
    }
}

@Composable
private fun ScheduleNotice(activity: MainActivity, saved: List<Rule>, draft: Rule) {
    val clock by produceState(SessionClock(activity), saved, draft) {
        while (true) {
            value = SessionClock(activity)
            delay(Rule.MINUTE - value.wall % Rule.MINUTE)
        }
    }
    val run = remember(saved, draft, clock) {
        LockPreview.schedule(saved, draft, clock.wall, clock.elapsed, clock.boot, ZoneId.systemDefault())
    } ?: return
    val start = if (run.start() == clock.wall) "Now" else activity.dateLabel(run.start())
    if (run.end() == 0L) {
        TimingNotice("No upcoming unlock found", "Check overlapping schedules.")
    } else {
        val duration = run.end() - run.start()
        val hours = duration / (60 * Rule.MINUTE)
        val label = if (duration % (60 * Rule.MINUTE) == 0L) {
            if (hours == 1L) "1 hour" else "$hours hours"
        } else DurationLabels.remaining(duration)
        TimingNotice("$label straight", "$start → ${activity.dateLabel(run.end())}")
    }
}

@Composable
private fun ScheduleDayPresets(selected: Int?, onSelect: (Int?) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    val choices = repeatDayPresets.entries.map { (mask, label) -> mask to label } + (null to "Custom")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 232.dp && fontScale <= 1.3f) 2 else 1
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            choices.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (mask, label) ->
                        FilterChip(
                            selected = selected == mask,
                            onClick = { onSelect(mask) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { role = Role.RadioButton },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleDayPicker(days: Int, onChange: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val diameter = 48.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val oneRow = maxWidth >= diameter * 7
        val gap = if (oneRow) ((maxWidth - diameter * 7) / 6).coerceAtMost(6.dp) else 6.dp
        val perRow = if (oneRow) 7 else ((maxWidth + gap) / (diameter + gap)).toInt().coerceIn(1, 4)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(gap)) {
            focusDays.indices.chunked(perRow).forEach { weekRow ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    weekRow.forEach { index ->
                        val bit = 1 shl index
                        val selected = days and bit != 0
                        // The hit target stays at least 48dp. Clip the ripple to the visible circle.
                        val circle = androidx.compose.foundation.shape.CircleShape
                        val ink = if (selected) colors.onPrimary else colors.onSurfaceVariant
                        val input = remember { MutableInteractionSource() }
                        Box(Modifier.size(diameter).toggleable(
                            value = selected, interactionSource = input, indication = null,
                            role = Role.Checkbox, onValueChange = { onChange(days xor bit) }
                        ).padding(4.dp)) {
                            Box(Modifier.fillMaxSize().clip(circle)
                                .background(if (selected) colors.primary else colors.surfaceContainerHighest)
                                .indication(input, ripple()), contentAlignment = Alignment.Center) {
                                Text(focusDays[index], style = MaterialTheme.typography.bodySmall,
                                    color = ink, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                                if (selected) Symbol("Check", modifier = Modifier.align(Alignment.TopCenter)
                                    .padding(top = 1.dp).size(10.dp), tint = ink)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleTimeField(label: String, time: String, modifier: Modifier,
                              nextDay: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(16.dp),
        color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(time, style = MaterialTheme.typography.titleLarge)
            if (nextDay) Text("Next day", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun DateDialog(date: LocalDate, dismiss: () -> Unit, onDate: (LocalDate) -> Unit) {
    val picker = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(onDismissRequest = dismiss,
        confirmButton = {
            TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                val selected = picker.selectedDateMillis ?: return@TextButton
                onDate(Instant.ofEpochMilli(selected).atZone(ZoneOffset.UTC).toLocalDate())
            }) { Text("Next") }
        }, dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } }) {
        DatePicker(picker, modifier = Modifier.heightIn(max = dialogBodyHeight().coerceAtLeast(290.dp))
            .verticalScroll(rememberScrollState()))
    }
}

@Composable
private fun ScheduleTimeDialog(title: String, initial: Int, use24Hour: Boolean, dismiss: () -> Unit, onTime: (Int) -> Unit) {
    val initialHour = initial / 60
    var hour by rememberSaveable(initial, use24Hour) {
        mutableIntStateOf(if (use24Hour) initialHour else (initialHour + 11) % 12 + 1)
    }
    var minute by rememberSaveable(initial) { mutableIntStateOf(initial % 60) }
    var period by rememberSaveable(initial) { mutableIntStateOf(initialHour / 12) }
    FocusDialog(title, dismiss, {
        val hourOfDay = if (use24Hour) hour else hour % 12 + period * 12
        onTime(hourOfDay * 60 + minute)
    }, bottom = true) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth()) {
                for (label in if (use24Hour) listOf("Hours", "Minutes") else listOf("Hours", "Minutes", "AM/PM")) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Caption(label) }
                }
            }
            WheelRow { rowHeight ->
                NumberWheel("Hours", hour, if (use24Hour) 0..23 else 1..12, rowHeight, Modifier.weight(1f),
                    format = { if (use24Hour) it.toString().padStart(2, '0') else it.toString() }) { hour = it }
                NumberWheel("Minutes", minute, 0..59, rowHeight, Modifier.weight(1f),
                    format = { it.toString().padStart(2, '0') }) { minute = it }
                if (!use24Hour) NumberWheel("AM/PM", period, 0..1, rowHeight, Modifier.weight(1f),
                    format = { if (it == 0) "AM" else "PM" }) { period = it }
            }
        }
    }
}

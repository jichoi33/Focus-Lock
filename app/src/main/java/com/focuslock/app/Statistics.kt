@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.focuslock.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private val dayLabel = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val dateLabel = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

private data class DayStats(val date: LocalDate, val millis: Long, val sessions: Long, val breaks: Long)

private data class StatsReport(
    val protectedMillis: Long,
    val sessions: Long,
    val breaks: Long,
    val activeDays: Int,
    val days: List<DayStats> = emptyList()
)

private fun readStats(history: FocusHistory, allTime: Boolean): StatsReport {
    val today = LocalDate.now()
    val dates = if (allTime) history.recordedDates().sorted() else (6L downTo 0L).map(today::minusDays)
    val days = dates.map { date ->
        DayStats(date, history.protectedMillis(date), history.sessions(date), history.breaks(date))
    }
    return StatsReport(days.sumOf { it.millis }, days.sumOf { it.sessions },
        days.sumOf { it.breaks }, days.count { it.millis > 0 }, days)
}

private fun focusTime(millis: Long): String = DurationLabels.elapsed(millis)

@Composable
internal fun StatisticsDialog(activity: MainActivity, initialMode: FocusMode, close: () -> Unit) {
    // Comparing modes here must not switch the home tab or reset the time period.
    var mode by rememberSaveable { mutableStateOf(initialMode) }
    val history = remember(activity, mode) { FocusHistory(activity, mode == FocusMode.Soft) }
    var allTime by rememberSaveable { mutableStateOf(false) }
    var historyOpen by rememberSaveable(mode) { mutableStateOf(false) }
    var shown by rememberSaveable(mode, allTime) { mutableIntStateOf(14) }
    val report by key(history, allTime) {
        val initial = remember { readStats(history, allTime) }
        produceState(initial) {
            while (true) {
                value = readStats(history, allTime)
                delay(5_000)
            }
        }
    }
    FocusDialog("Statistics", close, bottom = true, sidePadding = 16.dp) {
        val scroll = rememberScrollState()
        Column(
            Modifier.weight(1f, fill = false).heightIn(max = 660.dp).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ModeControl(mode, { mode = it })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !allTime, onClick = { allTime = false }, label = { Text("Last 7 days") })
                FilterChip(selected = allTime, onClick = { allTime = true }, label = { Text("All time") })
            }
            if (report.protectedMillis == 0L && report.sessions == 0L && report.breaks == 0L) {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Symbol("Chart", tint = MaterialTheme.colorScheme.primary)
                    Text("No ${mode.label} activity", style = MaterialTheme.typography.titleMedium)
                    if (!allTime) Caption("${report.days.first().date.format(dateLabel)} – ${report.days.last().date.format(dateLabel)}")
                }
            } else {
                val first = report.days.first().date
                val periodDays = if (allTime) (LocalDate.now().toEpochDay() - first.toEpochDay() + 1).coerceAtLeast(1) else 7L
                TimerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Caption("Protected time")
                        TimerValue(focusTime(report.protectedMillis), size = 36)
                        Text("Daily average  ${focusTime(report.protectedMillis / periodDays)}",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                if (!allTime) FocusChart(report.days)
                GroupCard {
                    StatRow("Sessions started", report.sessions.toString())
                    InsetDivider()
                    if (mode == FocusMode.Soft) {
                        StatRow("Emergency breaks", report.breaks.toString())
                        InsetDivider()
                    }
                    StatRow("Days with focus", if (allTime) report.activeDays.toString() else "${report.activeDays} of 7")
                }
                ActionRow("Daily history", value = if (historyOpen) "Hide" else "Show") { historyOpen = !historyOpen }
                if (historyOpen) {
                    GroupCard {
                        report.days.asReversed().take(shown).forEachIndexed { index, day ->
                            if (index > 0) InsetDivider()
                            StatRow(day.date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)),
                                "${focusTime(day.millis)}\n${day.sessionCount()}")
                        }
                    }
                    if (report.days.size > shown) androidx.compose.material3.TextButton(onClick = { shown += 14 }) { Text("Show earlier days") }
                }
                if (historyOpen) Caption(if (mode == FocusMode.Soft) "Tests and breaks are excluded."
                    else "Tests are excluded.")
            }
        }
    }
}

private fun DayStats.sessionCount() = "$sessions " + if (sessions == 1L) "session" else "sessions"

@Composable
private fun FocusChart(days: List<DayStats>) {
    val peak = days.maxOf { it.millis }.coerceAtLeast(1)
    val colors = MaterialTheme.colorScheme
    // Day identity survives the five-second refresh and never moves to another date at midnight.
    var selectedDate by rememberSaveable { mutableStateOf<Long?>(null) }
    val detail = days.find { it.date.toEpochDay() == selectedDate }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth / days.size < 38.dp * LocalDensity.current.fontScale
        Row(Modifier.fillMaxWidth()) {
            days.forEach { day ->
                val label = day.date.format(dayLabel)
                val chosen = detail?.date == day.date
                val today = day.date == days.last().date
                val shape = RoundedCornerShape(12.dp)
                Column(Modifier.weight(1f).clip(shape)
                    .background(if (chosen) colors.primaryContainer else colors.surface)
                    .then(if (chosen) Modifier.border(1.dp, colors.primary, shape) else Modifier)
                    .clickable(role = Role.Button, onClickLabel = if (chosen) "Hide details" else "Show day") {
                        selectedDate = if (chosen) null else day.date.toEpochDay()
                    }
                    .semantics(mergeDescendants = true) {
                        selected = chosen
                        contentDescription = (if (today) "Today, " else "") + "${day.date.format(dateLabel)}, ${focusTime(day.millis)}, ${day.sessionCount()}"
                    }.padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(Modifier.height(64.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        val height = if (day.millis == 0L) 3.dp else
                            (64 * day.millis.toFloat() / peak).dp.coerceAtLeast(5.dp)
                        val color = when {
                            day.millis == 0L -> colors.outlineVariant
                            chosen || today -> colors.primary
                            else -> colors.secondary.copy(alpha = if (detail != null) 0.55f else 0.8f)
                        }
                        Box(Modifier.width(if (chosen) 21.dp else if (today) 18.dp else 14.dp).height(height)
                            .background(color, RoundedCornerShape(6.dp)))
                    }
                    Text(if (compact) day.date.dayOfMonth.toString() else label,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (chosen || today) FontWeight.Bold else FontWeight.Normal,
                        color = if (chosen || today) colors.primary else colors.onSurfaceVariant)
                    Box(Modifier.width(14.dp).height(3.dp).background(
                        if (today) colors.primary else androidx.compose.ui.graphics.Color.Transparent, shape))
                }
            }
        }
    }
    Text("${days.first().date.format(dateLabel)} – ${days.last().date.format(dateLabel)}",
        modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    if (detail != null) {
        val selectedDay = if (detail.date == days.last().date) "Today" else detail.date.format(dateLabel)
        Text("$selectedDay   ${focusTime(detail.millis)}   ${detail.sessionCount()}",
            modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium,
            color = colors.primary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(label, Modifier.align(Alignment.CenterVertically).padding(end = 8.dp),
            style = MaterialTheme.typography.bodyMedium)
        Text(value, Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.titleMedium)
    }
}

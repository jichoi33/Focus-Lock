@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.focuslock.app

import androidx.compose.foundation.background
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
internal fun StatisticsDialog(activity: MainActivity, mode: FocusMode, close: () -> Unit) {
    val history = remember(activity, mode) { FocusHistory(activity, mode == FocusMode.Soft) }
    var allTime by rememberSaveable(mode) { mutableStateOf(false) }
    var historyOpen by rememberSaveable(mode) { mutableStateOf(false) }
    var shown by rememberSaveable(mode, allTime) { mutableStateOf(14) }
    val report by key(history, allTime) {
        val initial = remember { readStats(history, allTime) }
        produceState(initial) {
            while (true) {
                value = readStats(history, allTime)
                delay(5_000)
            }
        }
    }
    FocusDialog("${mode.label} statistics", close, bottom = true, sidePadding = 12.dp) {
        Column(
            Modifier.weight(1f, fill = false).heightIn(max = 610.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !allTime, onClick = { allTime = false }, label = { Text("Last 7 days") })
                FilterChip(selected = allTime, onClick = { allTime = true }, label = { Text("All time") })
            }
            TimerCard {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Caption("Protected time")
                    TimerValue(focusTime(report.protectedMillis), size = 32)
                }
            }
            if (!allTime) FocusChart(report.days)
            GroupCard {
                val first = report.days.firstOrNull()?.date ?: LocalDate.now()
                val periodDays = if (allTime) (LocalDate.now().toEpochDay() - first.toEpochDay() + 1).coerceAtLeast(1) else 7L
                StatRow("Daily average", focusTime(report.protectedMillis / periodDays))
                InsetDivider()
                StatRow("Sessions started", report.sessions.toString())
                InsetDivider()
                if (mode == FocusMode.Soft) {
                    StatRow("Emergency breaks", report.breaks.toString())
                    InsetDivider()
                }
                StatRow("Days with focus", if (allTime) report.activeDays.toString() else "${report.activeDays} of 7")
            }
            if (report.days.isNotEmpty()) {
                ActionRow("Daily history", value = if (historyOpen) "Hide" else "Show") { historyOpen = !historyOpen }
            }
            if (historyOpen && report.days.isNotEmpty()) {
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
                val shape = RoundedCornerShape(12.dp)
                Column(Modifier.weight(1f).clip(shape)
                    .background(if (chosen) colors.primaryContainer else colors.surface)
                    .clickable(role = Role.Button, onClickLabel = if (chosen) "Hide details" else "Show day") {
                        selectedDate = if (chosen) null else day.date.toEpochDay()
                    }
                    .semantics(mergeDescendants = true) {
                        selected = chosen
                        contentDescription = "${day.date.format(dateLabel)}, ${focusTime(day.millis)}, ${day.sessionCount()}"
                    }.padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(Modifier.height(64.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        val height = if (day.millis == 0L) 3.dp else
                            (64 * day.millis.toFloat() / peak).dp.coerceAtLeast(5.dp)
                        val color = when {
                            day.millis == 0L -> colors.outlineVariant
                            detail == null || chosen -> colors.primary
                            else -> colors.secondary
                        }
                        Box(Modifier.width(if (chosen) 20.dp else 15.dp).height(height)
                            .background(color, RoundedCornerShape(6.dp)))
                    }
                    Text(if (compact) day.date.dayOfMonth.toString() else label,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                        color = if (chosen) colors.primary else colors.onSurfaceVariant)
                }
            }
        }
    }
    // Reuse the date line for a selection so the chart stays put when the user taps across it.
    val summary = if (detail == null) {
        "${days.first().date.format(dateLabel)} – ${days.last().date.format(dateLabel)}"
    } else {
        "${detail.date.format(dateLabel)}   ${focusTime(detail.millis)}   ${detail.sessionCount()}"
    }
    Text(summary, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium,
        color = if (detail == null) colors.onSurfaceVariant else colors.primary,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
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

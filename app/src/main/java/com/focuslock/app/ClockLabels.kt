package com.focuslock.app

import android.content.Context
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Local wall-clock labels, shared by Compose, alarms and notifications. */
internal object ClockLabels {
    private val date = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)
    private val clock24 = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
    private val clock12 = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

    @JvmStatic fun is24Hour(context: Context) = DateFormat.is24HourFormat(context.applicationContext)

    fun time(minute: Int, use24Hour: Boolean): String =
        formatter(use24Hour).format(LocalTime.of(minute / 60, minute % 60))

    @JvmStatic fun deadline(millis: Long, now: Long, use24Hour: Boolean, action: String): String {
        val zone = ZoneId.systemDefault()
        val end = Instant.ofEpochMilli(millis).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val time = formatter(use24Hour).format(end)
        return when (end.toLocalDate()) {
            today -> "$action at $time"
            today.plusDays(1) -> "$action tomorrow at $time"
            else -> "$action on ${date.format(end)} at $time"
        }
    }

    @JvmStatic fun nextMidnight(now: Long): Long {
        val zone = ZoneId.systemDefault()
        return Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1)
            .atStartOfDay(zone).toInstant().toEpochMilli()
    }

    @JvmStatic fun dateTime(millis: Long, use24Hour: Boolean): String {
        val local = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        return "${date.format(local)}, ${formatter(use24Hour).format(local)}"
    }

    private fun formatter(use24Hour: Boolean) = if (use24Hour) clock24 else clock12
}

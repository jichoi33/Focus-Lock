package com.focuslock.app

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.core.os.bundleOf
import java.time.ZonedDateTime

internal class HardLockViewModel : ViewModel() {
    private var restored = false
    internal var quickDuration by mutableStateOf(DurationInput.of(DEFAULT_HARD_MINUTES))
    internal var scheduleForReview: Rule? = null
    internal var schedule by mutableStateOf<Rule?>(null)

    fun restore(savedInstanceState: Bundle?) {
        if (restored) return
        restored = true
        quickDuration = savedInstanceState.readDuration("hard", DurationInput.of(DEFAULT_HARD_MINUTES))
        schedule = savedInstanceState?.getBundle("schedule_editor")?.readSchedule()
        scheduleForReview = savedInstanceState?.getBundle("schedule_review")?.readSchedule()
    }

    fun save(outState: Bundle) {
        outState.putString("hard_hours", quickDuration.hours)
        outState.putString("hard_minutes", quickDuration.minutes)
        outState.putBundle("schedule_editor", schedule?.saveSchedule())
        outState.putBundle("schedule_review", scheduleForReview?.saveSchedule())
    }

    fun beginSchedule(repeating: Boolean) {
        schedule = Rule().apply {
            val nextHour = ZonedDateTime.now().plusHours(1).withSecond(0).withNano(0)
            from = nextHour.plusMinutes((5 - nextHour.minute % 5) % 5L).toInstant().toEpochMilli()
            to = from + (quickDuration.total ?: DEFAULT_HARD_MINUTES) * Rule.MINUTE
            days = if (repeating) 31 else 0
            startMinute = 22 * 60
            endMinute = 7 * 60
        }
    }

    private fun Rule.saveSchedule() = bundleOf(
        "id" to id, "name" to name, "enabled" to enabled, "days" to days,
        "start" to startMinute, "end" to endMinute, "duration" to durationMinutes,
        "from" to from, "to" to to, "skipped" to skippedThrough
    )

    private fun Bundle.readSchedule() = Rule().apply {
        val data = this@readSchedule
        id = requireNotNull(data.getString("id"))
        name = data.getString("name")
        enabled = data.getBoolean("enabled")
        days = data.getInt("days")
        startMinute = data.getInt("start")
        endMinute = data.getInt("end")
        durationMinutes = data.getInt("duration")
        from = data.getLong("from")
        to = data.getLong("to")
        skippedThrough = data.getLong("skipped")
    }
}

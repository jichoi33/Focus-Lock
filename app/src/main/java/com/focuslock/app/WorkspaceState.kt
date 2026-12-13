package com.focuslock.app

import android.os.Bundle
import androidx.compose.runtime.saveable.listSaver

internal enum class Sheet(val key: String) {
    Settings("settings"),
    Statistics("statistics"),
    Updates("updates"),
    Diagnostics("live-diagnostics"),
    Report("test-report"),
    AccessibilityHelp("accessibility-help"),
    Rules("rules"),
    Extend("extend"),
    ActiveRules("tighten"),
    TightenApps("tighten-apps"),
    TightenSites("tighten-sites"),
    CurrentApps("current-apps"),
    CurrentSites("current-sites"),
    Apps("apps"),
    Sites("sites"),
    Breaks("breaks"),
    Celebration("celebration"),
    Schedules("schedules"),
    Duration("duration"),
    Preview("celebration-preview");

    companion object {
        fun restore(key: String?) = entries.firstOrNull { it.key == key }
    }
}

internal enum class FocusMode(val label: String) {
    Hard("Hard Lock"), Soft("Soft Lock")
}

internal data class DurationInput(val hours: String = "0", val minutes: String = "30") {
    val total: Int?
        get() {
            val hour = (hours.ifBlank { "0" }).toIntOrNull() ?: return null
            val minute = (minutes.ifBlank { "0" }).toIntOrNull() ?: return null
            if (hour !in 0..(Rule.MAX_LOCK_MINUTES / 60) || minute !in 0..59) return null
            return (hour * 60 + minute).takeIf {
                it in 1..Rule.DAY || (it <= Rule.MAX_LOCK_MINUTES && it > Rule.DAY && it % Rule.DAY == 0)
            }
        }

    companion object {
        val Saver = listSaver<DurationInput, String>(
            save = { listOf(it.hours, it.minutes) },
            restore = { DurationInput(it[0], it[1]) }
        )
        fun of(total: Int) = DurationInput((total / 60).toString(), (total % 60).toString())
    }
}

internal data class Prompt(
    val title: String, val text: String, val action: String,
    val timing: SoftTiming? = null,
    val cancel: () -> Unit = {}, val testDiagnostics: ((Boolean) -> Unit)? = null,
    val confirm: () -> Unit
)

internal data class SoftTiming(
    val ends: String,
    val unlock: String?,
    val hardWarning: String?,
    val notices: List<String>
)

internal data class HardStartReview(
    val unlock: String?,
    val extension: String?,
    val updated: Boolean,
    val confirm: () -> Unit
)

internal enum class NotificationSetup(val label: String) {
    App("Enable notifications"),
    HardChannel("Enable Hard Lock notifications"),
    SoftChannel("Enable Soft Lock notifications"),
    LockScreen("Show notifications on lock screen")
}

internal enum class SoftConnection(val needsHelp: Boolean) {
    Off(true), Connecting(false), Disconnected(true), Connected(false)
}

internal data class FocusSnapshot(
    val rules: List<Rule>,
    val hard: Rule.State,
    val hardEndElapsed: Long,
    val hardEnforced: Boolean,
    val keyguardLocked: Boolean,
    val soft: SoftStore.Session,
    val softSessionId: String,
    val secure: Boolean,
    val admin: Boolean,
    val alarms: Boolean,
    val notificationSetup: NotificationSetup?,
    val hardLockScreen: Boolean,
    val softNotifications: Boolean,
    val softConnection: SoftConnection,
    val breaks: EmergencyBreaks
) {
    val blockingConnected get() = softConnection == SoftConnection.Connected
}

internal const val DEFAULT_HARD_MINUTES = 60
internal const val DEFAULT_REPEAT_NAME = "Repeating lock"

internal val repeatDayPresets = mapOf(127 to "Every day", 31 to "Weekdays", 96 to "Weekends")
internal val focusDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

internal fun repeatingDaysLabel(mask: Int): String = repeatDayPresets[mask]
    ?: focusDays.filterIndexed { index, _ -> mask and (1 shl index) != 0 }.joinToString(", ")

internal fun durationLabel(total: Int): String = DurationLabels.fromMinutes(total)

internal fun Bundle?.readDuration(prefix: String, defaults: DurationInput = DurationInput()): DurationInput {
    return DurationInput(
        hours = this?.getString("${prefix}_hours") ?: defaults.hours,
        minutes = this?.getString("${prefix}_minutes") ?: defaults.minutes
    )
}

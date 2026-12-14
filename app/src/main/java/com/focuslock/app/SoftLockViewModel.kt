package com.focuslock.app

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import java.time.ZoneId

internal class SoftLockViewModel : ViewModel() {
    private var restored = false
    internal var softDuration by mutableStateOf(DurationInput.of(Rule.DAY))
    internal var allowlist by mutableStateOf(false)
    internal var allowBrowserTabs by mutableStateOf(false)
    internal var strictSites by mutableStateOf(false)
    internal var blockedApps by mutableStateOf(emptySet<String>())
    internal var allowedApps by mutableStateOf(emptySet<String>())
    internal var blockedSites by mutableStateOf(emptySet<String>())
    internal var extensionChoice = SoftExtension.DEFAULT
    internal var extensionSessionId: String? = null
    internal var pendingSoftTest by mutableStateOf(false)
    internal var tighteningSessionId: String? = null

    fun restore(savedInstanceState: Bundle?, softStore: SoftStore) {
        if (restored) return
        restored = true
        softDuration = savedInstanceState.readDuration("soft", DurationInput.of(Rule.DAY))
        blockedApps = savedInstanceState?.getStringArrayList("soft_apps")?.toSet() ?: softStore.selectedApps(false)
        allowedApps = savedInstanceState?.getStringArrayList("allowed_apps")?.toSet() ?: softStore.selectedApps(true)
        blockedSites = savedInstanceState?.getStringArrayList("soft_sites")?.toSet() ?: softStore.blockedSites()
        strictSites = savedInstanceState?.getBoolean("unverifiable") ?: softStore.blockUnverifiable()
        allowBrowserTabs = savedInstanceState?.getBoolean("allow_browser_tabs") ?: softStore.draftTabs()
        allowlist = savedInstanceState?.getBoolean("allowlist") ?: softStore.draftAllowlist()
        pendingSoftTest = savedInstanceState?.getBoolean("pending_soft_test") == true
        tighteningSessionId = savedInstanceState?.getString("editing_session")
        extensionChoice = savedInstanceState?.getString("extension_choice")?.let(SoftExtension::valueOf)
            ?: SoftExtension.DEFAULT
        extensionSessionId = savedInstanceState?.getString("extension_session")
    }

    fun save(outState: Bundle, sheet: Sheet?, confirmingExtension: Boolean) {
        outState.putString("soft_hours", softDuration.hours)
        outState.putString("soft_minutes", softDuration.minutes)
        outState.putBoolean("allowlist", allowlist)
        outState.putBoolean("unverifiable", strictSites)
        outState.putBoolean("allow_browser_tabs", allowBrowserTabs)
        outState.putStringArrayList("soft_apps", ArrayList(blockedApps))
        outState.putStringArrayList("allowed_apps", ArrayList(allowedApps))
        outState.putStringArrayList("soft_sites", ArrayList(blockedSites))
        // A rotation during confirmation returns to the wheel without committing an extension.
        if (sheet == Sheet.Extend || (confirmingExtension && extensionSessionId != null)) {
            outState.putString("rule_editor", Sheet.Extend.key)
            outState.putString("extension_choice", extensionChoice.name)
            outState.putString("extension_session", extensionSessionId)
        }
        if (sheet in setOf(Sheet.Breaks, Sheet.Duration, Sheet.Statistics, Sheet.Settings, Sheet.TightenRules,
                Sheet.Rules, Sheet.Apps, Sheet.Sites,
                Sheet.TightenApps, Sheet.TightenSites,
                Sheet.Schedules, Sheet.Updates, Sheet.Preview)) {
            outState.putString("rule_editor", sheet?.key)
            outState.putString("editing_session", tighteningSessionId)
        }
        outState.putBoolean("pending_soft_test", pendingSoftTest)
    }

    fun saveRules(store: SoftStore) {
        store.saveDraft(allowlist, allowBrowserTabs, strictSites, allowedApps, blockedApps, blockedSites)
    }

    fun discardRules(store: SoftStore) {
        allowlist = store.draftAllowlist()
        allowBrowserTabs = store.draftTabs()
        strictSites = store.blockUnverifiable()
        allowedApps = store.selectedApps(true)
        blockedApps = store.selectedApps(false)
        blockedSites = store.blockedSites()
        pendingSoftTest = false
    }

    fun hasChanges(store: SoftStore): Boolean =
        allowlist != store.draftAllowlist() || allowBrowserTabs != store.draftTabs() ||
            strictSites != store.blockUnverifiable() || allowedApps != store.selectedApps(true) ||
            blockedApps != store.selectedApps(false) || blockedSites != store.blockedSites()

    fun timing(context: android.content.Context, rules: List<Rule>, use24Hour: Boolean,
               clock: SessionClock, from: Long, end: Long, starting: Boolean): SoftTiming {
        val overlap = LockPreview.soft(rules, clock.wall, clock.elapsed, clock.boot,
            ZoneId.systemDefault(), from, end)
        val first = overlap.firstHardStart()
        val hard = when {
            first == 0L -> null
            first <= clock.wall -> "A Hard Lock is due now."
            else -> ClockLabels.deadline(first, clock.wall, use24Hour, "Hard Lock starts") + "."
        }
        val unlock = when (val release = overlap.unlock()) {
            0L -> "No upcoming phone unlock found"
            end -> null
            else -> ClockLabels.deadline(release, clock.wall, use24Hour, "Phone unlocks")
        }
        val notices = buildList {
            if (starting) {
                if (hard != null) add("You can turn schedules on during Soft Lock, but can’t turn them off or edit them.")
                val breaks = EmergencyBreaks.current(context)
                if (!breaks.enabled) add("Emergency breaks are off.")
                else if (breaks.remaining() == 0) add("No breaks left until midnight.")
                if (!LockNotifications.available(context, true)) add("Countdown notifications are off.")
            }
        }
        return SoftTiming(ClockLabels.deadline(end, clock.wall, use24Hour, "Ends"), unlock, hard, notices)
    }
}

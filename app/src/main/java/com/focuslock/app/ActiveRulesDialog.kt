@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.focuslock.app

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun TightenRulesDialog(activity: MainActivity, state: FocusSnapshot, close: () -> Unit) {
    val session = state.soft
    val sessionId = state.softSessionId
    if (activity.softEditor.tighteningSessionId != sessionId || session.test || !session.active(SystemClock.elapsedRealtime())) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val back = { activity.sheet = Sheet.ActiveRules }
    when (activity.sheet) {
        Sheet.ActiveRules -> FocusDialog("Rules", close) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Caption(if (session.allowlist) "Allowlist" else "Blocklist")
                GroupCard {
                    ActionRow(if (session.allowlist) "Allowed apps" else "Blocked apps", icon = "List",
                        value = session.apps.size.toString()) { activity.sheet = Sheet.CurrentApps }
                    if (!session.allowlist) {
                        InsetDivider()
                        ActionRow("Blocked websites", value = session.sites.size.toString()) {
                            activity.sheet = Sheet.CurrentSites
                        }
                    }
                    if (session.allowlist || session.sites.isNotEmpty()) {
                        InsetDivider()
                        val flag = if (session.allowlist) session.allowBrowserTabs else session.blockUnverifiable
                        val label = if (session.allowlist) "Allow in-app browser tabs" else "Block unreadable browsers"
                        Text("$label  ${if (flag) "On" else "Off"}", Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Caption("Tighten rules")
                GroupCard {
                    ActionRow(if (session.allowlist) "Remove allowed apps" else "Add blocked apps") {
                        activity.sheet = Sheet.TightenApps
                    }
                    if (!session.allowlist) {
                        InsetDivider()
                        ActionRow("Add blocked websites") { activity.sheet = Sheet.TightenSites }
                    }
                }
                DiagnosticsRows(activity, state, Sheet.ActiveRules)
            }
        }
        Sheet.CurrentApps -> {
            val title = if (session.allowlist) "Allowed apps" else "Blocked apps"
            LoadApps(activity, title, back, session.apps, session.allowlist) { choices ->
                val labels = remember(choices, session.apps) {
                    choices.filter { it.id in session.apps }.map {
                        if (it.available) it.label else "${it.label} (unavailable)"
                    }
                }
                CurrentRulesList(title, labels, back, if (session.allowlist) "Essential apps only." else "No blocked apps.")
            }
        }
        Sheet.CurrentSites -> CurrentRulesList("Blocked websites", session.sites.sorted(), back, "No blocked websites.")
        Sheet.TightenApps -> {
            val title = if (session.allowlist) "Remove allowed apps" else "Add blocked apps"
            LoadApps(activity, title, back, session.apps, session.allowlist) { choices ->
                val entries = remember(choices, session.apps, session.allowlist) {
                    choices.filter { (it.id in session.apps) == session.allowlist }
                }
                AppPickerDialog(activity, title, entries, emptySet(), close = back,
                    action = if (session.allowlist) "Remove" else "Add") {
                    activity.reviewTightening(sessionId, session.allowlist, apps = it,
                        labels = entries.associate { entry -> entry.id to entry.label })
                }
            }
        }
        Sheet.TightenSites -> if (!session.allowlist) {
            SitesDialog("Add blocked websites", emptySet(), close = back, action = "Add websites") {
                activity.reviewTightening(sessionId, allowlist = false, sites = it)
            }
        }
        else -> Unit
    }
}

@Composable
private fun CurrentRulesList(title: String, rows: List<String>, back: () -> Unit, empty: String) {
    FocusDialog(title, back) {
        if (rows.isEmpty()) Caption(empty)
        else LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = dialogBodyHeight())) {
            items(rows) { label ->
                Text(label, Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

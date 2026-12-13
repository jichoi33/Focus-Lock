package com.focuslock.app

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

@Composable
internal fun TightenRulesDialog(activity: MainActivity, state: FocusSnapshot, close: () -> Unit) {
    val session = state.soft
    val sessionId = state.softSessionId
    if (activity.softEditor.tighteningSessionId != sessionId || session.test || !session.active(SystemClock.elapsedRealtime())) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val back = {
        if (session.allowlist) close() else activity.sheet = Sheet.TightenRules
    }
    when {
        !session.allowlist && activity.sheet == Sheet.TightenRules -> FocusDialog("Tighten rules", close) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                GroupCard {
                    ActionRow("Add blocked apps") { activity.sheet = Sheet.TightenApps }
                    InsetDivider()
                    ActionRow("Add blocked websites") { activity.sheet = Sheet.TightenSites }
                }
            }
        }
        !session.allowlist && activity.sheet == Sheet.TightenSites -> {
            SitesDialog("Add blocked websites", emptySet(), close = back, action = "Add websites") {
                activity.reviewTightening(sessionId, allowlist = false, sites = it)
            }
        }
        else -> {
            val title = if (session.allowlist) "Remove allowed apps" else "Add blocked apps"
            LoadApps(activity, title, back, session.allowlist) { choices ->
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
    }
}

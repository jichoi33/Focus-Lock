@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.focuslock.app

import android.view.Gravity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.text.selection.SelectionContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun WorkspaceDialogs(activity: MainActivity, state: FocusSnapshot) {
    val close = { activity.sheet = null }
    when (activity.sheet) {
        null, Sheet.Preview -> Unit
        Sheet.Updates -> UpdateDialog(activity) { activity.sheet = Sheet.Settings }
        Sheet.Settings -> SettingsDialog(activity, state, close)
        Sheet.Diagnostics -> {
            val session = remember { state.softSessionId }
            val back = { activity.sheet = activity.diagnosticsOrigin }
            FocusDialog("Live diagnostics", back, {
                if (SoftBlocker.startLiveDiagnostics(session)) {
                    close()
                    activity.notify("Recording for up to 60 seconds. Open the affected app.")
                } else {
                    back()
                    activity.notify("An active, connected Soft Lock is required.")
                }
            }, "Start recording") {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Caption("Soft Lock stays on. Open the affected app, then go to Settings → Live report.")
                    Caption("For up to 60 seconds, records window types, numbers, links between windows and blocking decisions. No app IDs, screen text or URLs.")
                    Caption("Only on this device. Clears 11 minutes after starting.")
                    if (SoftBlocker.testReport() != null) Caption("Replaces the previous report.")
                }
            }
        }
        Sheet.Report -> {
            val back = { activity.sheet = activity.diagnosticsOrigin }
            val live = remember { SoftBlocker.liveReport() }
            val result by produceState(SoftBlocker.testReport() to SoftBlocker.liveSecondsLeft()) {
                while (value.first != null) {
                    delay(1000)
                    value = SoftBlocker.testReport() to SoftBlocker.liveSecondsLeft()
                }
                back()
            }
            FocusDialog(if (live) "Live report" else "Test report", back, {
                SoftBlocker.clearTestReport()
                back()
            }, "Clear report") {
                if (result.second > 0) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Caption("Recording, ${result.second}s left", Modifier.weight(1f))
                        TextButton(onClick = { SoftBlocker.stopLiveDiagnostics() }) { Text("Stop") }
                    }
                }
                Caption("Kept on this device for up to 11 minutes from the start of recording.")
                SelectionContainer(Modifier.weight(1f, fill = false)) {
                    Text(result.first.orEmpty(), Modifier.verticalScroll(rememberScrollState()),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Sheet.AccessibilityHelp -> FocusDialog("Accessibility setup", { activity.sheet = Sheet.Settings },
            activity::openSoftAccessibility, "Open accessibility") {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(state.softConnection.instructions())
                if (android.os.Build.VERSION.SDK_INT >= 33 && state.softConnection == SoftConnection.Off) {
                    Caption("If the switch is unavailable, choose Allow restricted settings from the App info menu.")
                    TextButton(onClick = { activity.openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true) }) {
                        Text("App info")
                    }
                }
            }
        }
        Sheet.Duration -> {
            val hard = activity.mode == FocusMode.Hard
            var value by rememberSaveable(hard, stateSaver = DurationInput.Saver) {
                mutableStateOf(if (hard) activity.hardEditor.quickDuration else activity.softEditor.softDuration)
            }
            FocusDialog("Duration", close, {
                if (value.total != null) {
                    if (hard) activity.hardEditor.quickDuration = value else activity.softEditor.softDuration = value
                    close()
                }
            }, bottom = true) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    DurationFields(value) { value = it }
                }
            }
        }
        Sheet.Rules -> FocusDialog(if (activity.softEditor.pendingSoftTest) "1-minute test" else "Rules",
            activity::closeRules, activity::saveRules, if (activity.softEditor.pendingSoftTest) "Continue" else "Save") {
            Column(Modifier.weight(1f, fill = false).heightIn(max = dialogBodyHeight()).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftPolicyCard(activity.softEditor.allowlist) { activity.softEditor.allowlist = it }
                GroupCard {
                    val allow = activity.softEditor.allowlist
                    val selected = if (allow) activity.softEditor.allowedApps else activity.softEditor.blockedApps
                    ActionRow(if (allow) "Allowed apps" else "Blocked apps",
                        value = appCount(activity, selected, allow)) {
                        activity.sheet = Sheet.Apps
                    }
                    if (!activity.softEditor.allowlist) {
                        InsetDivider()
                        ActionRow("Blocked websites", value = activity.softEditor.blockedSites.size.toString()) { activity.sheet = Sheet.Sites }
                    }
                }
                if (activity.softEditor.allowlist || activity.softEditor.blockedSites.isNotEmpty()) {
                    GroupCard {
                        if (activity.softEditor.allowlist) {
                            SwitchRow("Allow in-app browser tabs", activity.softEditor.allowBrowserTabs, { activity.softEditor.allowBrowserTabs = it })
                            Caption("Supported tabs can open without allowing the full browser.",
                                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
                        } else {
                            SwitchRow("Block unreadable browsers", activity.softEditor.strictSites, { activity.softEditor.strictSites = it })
                            val samsungInternet by produceState(false, activity) {
                                value = withContext(Dispatchers.IO) {
                                    runCatching { activity.packageManager.getApplicationInfo(BlockRules.SAMSUNG_INTERNET, 0) }.isSuccess
                                }
                            }
                            if (activity.softEditor.strictSites && samsungInternet) {
                                Caption("Samsung Internet is checked only when its address is visible.",
                                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
                            }
                        }
                    }
                }
            }
        }
        Sheet.Statistics -> StatisticsDialog(activity, activity.mode, close)
        Sheet.Celebration -> FocusDialog("Celebration on unlock", { activity.sheet = Sheet.Settings }) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Caption("Show your result the first time you unlock after a Hard Lock.")
                if (!activity.autoCelebration && !SessionCompletion.canOpenOnUnlock(activity)) {
                    Caption("Android requires display-over-other-apps permission.")
                }
                PrimaryButton(if (activity.autoCelebration) "Turn off" else "Enable on unlock", {
                    activity.setAutoCelebration(!activity.autoCelebration)
                    activity.sheet = Sheet.Settings
                })
            }
        }
        Sheet.Breaks -> BreaksDialog(activity, state) { activity.sheet = Sheet.Settings }
        Sheet.Schedules -> if (activity.hardEditor.schedule == null) ScheduleList(activity, state, close)
        Sheet.Extend -> SoftExtensionDialog(activity, state) {
            activity.softEditor.extensionSessionId = null
            close()
        }
        Sheet.Apps -> {
            val allow = activity.softEditor.allowlist
            val title = if (allow) "Allowed apps" else "Blocked apps"
            val selected = if (allow) activity.softEditor.allowedApps else activity.softEditor.blockedApps
            val back = { activity.sheet = Sheet.Rules }
            LoadApps(activity, title, back, allow) { entries ->
                val editable = remember(entries, selected) { selected.intersect(entries.mapTo(mutableSetOf()) { it.id }) }
                AppPickerDialog(activity, title, entries, editable, allowBulkSelection = allow, close = back) {
                    if (allow) activity.softEditor.allowedApps = it else activity.softEditor.blockedApps = it
                    back()
                }
            }
        }
        Sheet.Sites -> SitesDialog("Blocked websites", activity.softEditor.blockedSites, close = { activity.sheet = Sheet.Rules }) {
            activity.softEditor.blockedSites = it
            activity.sheet = Sheet.Rules
        }
        Sheet.ActiveRules, Sheet.CurrentApps, Sheet.CurrentSites, Sheet.TightenApps, Sheet.TightenSites -> TightenRulesDialog(activity, state, close)
    }
    activity.hardEditor.schedule?.takeUnless { state.soft.active(SystemClock.elapsedRealtime()) }?.let { rule ->
        key(rule.id) { ScheduleDialog(activity, rule) }
    }
    activity.hardStartReview?.let { review ->
        val dismiss = { activity.hardStartReview = null }
        FocusDialog("Start Hard Lock?", dismiss, {
            dismiss()
            review.confirm()
        }, "Lock now", bottom = true) {
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(review.unlock ?: "No upcoming unlock shown",
                    style = MaterialTheme.typography.titleLarge.copy(lineBreak = LineBreak.Heading),
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary)
                if (review.updated) Caption("Unlock time changed.")
                review.extension?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
    }
    activity.prompt?.let { prompt ->
        val dismiss = { activity.prompt = null }
        val cancel = { dismiss(); prompt.cancel() }
        val timing = prompt.timing
        if (timing != null) {
            FocusDialog(prompt.title, cancel, { dismiss(); prompt.confirm() }, prompt.action, bottom = true) {
                Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(timing.ends, style = MaterialTheme.typography.titleLarge.copy(lineBreak = LineBreak.Heading),
                        color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                    if (prompt.text.isNotEmpty()) Caption(prompt.text)
                    timing.hardWarning?.let { warning ->
                        TimingNotice(timing.unlock ?: warning, if (timing.unlock == null) null else warning)
                    }
                    timing.notices.forEach { note ->
                        Text(note, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            }
        } else AlertDialog(
            onDismissRequest = cancel,
            title = { Text(prompt.title, style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(prompt.text, style = MaterialTheme.typography.bodyMedium)
                    prompt.testDiagnostics?.let { change ->
                        var enabled by remember(prompt) { mutableStateOf(false) }
                        SwitchRow("Test diagnostics", enabled, { enabled = it; change(it) })
                        if (enabled) Caption("Records app IDs, window numbers and rule decisions. No screen text or URLs. See Settings → Test report. Clears 11 minutes after starting.")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dismiss(); prompt.confirm() }) { Text(prompt.action) } },
            dismissButton = { TextButton(onClick = cancel) { Text("Cancel") } },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = FocusDesign.sheet
        )
    }
}

@Composable
internal fun FocusDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (() -> Unit)? = null,
    confirmLabel: String = "Apply",
    bottom: Boolean = false,
    sidePadding: Dp = 20.dp,
    confirmEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Use a bottom-aligned window for wheels, with no sheet drag gesture competing
        // with the vertical pagers. Keep centred dialogs on tablets and in landscape.
        val config = LocalConfiguration.current
        val dock = bottom && config.screenWidthDp < 600 && config.screenHeightDp >= config.screenWidthDp
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            val gravity = if (dock) Gravity.BOTTOM else Gravity.CENTER
            if (window?.attributes?.gravity != gravity) window?.setGravity(gravity)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = if (dock) 0.dp else 16.dp),
            contentAlignment = Alignment.Center) {
            val compact = maxHeight < 260.dp * LocalDensity.current.fontScale
            val shape = if (dock) FocusDesign.dock
                else FocusDesign.sheet
            Surface(Modifier.widthIn(max = if (dock) 600.dp else 480.dp).fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface, shape = shape) {
                Column(Modifier.padding(horizontal = if (compact) 12.dp else sidePadding,
                    vertical = if (compact) 4.dp else 16.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else FocusDesign.gap)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val typography = MaterialTheme.typography
                        Text(title, Modifier.weight(1f), style = when {
                            compact -> typography.titleMedium
                            LocalDensity.current.fontScale > 1.3f -> typography.titleLarge
                            else -> typography.headlineSmall
                        })
                        if (compact && onConfirm != null) {
                            TextButton(onClick = onConfirm, enabled = confirmEnabled) { Text(confirmLabel) }
                        }
                        IconButton(onClick = onDismiss) { Symbol("Close", "Close") }
                    }
                    content()
                    if (!compact && onConfirm != null) PrimaryButton(confirmLabel, onConfirm, enabled = confirmEnabled)
                }
            }
        }
    }
}

@Composable
private fun SoftExtensionDialog(activity: MainActivity, state: FocusSnapshot, close: () -> Unit) {
    val sessionId = activity.softEditor.extensionSessionId
    if (sessionId == null || sessionId != state.softSessionId || state.soft.test || !state.soft.active(SystemClock.elapsedRealtime())) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val choices = remember { SoftExtension.values() }
    var selected by remember(sessionId) { mutableStateOf(activity.softEditor.extensionChoice) }
    val end = selected.newEnd(state.soft.timer.elapsedEnd)
    val clock by produceState(SessionClock(activity)) {
        while (true) {
            value = SessionClock(activity)
            delay(Rule.MINUTE - value.wall % Rule.MINUTE)
        }
    }
    FocusDialog("Add time", close, onConfirm = { activity.reviewSoftExtension(selected, sessionId) },
        confirmLabel = "Next", bottom = true) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WheelRow(Modifier.widthIn(max = 320.dp)) { rowHeight ->
                NumberWheel("Time to add", selected.ordinal, choices.indices, rowHeight, Modifier.fillMaxWidth(),
                    format = { choices[it].label }) {
                    selected = choices[it]
                    activity.softEditor.extensionChoice = selected
                }
            }
            Text(ClockLabels.deadline(clock.wall + (end - clock.elapsed), clock.wall, activity.use24Hour, "Ends"),
                style = MaterialTheme.typography.titleMedium.copy(lineBreak = LineBreak.Heading),
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun TimingNotice(title: String, detail: String?) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val ink = androidx.compose.ui.graphics.Color(if (dark) 0xffffda9b else 0xff744008)
    val fill = androidx.compose.ui.graphics.Color(if (dark) 0xff443221 else 0xfffff2d9)
    Row(Modifier.fillMaxWidth().background(fill, RoundedCornerShape(16.dp)).padding(14.dp)
        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Symbol("Alert", "Warning", tint = ink)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = ink)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = ink)
        }
    }
}

@Composable
internal fun dialogBodyHeight() = (LocalConfiguration.current.screenHeightDp - 190).coerceIn(170, 640).dp

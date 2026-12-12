@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.focuslock.app

import android.os.Build
import android.view.Gravity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.clip
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.text.selection.SelectionContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@Composable
internal fun WorkspaceDialogs(activity: MainActivity, state: FocusSnapshot) {
    val close = { activity.sheet = null }
    when (activity.sheet) {
        "updates" -> UpdateDialog(activity) { activity.sheet = "settings" }
        "settings" -> SettingsDialog(activity, state, close)
        "live-diagnostics" -> {
            val session = remember { state.softSessionId }
            val back = { activity.sheet = "settings" }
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
        "test-report" -> {
            val back = { activity.sheet = "settings" }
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
        "accessibility-help" -> FocusDialog("Accessibility setup", { activity.sheet = "settings" },
            { activity.openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true) }, "App info") {
            Caption("If the switch is unavailable, choose Allow restricted settings from the App info menu.")
        }
        "duration" -> {
            val hard = activity.mode == FocusMode.Hard
            var value by remember { mutableStateOf(if (hard) activity.quickDuration else activity.softDuration) }
            FocusDialog("Duration", close, {
                if (value.total != null) {
                    if (hard) activity.quickDuration = value else activity.softDuration = value
                    close()
                }
            }, bottom = true) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    DurationFields(value) { value = it }
                }
            }
        }
        "rules" -> FocusDialog(if (activity.pendingSoftTest) "1-minute test" else "Rules", activity::closeRules) {
            Column(Modifier.heightIn(max = dialogBodyHeight()).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftPolicyCard(activity.allowlist, { activity.allowlist = it; activity.saveSoftDraft() })
                GroupCard {
                    ActionRow(if (activity.allowlist) "Allowed apps" else "Blocked apps") { activity.sheet = "apps" }
                    if (!activity.allowlist) {
                        InsetDivider()
                        ActionRow("Blocked websites") { activity.sheet = "sites" }
                    }
                }
                if (activity.allowlist || activity.blockedSites.isNotEmpty()) {
                    GroupCard { ActionRow("More options") { activity.sheet = "rule-options" } }
                }
                if (activity.pendingSoftTest && activity.allowlist) {
                    PrimaryButton("Continue", activity::afterRuleSelection)
                }
            }
        }
        "rule-options" -> FocusDialog("More options", { activity.sheet = "rules" }) {
            GroupCard {
                if (activity.allowlist) {
                    SwitchRow("Allow in-app browser tabs", activity.allowBrowserTabs, { activity.allowBrowserTabs = it; activity.saveSoftDraft() })
                    Caption("Supported tabs can open without allowing the full browser.", Modifier.padding(16.dp))
                } else {
                    SwitchRow("Block unreadable browsers", activity.strictSites, { activity.strictSites = it; activity.saveSoftDraft() })
                    val samsungInternet by produceState(false, activity) {
                        value = withContext(Dispatchers.IO) {
                            runCatching { activity.packageManager.getApplicationInfo(BlockRules.SAMSUNG_INTERNET, 0) }.isSuccess
                        }
                    }
                    if (activity.strictSites && samsungInternet) {
                        Caption("Samsung Internet is checked only when its address is visible.", Modifier.padding(16.dp))
                    }
                }
            }
        }
        "statistics" -> StatisticsDialog(activity, activity.mode, close)
        "celebration" -> FocusDialog("Celebration on unlock", close) {
            Caption("Show your result the first time you unlock after a Hard Lock.")
            if (!activity.autoCelebration && !SessionCompletion.canOpenOnUnlock(activity)) {
                Caption("Android requires display-over-other-apps permission.")
            }
            PrimaryButton(if (activity.autoCelebration) "Turn off" else "Enable on unlock", {
                activity.setAutoCelebration(!activity.autoCelebration)
            })
        }
        "breaks" -> BreaksDialog(activity, state, close)
        "schedules" -> if (activity.schedule == null) ScheduleList(activity, state, close)
        "extend" -> SoftExtensionDialog(activity, state, close)
        "apps" -> {
            val allow = activity.allowlist
            val title = if (allow) "Allowed apps" else "Blocked apps"
            val selected = if (allow) activity.allowedApps else activity.blockedApps
            val back = { activity.sheet = "rules" }
            LoadApps(activity, title, back, selected, allow) { entries ->
                val editable = remember(entries, selected) { selected.intersect(entries.mapTo(mutableSetOf()) { it.id }) }
                AppPickerDialog(activity, title, entries, editable, allowBulkSelection = allow, close = back) {
                    if (allow) activity.allowedApps = it else activity.blockedApps = it
                    activity.saveSoftDraft()
                    activity.afterRuleSelection()
                }
            }
        }
        "sites" -> SitesDialog("Blocked websites", activity.blockedSites, close = { activity.sheet = "rules" }) {
            activity.blockedSites = it
            activity.saveSoftDraft()
            activity.afterRuleSelection()
        }
        "tighten", "tighten-apps", "tighten-sites" -> TightenRulesDialog(activity, state, close)
    }
    activity.schedule?.takeUnless { state.soft.active(SystemClock.elapsedRealtime()) }?.let { rule ->
        key(rule.id) { ScheduleDialog(activity, rule) }
    }
    activity.hardStartReview?.let { review ->
        val dismiss = { activity.hardStartReview = null }
        FocusDialog("Start Hard Lock?", dismiss, {
            dismiss()
            review.confirm()
        }, "Lock now", bottom = true) {
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TimerValue(review.duration, size = 36, centered = true)
                if (review.updated) Caption("Unlock time changed.")
                Text(review.unlock ?: "No upcoming unlock shown",
                    style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                review.extension?.let { Caption(it) }
            }
        }
    }
    activity.prompt?.let { prompt ->
        val dismiss = { activity.prompt = null }
        val cancel = { dismiss(); prompt.cancel() }
        if (prompt.duration != null || prompt.extension != null) {
            FocusDialog(prompt.title, cancel, { dismiss(); prompt.confirm() }, prompt.action, bottom = true) {
                Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    prompt.duration?.let { TimerValue(it, size = 36, centered = true) }
                    prompt.extension?.let {
                        Text("+${it.label}", Modifier.align(Alignment.CenterHorizontally),
                            style = MaterialTheme.typography.headlineLarge)
                    }
                    Text(prompt.text, style = MaterialTheme.typography.titleMedium)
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
            shape = RoundedCornerShape(25.dp)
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
        Box(Modifier.fillMaxWidth().padding(horizontal = if (dock) 0.dp else 20.dp),
            contentAlignment = Alignment.Center) {
            val shape = if (dock) RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                else RoundedCornerShape(26.dp)
            Surface(Modifier.widthIn(max = if (dock) 600.dp else 480.dp).fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface, shape = shape) {
                Column(Modifier.padding(horizontal = sidePadding, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                        IconButton(onClick = onDismiss) { Symbol("Close", "Close") }
                    }
                    content()
                    if (onConfirm != null) PrimaryButton(confirmLabel, onConfirm)
                }
            }
        }
    }
}

@Composable
private fun SoftExtensionDialog(activity: MainActivity, state: FocusSnapshot, close: () -> Unit) {
    val sessionId = remember { state.softSessionId }
    if (sessionId != state.softSessionId || state.soft.test || !state.soft.active(SystemClock.elapsedRealtime())) {
        LaunchedEffect(Unit) { close() }
        return
    }
    var selected by remember { mutableStateOf(SoftExtension.DEFAULT) }
    val end = selected.newEnd(state.soft.timer.elapsedEnd)
    val clock by produceState(SessionClock(activity)) {
        while (true) {
            value = SessionClock(activity)
            delay(Rule.MINUTE - value.wall % Rule.MINUTE)
        }
    }
    FocusDialog("Add time", close, onConfirm = { activity.reviewSoftExtension(selected, sessionId) },
        confirmLabel = "Add ${selected.label}", bottom = true) {
        Text(ClockLabels.deadline(clock.wall + (end - clock.elapsed), clock.wall, activity.use24Hour, "Ends"),
            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth()) {
            val cellWidth = 82.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val columns = when {
                maxWidth >= cellWidth * 3 + 16.dp -> 3
                maxWidth >= cellWidth * 2 + 8.dp -> 2
                else -> 1
            }
            val rows = remember(columns) { SoftExtension.values().toList().chunked(columns) }
            val colors = MaterialTheme.colorScheme
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { row ->
                    if (row.first() == SoftExtension.ONE_DAY) Spacer(Modifier.height(0.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { choice ->
                            val checked = choice == selected
                            Surface(selected = checked, onClick = { selected = choice },
                                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                                shape = RoundedCornerShape(14.dp),
                                color = if (checked) colors.primary else colors.surfaceContainerHighest,
                                contentColor = if (checked) colors.onPrimary else colors.onSurface) {
                                Box(Modifier.heightIn(min = 50.dp).padding(4.dp), contentAlignment = Alignment.Center) {
                                    Text(choice.label, style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsDialog(activity: MainActivity, state: FocusSnapshot, close: () -> Unit) {
    val height = dialogBodyHeight()
    FocusDialog("Settings", close) {
        Column(Modifier.fillMaxWidth().heightIn(max = height).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val b = state.breaks
            GroupCard {
                ActionRow("Emergency breaks", icon = "Clock", value = if (b.enabled) "${b.limit} per day" else "Off") {
                    activity.sheet = "breaks"
                }
                InsetDivider()
                ActionRow("Celebration on unlock", icon = "Check", value = if (activity.autoCelebration) "On" else "Off") {
                    activity.sheet = "celebration"
                }
                InsetDivider()
                ActionRow("Schedule reminders", icon = "Calendar", onClick = activity::openScheduleReminderSettings)
            }
            LockNotificationSetup(activity, state)
            GroupCard {
                ActionRow("Check for updates") { activity.sheet = "updates" }
                val soft = activity.mode == FocusMode.Soft
                val active = if (soft) state.soft.active(SystemClock.elapsedRealtime()) else state.hard.active.isNotEmpty()
                if (!active) {
                    InsetDivider()
                    ActionRow("1-minute test", value = activity.mode.label) {
                        close()
                        if (soft) activity.startSoft(test = true) else activity.startHard(test = true)
                    }
                }
                val hasReport = SoftBlocker.testReport() != null
                val live = hasReport && SoftBlocker.liveReport()
                if (soft && active && !state.soft.test && state.blockingConnected && !live &&
                    state.breaks.until <= SystemClock.elapsedRealtime()) {
                    InsetDivider()
                    ActionRow("Live diagnostics") { activity.sheet = "live-diagnostics" }
                }
                if (hasReport) {
                    InsetDivider()
                    ActionRow(if (live) "Live report" else "Test report") { activity.sheet = "test-report" }
                }
                if (!state.accessibility && Build.VERSION.SDK_INT >= 33 && soft) {
                    InsetDivider()
                    ActionRow("Accessibility setup help") { activity.sheet = "accessibility-help" }
                }
            }
        }
    }
}

@Composable
private fun BreaksDialog(activity: MainActivity, state: FocusSnapshot, close: () -> Unit) {
    val b = state.breaks
    val locked = b.sessionEnd > 0 || state.soft.test
    var enabled by remember { mutableStateOf(b.enabled) }
    var minutes by remember { mutableStateOf(b.minutes.toString()) }
    var uses by remember { mutableStateOf(b.limit.toString()) }
    FocusDialog("Emergency breaks", close) {
        Column(Modifier.fillMaxWidth().heightIn(max = dialogBodyHeight()).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SwitchRow("Allow breaks", enabled, { enabled = it }, !locked)
            if (enabled) {
                val keyboard = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
                OutlinedTextField(minutes, { if (it.length <= 2 && it.all(Char::isDigit)) minutes = it },
                    label = { Text("Minutes per break") }, enabled = !locked, singleLine = true, keyboardOptions = keyboard, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(uses, { if (it.length <= 2 && it.all(Char::isDigit)) uses = it },
                    label = { Text("Breaks per day") }, enabled = !locked, singleLine = true, keyboardOptions = keyboard, modifier = Modifier.fillMaxWidth())
            }
            if (locked) Caption("Editable after Soft Lock ends.")
            else if (enabled) Caption("Refills at midnight.")
        }
        if (locked) PrimaryButton("Done", close)
        else PrimaryButton("Save", { activity.configureBreaks(enabled, if (enabled) minutes.toIntOrNull() ?: 0 else b.minutes,
            if (enabled) uses.toIntOrNull() ?: 0 else b.limit) })
    }
}

@Composable
private fun TightenRulesDialog(activity: MainActivity, state: FocusSnapshot, close: () -> Unit) {
    val session = state.soft
    val sessionId = state.softSessionId
    if (activity.tighteningSessionId != sessionId || session.test || !session.active(SystemClock.elapsedRealtime())) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val back = { activity.sheet = "tighten" }
    when (activity.sheet) {
        "tighten" -> FocusDialog("Tighten rules", close) {
            Caption("Applies now and to future sessions.")
            GroupCard {
                ActionRow(if (session.allowlist) "Remove allowed apps" else "Add blocked apps") {
                    activity.sheet = "tighten-apps"
                }
                if (!session.allowlist) {
                    InsetDivider()
                    ActionRow("Add blocked websites") { activity.sheet = "tighten-sites" }
                }
            }
            PrimaryButton("Done", close)
        }
        "tighten-apps" -> {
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
        "tighten-sites" -> if (!session.allowlist) {
            SitesDialog("Add blocked websites", emptySet(), close = back, action = "Add websites") {
                activity.reviewTightening(sessionId, allowlist = false, sites = it)
            }
        }
    }
}

@Composable
private fun LoadApps(activity: MainActivity, title: String, close: () -> Unit,
                     selected: Set<String>, allowlist: Boolean,
                     content: @Composable (List<AppCatalog.Entry>) -> Unit) {
    val apps by produceState<List<AppCatalog.Entry>?>(null, activity, selected, allowlist) {
        value = withContext(Dispatchers.IO) { AppCatalog.choices(activity, selected, allowlist) }
    }
    val loaded = apps
    if (loaded == null) FocusDialog(title, close) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else content(loaded)
}

@Composable
private fun AppPickerFrame(
    title: String, action: String, close: () -> Unit, apply: () -> Unit,
    filters: @Composable () -> Unit, search: @Composable () -> Unit,
    results: @Composable (Boolean) -> Unit
) {
    Dialog(onDismissRequest = close, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false
    )) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
                contentAlignment = Alignment.TopCenter) {
                val compact = maxHeight < 340.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                Column(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(
                    horizontal = if (compact) 8.dp else 20.dp, vertical = if (compact) 2.dp else 12.dp
                ), verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 8.dp)) {
                    if (!compact) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                        IconButton(onClick = close) { Symbol("Close", "Close") }
                    }
                    // Keep the same text field focused as the keyboard resizes the window.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (compact) IconButton(onClick = close) { Symbol("Close", "Close") }
                        Box(Modifier.weight(1f)) { search() }
                        if (compact) TextButton(onClick = apply) { Text(action) }
                    }
                    if (!compact) filters()
                    Box(Modifier.weight(1f)) { results(compact) }
                    if (!compact) PrimaryButton(action, apply)
                }
            }
        }
    }
}

@Composable
private fun AppPickerDialog(
    activity: MainActivity,
    title: String,
    applications: List<AppCatalog.Entry>,
    initialSelection: Set<String>,
    close: () -> Unit,
    action: String = "Apply",
    allowBulkSelection: Boolean = false,
    applySelection: (Set<String>) -> Unit
) {
    var selection by rememberSaveable(title, stateSaver = Saver<Set<String>, ArrayList<String>>(
        save = { ArrayList(it) }, restore = { it.toSet() }
    )) { mutableStateOf(initialSelection) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val iconCache = remember(activity) { LruCache<String, ImageBitmap>(96) }
    val requestClose = { if (selection == initialSelection) close() else confirmDiscard = true }
    var selectedOnly by rememberSaveable { mutableStateOf(false) }
    var allQuery by rememberSaveable { mutableStateOf("") }
    var selectedQuery by rememberSaveable { mutableStateOf("") }
    val allListState = rememberLazyListState()
    val selectedListState = rememberLazyListState()
    val query = (if (selectedOnly) selectedQuery else allQuery).trim()
    val filtered = remember(applications, query, initialSelection, if (selectedOnly) selection else null) {
        applications.filter { entry ->
            // Previously saved, unlisted apps remain removable in Selected and Remove allowed apps.
            val visible = if (selectedOnly) entry.id in selection else entry.listed || entry.id !in initialSelection
            visible &&
                (query.isEmpty() || entry.label.contains(query, ignoreCase = true) ||
                    entry.id.contains(query, ignoreCase = true))
        }
    }
    val filters: @Composable () -> Unit = {
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !selectedOnly, onClick = { selectedOnly = false },
                modifier = Modifier.semantics { role = Role.RadioButton }, label = { Text("All apps") })
            FilterChip(selected = selectedOnly, onClick = { selectedOnly = true },
                modifier = Modifier.semantics { role = Role.RadioButton }, label = { Text("Selected (${selection.size})") })
        }
    }
    AppPickerFrame(title, action, requestClose, { applySelection(selection) }, filters, search = {
        OutlinedTextField(
            if (selectedOnly) selectedQuery else allQuery,
            { if (selectedOnly) selectedQuery = it else allQuery = it },
            label = { Text(if (selectedOnly) "Search selected" else "Search apps") },
            singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
        )
    }) { compact ->
        LazyColumn(
            state = if (selectedOnly) selectedListState else allListState,
            modifier = Modifier.fillMaxSize()
        ) {
            if (compact) item { filters() }
            if (filtered.isEmpty()) item {
                Caption(when {
                    selectedOnly && selection.isEmpty() -> "No apps selected yet."
                    query.isNotEmpty() -> "No apps match your search."
                    else -> "No apps available."
                }, Modifier.padding(vertical = 16.dp))
            }
            if (filtered.isNotEmpty() && (allowBulkSelection || selectedOnly)) {
                item {
                    val ids = remember(filtered) { filtered.mapTo(mutableSetOf()) { it.id } }
                    val allSelected = selection.containsAll(ids)
                    val label = when {
                        query.isEmpty() && allSelected -> "Deselect all"
                        query.isEmpty() -> "Select all"
                        allSelected -> "Deselect search results"
                        else -> "Select search results"
                    }
                    TextButton(onClick = {
                        selection = RuleSelection.toggleApps(selection, ids, query.isNotEmpty())
                    }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                    InsetDivider()
                }
            }
            items(filtered, key = { it.id }) { entry ->
                val icon by produceState(iconCache.get(entry.id), entry.id) {
                    if (value == null) value = withContext(Dispatchers.IO) {
                        runCatching { activity.packageManager.getApplicationIcon(entry.id)
                            .toBitmap(72, 72).asImageBitmap() }.getOrNull()?.also { iconCache.put(entry.id, it) }
                    }
                }
                val checked = entry.id in selection
                Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { value ->
                    selection = if (value) selection + entry.id else selection - entry.id
                }.padding(horizontal = 13.dp, vertical = 9.dp).heightIn(min = 42.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(30.dp)) }
                        ?: Spacer(Modifier.size(30.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.label, style = MaterialTheme.typography.bodyLarge)
                        if (!entry.available) Caption("Unavailable")
                    }
                    Checkbox(checked, onCheckedChange = null)
                }
            }
        }
    }
    if (confirmDiscard) AlertDialog(
        onDismissRequest = { confirmDiscard = false },
        title = { Text("Discard app selection changes?") },
        confirmButton = { TextButton(onClick = close) { Text("Discard changes") } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } }
    )
}

@Composable
private fun SitesDialog(
    title: String,
    initialSites: Set<String>,
    close: () -> Unit,
    action: String = "Apply",
    applySites: (Set<String>) -> Unit
) {
    var input by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initialSites.joinToString("\n")))
    }
    var errorLine by rememberSaveable { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    FocusDialog(title, close, {
        val hosts = mutableSetOf<String>()
        var offset = 0
        errorLine = 0
        for ((index, line) in input.text.lineSequence().withIndex()) {
            val start = offset
            if (line.isNotBlank()) {
                val host = BlockRules.domain(line.trim())
                if (host.isEmpty()) {
                    errorLine = index + 1
                    focus.requestFocus()
                    input = input.copy(selection = TextRange(start, start + line.length))
                    break
                }
                hosts.add(host)
            }
            offset = start + line.length
            if (input.text.getOrNull(offset) == '\r') offset++
            if (input.text.getOrNull(offset) == '\n') offset++
        }
        if (errorLine == 0) applySites(hosts)
    }, action) {
        val pages = remember(input.text) {
            input.text.lineSequence().map { RuleSelection.pageDomain(it) }.filter { it.isNotEmpty() }.distinct().toList()
        }
        when (pages.size) {
            0 -> Caption("One domain per line. Includes subdomains.")
            1 -> Text("Blocks all of ${pages.first()} and its subdomains.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            else -> Text("These links block all ${pages.size} domains and their subdomains.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        OutlinedTextField(input, {
            if (it.text != input.text) errorLine = 0
            input = it
        }, placeholder = { Text("youtube.com\nreddit.com") }, minLines = 3, maxLines = 6,
            isError = errorLine != 0,
            supportingText = if (errorLine != 0) ({ Text("Check the address on line $errorLine.") }) else null,
            modifier = Modifier.fillMaxWidth().focusRequester(focus), shape = RoundedCornerShape(14.dp))
    }
}

@Composable
private fun ScheduleDialog(activity: MainActivity, rule: Rule) {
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
    FocusDialog(if (repeating) "Repeating lock" else "One-time lock", close, {
        if (repeating) activity.saveRepeatingSchedule(rule, days, startMinute, endMinute)
        else activity.saveOneTimeSchedule(rule, firstAt, duration)
    }, "Save", bottom = true, sidePadding = 12.dp) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = dialogBodyHeight())
            .verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (repeating) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val overnight = endMinute <= startMinute
                    ScheduleTimeField("Starts at", activity.timeLabel(startMinute), Modifier.weight(1f).fillMaxHeight()) {
                        timeField = "Start time"
                    }
                    ScheduleTimeField("Ends at", activity.timeLabel(endMinute), Modifier.weight(1f).fillMaxHeight(),
                        nextDay = overnight) { timeField = "End time" }
                }
                ScheduleDayPresets(preset) { selection ->
                    if (selection == null && customDays == null) customDays = days
                    preset = selection
                }
                if (preset == null) {
                    ScheduleDayPicker(days) { customDays = it }
                }
                if (days == 0) Caption("Choose at least one start day.")
                if (days == 127 && startMinute == endMinute) {
                    Text("Runs every day without a planned gap.", color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium)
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
        val rowHeight = with(LocalDensity.current) { (36.sp.toDp() + 12.dp).coerceAtLeast(48.dp) }
        Row(Modifier.fillMaxWidth()) {
            for (label in if (use24Hour) listOf("Hours", "Minutes") else listOf("Hours", "Minutes", "AM/PM")) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Caption(label) }
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Spacer(Modifier.fillMaxWidth().height(rowHeight).background(
                MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.large))
            Row(Modifier.fillMaxWidth()) {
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

@Composable
private fun dialogBodyHeight() = (LocalConfiguration.current.screenHeightDp - 190).coerceIn(170, 640).dp

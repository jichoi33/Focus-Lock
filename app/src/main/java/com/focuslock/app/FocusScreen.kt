package com.focuslock.app

import android.os.SystemClock

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

@Composable
internal fun FocusWorkspace(activity: MainActivity) {
    val state = activity.snapshot ?: return
    val completed = activity.completedModes
    val hardActive = state.hard.active.isNotEmpty() && state.admin && state.secure
    val dialogOpen = activity.sheet != null || activity.schedule != null || activity.prompt != null || activity.hardStartReview != null
    val showCompletion = completed != 0 && !hardActive && !state.keyguardLocked
    if (showCompletion && !dialogOpen) {
        BackHandler(onBack = activity::dismissCompletion)
        CompletionScreen(activity.completionMillis, activity::dismissCompletion)
        return
    }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().imePadding(),
        contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 540.dp).fillMaxWidth().fillMaxHeight()) {
            WorkspaceHeader(
                Modifier.padding(start = 24.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
                onStatistics = { activity.sheet = "statistics" },
                onSettings = { activity.sheet = "settings" }
            )
            ModeControl(activity.mode, { activity.mode = it }, Modifier.padding(horizontal = 24.dp))
            key(activity.mode) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, end = 24.dp, top = 19.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (activity.mode == FocusMode.Hard) HardWorkspace(activity, state)
                    else SoftWorkspace(activity, state)
                }
            }
        }
    }
    WorkspaceDialogs(activity, state)
    if (showCompletion && activity.autoCelebration && completed and SessionCompletion.HARD != 0) {
        Dialog(
            onDismissRequest = activity::dismissCompletion,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            CompletionScreen(activity.completionMillis, activity::dismissCompletion)
        }
    }
}

@Composable
private fun WorkspaceHeader(modifier: Modifier = Modifier, onStatistics: () -> Unit, onSettings: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Focus Lock", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        IconButton(onClick = onStatistics) {
            Symbol("Chart", "Statistics", tint = colors.onSurfaceVariant)
        }
        Surface(shape = RoundedCornerShape(16.dp), color = colors.surface) {
            IconButton(onClick = onSettings, modifier = Modifier.size(48.dp)) {
                Symbol("Sliders", "Settings", tint = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ModeControl(mode: FocusMode, onChange: (FocusMode) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().background(colors.surfaceContainerHighest, RoundedCornerShape(15.dp))
            .padding(4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        FocusMode.entries.forEach { item ->
            val selected = mode == item
            val fill by animateColorAsState(if (selected) colors.surface else colors.surfaceContainerHighest,
                label = "selected mode")
            Surface(Modifier.weight(1f), color = fill, shape = RoundedCornerShape(12.dp),
                shadowElevation = if (selected) 1.dp else 0.dp) {
                Box(
                    Modifier.selectable(selected = selected, role = Role.Tab, onClick = { onChange(item) })
                        .heightIn(min = 44.dp).padding(vertical = 7.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(item.label, style = MaterialTheme.typography.labelLarge,
                        color = if (selected) colors.onSurface else colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun CardHeading(icon: String, title: String) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(43.dp).background(colors.primaryContainer, RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center) { Symbol(icon, tint = colors.primary) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun HardWorkspace(activity: MainActivity, state: FocusSnapshot) {
    val now by produceState(initialValue = System.currentTimeMillis(), state.hard) {
        value = System.currentTimeMillis()
        while (true) {
            delay(Rule.MINUTE - value % Rule.MINUTE)
            value = System.currentTimeMillis()
        }
    }
    val test = state.hard.active.any { it.rule.test }
    val onlyTest = test && state.hard.active.all { it.rule.test }
    val quick = state.hard.quickLock()
    if (state.hardEndElapsed > 0) {
        val title = when {
            onlyTest -> "Hard Lock test"
            state.hardEnforced -> null
            else -> "Hard Lock pending"
        }
        val release = remember(state.hard, now) { activity.releaseAfter(state.hard, state.hard.activeEnd(), now) }
        val countdownEnd = if (onlyTest || release.end == 0L) state.hardEndElapsed
            else state.hardEndElapsed + (release.end - state.hard.activeEnd())
        val unlock = if (release.end == 0L) "No upcoming unlock shown"
            else ClockLabels.deadline(release.end, now, activity.use24Hour, "Unlocks")
        RunningCard(title, countdownEnd, unlock, showCountdown = onlyTest || release.end != 0L) {
            if (onlyTest) TextButton(onClick = { activity.hardAction(FocusService.END_TEST) }) { Text("End test") }
            if (!state.hardEnforced && state.admin && state.secure) TextButton(onClick = activity::refreshHard) { Text("Activate") }
            if (quick != null) {
                fun extend(reviewed: Rule.Extension? = null) {
                    val plan = FocusService.requestExtension(activity, quick.extensionToken(), reviewed)
                    if (plan == null) {
                        activity.refreshHard()
                        return
                    }
                    val unlock = FocusService.unlockLabel(plan.unlock, System.currentTimeMillis(), ClockLabels.is24Hour(activity))
                    activity.prompt = Prompt(unlock, "A scheduled lock follows without a break. Extend Hard Lock?", "Extend") {
                        extend(plan)
                    }
                }
                TextButton(onClick = { extend() }) { Text(FocusService.EXTEND_LABEL) }
            }
        }
    } else {
        val needsSetup = !state.admin || !state.secure
        SessionCard(activity.quickDuration, { activity.sheet = "duration" },
            if (needsSetup) "Set up" else "Start", { activity.startHard() }) {
            if (!state.soft.active(SystemClock.elapsedRealtime())) {
                TextButton(onClick = { activity.startScheduleDraft(false) }) { Text("Schedule") }
            }
        }
        if (needsSetup) TestShortcut { activity.startHard(test = true) }
    }

    GroupCard { ActionRow("Schedules", onClick = activity::openSchedules) }
}

@Composable
internal fun ScheduleList(activity: MainActivity, state: FocusSnapshot, close: () -> Unit) {
    val changesAllowed = !state.soft.active(SystemClock.elapsedRealtime())
    val nextByRule = remember(state.hard) {
        state.hard.upcoming.groupBy { it.rule.id }.mapValues { (_, windows) -> windows.minBy { it.start } }
    }
    val activeIds = state.hard.active.map { it.rule.id }.toSet()
    val enforced = state.hardEnforced && state.admin && state.secure
    val scheduled = state.rules.filterNot { it.quick() }.sortedWith(
        compareBy<Rule> { it.id !in activeIds }.thenBy { nextByRule[it.id]?.start ?: Long.MAX_VALUE }
    )
    FocusDialog("Schedules", close, headerAction = {
        if (changesAllowed) IconButton(onClick = { activity.startScheduleDraft(true) }) {
            Symbol("Plus", "Add repeating schedule")
        }
    }) {
        if (!changesAllowed) Caption("Editing available after Soft Lock ends.")
        if (scheduled.isEmpty()) Caption("No schedules")
        else Column(Modifier.weight(1f, fill = false).heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
            val hasCurrent = scheduled.any { it.id in activeIds }
            if (hasCurrent || nextByRule.isNotEmpty()) {
                when {
                    !state.secure -> ActionRow("Set up screen lock", onClick = activity::repairSchedule)
                    !state.admin -> ActionRow("Allow screen locking", onClick = activity::repairSchedule)
                    hasCurrent && !enforced -> ActionRow("Activate Hard Lock", onClick = activity::repairSchedule)
                    !state.alarms && nextByRule.isNotEmpty() -> ActionRow("Allow alarms & reminders",
                        "Schedules may start late.", onClick = activity::repairSchedule)
                }
            }
            scheduled.forEachIndexed { index, rule ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ScheduleCard(activity, rule, rule.id in activeIds, enforced, changesAllowed,
                    { activity.editSchedule(rule) }, { activity.toggleSchedule(rule) }, { activity.deleteSchedule(rule) })
            }
        }
    }
}

@Composable
private fun TestShortcut(onTest: () -> Unit) {
    TextButton(onClick = onTest, modifier = Modifier.fillMaxWidth()) { Text("Try a 1-minute test") }
}

@Composable
private fun SessionCard(duration: DurationInput, edit: () -> Unit, label: String, start: () -> Unit,
                        rules: (@Composable () -> Unit)? = null) {
    TimerCard {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Edit duration", onClick = edit),
                verticalAlignment = Alignment.CenterVertically) {
                val total = duration.total
                if (total == null) Text("Set time", Modifier.weight(1f))
                else TimerValue(durationLabel(total), Modifier.weight(1f), size = 48)
                Symbol("Chev", tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            rules?.invoke()
        }
        PrimaryButton(label, start)
    }
}

@Composable
private fun BreakRow(activity: MainActivity, state: FocusSnapshot) {
    val b = state.breaks
    if (!b.enabled || state.hardEnforced || b.until > SystemClock.elapsedRealtime()) return
    val left = b.remaining()
    if (left > 0) GroupCard {
        ActionRow("Emergency break", value = "$left left", icon = "Clock", onClick = activity::offerBreak)
    } else Caption("Breaks refill at midnight")
}

@Composable
private fun ScheduleCard(activity: MainActivity, rule: Rule, active: Boolean, enforced: Boolean, changesAllowed: Boolean,
                         onEdit: () -> Unit, onToggle: () -> Unit, onDelete: () -> Unit) {
    val ended = !rule.repeats() && rule.to <= System.currentTimeMillis()
    val colors = MaterialTheme.colorScheme
    val edit = if (active || !changesAllowed) Modifier else Modifier.clickable(onClickLabel = "Edit schedule", onClick = onEdit)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).then(edit).padding(vertical = 14.dp, horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val time = if (rule.repeats()) {
                val range = "${activity.timeLabel(rule.startMinute)} – ${activity.timeLabel(rule.repeatEndMinute())}"
                if (rule.endsNextDay()) "$range (next day)" else range
            } else activity.dateLabel(rule.from)
            Text(time, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (!rule.name.isNullOrBlank() && rule.name != DEFAULT_REPEAT_NAME && rule.name != "One-time lock") {
                Text(rule.name, style = MaterialTheme.typography.bodyMedium)
            }
            Caption(if (rule.repeats()) repeatingDaysLabel(rule.days) else durationLabel(rule.requestedDuration()))
        }
        when {
            active -> Text(if (enforced) "Active" else "Not running",
                color = if (enforced) colors.primary else colors.error, style = MaterialTheme.typography.labelMedium)
            ended -> TextButton(onClick = onDelete, enabled = changesAllowed) { Text("Delete") }
            else -> Switch(rule.enabled, { onToggle() }, enabled = changesAllowed,
                modifier = Modifier.semantics { contentDescription = "${rule.name} schedule" })
        }
    }
}

@Composable
private fun SoftWorkspace(activity: MainActivity, state: FocusSnapshot) {
    val session = state.soft
    if (session.active(SystemClock.elapsedRealtime())) {
        val paused = state.blockingConnected && !session.test && state.breaks.until > SystemClock.elapsedRealtime()
        val title = when {
            session.test -> "Soft Lock test"
            !state.blockingConnected -> "Blocking paused"
            paused -> "On a break"
            else -> null
        }
        val countdownEnd = if (paused) minOf(state.breaks.until, session.timer.elapsedEnd) else session.timer.elapsedEnd
        val detail = "Session ends with this break.".takeIf { paused && countdownEnd == session.timer.elapsedEnd }
        RunningCard(title, countdownEnd, detail) {
            when {
                session.test -> PrimaryButton("End test", SoftBlocker::endTest)
                !state.blockingConnected -> PrimaryButton("Reconnect", { activity.openSettings(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS) })
                paused -> TextButton(onClick = { activity.resumeSoft(state.softSessionId) }) { Text("Resume") }
                else -> TextButton(onClick = { activity.sheet = "extend" }) { Text("Add time") }
            }
            if (!session.test && state.blockingConnected) {
                var menuOpen by remember { mutableStateOf(false) }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menuOpen = true }) { Symbol("More", "Session options") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (paused) DropdownMenuItem(text = { Text("Add time") }, onClick = {
                            menuOpen = false
                            activity.sheet = "extend"
                        })
                        DropdownMenuItem(text = { Text("Tighten rules") }, onClick = {
                            menuOpen = false
                            activity.openRuleTightening(state.softSessionId)
                        })
                    }
                }
            }
        }
        if (!session.test && state.blockingConnected) BreakRow(activity, state)
    } else {
        val empty = !activity.allowlist && activity.blockedApps.isEmpty() && activity.blockedSites.isEmpty()
        val label = when {
            empty -> "Choose what to block"
            !state.blockingConnected -> "Set up"
            else -> "Start"
        }
        SessionCard(activity.softDuration, { activity.sheet = "duration" }, label,
            { if (empty) activity.sheet = "rules" else activity.startSoft() }) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Edit Soft Lock rules") { activity.sheet = "rules" }
                .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(if (activity.allowlist) "Allowlist" else "Blocklist", Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium)
                Symbol("Chev", tint = MaterialTheme.colorScheme.outline)
            }
        }
        if (!state.accessibility) TestShortcut { activity.startSoft(test = true) }
    }
}

@Composable
internal fun LockNotificationSetup(activity: MainActivity, state: FocusSnapshot) {
    val step = state.notificationSetup ?: return
    GroupCard {
        ActionRow(step.label, icon = "Lock") { activity.openNotificationSetup(step) }
    }
}

@Composable
internal fun SoftPolicyCard(allowlist: Boolean, select: (Boolean) -> Unit) {
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !allowlist, onClick = { select(false) }, label = { Text("Blocklist") })
        FilterChip(selected = allowlist, onClick = { select(true) }, label = { Text("Allowlist") })
    }
    Caption(if (allowlist) "Use only selected apps." else "Block selected apps and websites.")
}

@Composable
internal fun ActionRow(title: String, description: String? = null, value: String? = null, icon: String? = null,
    onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 54.dp)
        .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        if (icon != null) Symbol(icon, tint = colors.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (description != null) Caption(description)
        }
        if (value != null) Caption(value)
        Symbol("Chev", tint = colors.outline)
    }
}

@Composable
internal fun SwitchRow(title: String, checked: Boolean, onChecked: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, onChecked, enabled = enabled)
    }
}

@Composable
internal fun InsetDivider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp),
    color = MaterialTheme.colorScheme.outlineVariant)

// Size the entire clock once per digit count. Seconds can change without shifting the layout.
@Composable
internal fun TimerValue(clock: String, modifier: Modifier = Modifier,
                        size: Int = 44, centered: Boolean = false) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart) {
        val style = remember(clock.length, size, constraints.maxWidth, measurer) {
            val base = TextStyle(fontSize = size.sp, fontWeight = FontWeight.Medium,
                letterSpacing = (-1).sp, fontFeatureSettings = "'tnum'")
            val sample = "8".repeat(clock.length - 6) + ":88:88"
            val width = measurer.measure(sample, base, softWrap = false).size.width.coerceAtLeast(1)
            val scale = (constraints.maxWidth.toFloat() / width).coerceIn(0.1f, 1f)
            base.copy(fontSize = (size * scale).sp, lineHeight = (size * 1.2f * scale).sp)
        }
        Text(clock, style = style, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun RunningCard(title: String?, end: Long, detail: String?, showCountdown: Boolean = true,
                        actions: @Composable RowScope.() -> Unit) {
    TimerCard {
        if (title != null) CardHeading("Clock", title)
        if (showCountdown) {
            val time by produceState(initialValue = SystemClock.elapsedRealtime(), end) {
                value = SystemClock.elapsedRealtime()
                while (value < end) {
                    delay(1_000)
                    value = SystemClock.elapsedRealtime()
                }
            }
            TimerValue(DurationLabels.remaining(end - time))
        }
        detail?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        Row(verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 780)
@Composable
private fun HomePreview() {
    FocusTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                WorkspaceHeader(onStatistics = {}, onSettings = {})
                ModeControl(FocusMode.Hard, {})
                SessionCard(DurationInput.of(DEFAULT_HARD_MINUTES), {}, "Start", {})
                GroupCard { ActionRow("Schedules") {} }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 820)
@Composable
private fun AllowlistPreview() {
    FocusTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                WorkspaceHeader(onStatistics = {}, onSettings = {})
                ModeControl(FocusMode.Soft, {})
                SessionCard(DurationInput.of(Rule.DAY), {}, "Start", {}) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Allowlist", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

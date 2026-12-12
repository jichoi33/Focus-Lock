@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.focuslock.app

import android.os.SystemClock

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

@Composable
internal fun FocusWorkspace(activity: MainActivity) {
    val state = activity.snapshot ?: return
    val hardActive = state.hard.active.isNotEmpty() && state.admin && state.secure
    val preview = activity.sheet == Sheet.Preview
    val dialogOpen = (activity.sheet != null && !preview) || activity.hardEditor.schedule != null ||
        activity.prompt != null || activity.hardStartReview != null
    val result = activity.completion?.takeUnless { hardActive || state.keyguardLocked }
    if (result != null && !dialogOpen) {
        CelebrationBars(activity)
        val done = { activity.dismissCompletion(result) }
        BackHandler(onBack = done)
        CompletionScreen(result, done)
        return
    }
    // Real results take priority. The preview has no access to the completion store.
    if (preview && !dialogOpen && !hardActive && !state.keyguardLocked) {
        CelebrationBars(activity)
        CelebrationPreview(activity.mode) { activity.sheet = Sheet.Settings }
        return
    }
    val colors = MaterialTheme.colorScheme
    // A notification can navigate to another page even in the middle of a fling.
    key(activity.navigationRequest) {
        val pager = remember { PagerState(activity.mode.ordinal) { FocusMode.entries.size } }
        val scope = rememberCoroutineScope()
        val visibleMode = FocusMode.entries[pager.currentPage]
        SideEffect { activity.mode = visibleMode }
        val softness by animateDpAsState(if (dialogOpen) 8.dp else 0.dp,
            tween(FocusDesign.fadeMs), label = "Sheet backdrop")
        Box(Modifier.fillMaxSize().background(colors.background).blur(softness),
            contentAlignment = Alignment.TopCenter) {
            HomeScene(pager, Modifier.matchParentSize())
            Column(Modifier.safeDrawingPadding().imePadding().widthIn(max = 540.dp).fillMaxSize()) {
                WorkspaceHeader(
                    Modifier.padding(start = FocusDesign.gutter, end = 12.dp, top = 8.dp, bottom = 8.dp),
                    onStatistics = { activity.sheet = Sheet.Statistics },
                    onSettings = { activity.sheet = Sheet.Settings }
                )
                ModeControl(visibleMode, { mode ->
                    scope.launch { pager.animateScrollToPage(mode.ordinal, animationSpec = tween(FocusDesign.pageMs)) }
                }, Modifier.padding(horizontal = FocusDesign.gutter), state, pager)
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    userScrollEnabled = !dialogOpen,
                    key = { FocusMode.entries[it].name }
                ) { page ->
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        val distance = abs(pager.getOffsetDistanceInPages(page)).coerceAtMost(1f)
                        alpha = 1f - 0.44f * distance
                        scaleX = 1f - 0.035f * distance
                        scaleY = scaleX
                    }) {
                        if (FocusMode.entries[page] == FocusMode.Hard) HardWorkspace(activity, state)
                        else SoftWorkspace(activity, state)
                    }
                }
            }
        }
    }
    WorkspaceDialogs(activity, state)
    // A Hard Lock celebration can open above an editor. Keep it open for the second
    // result without discarding the draft underneath.
    if (result != null && dialogOpen) {
        var continuing by remember { mutableStateOf(false) }
        if (continuing || (activity.autoCelebration && result.mode == SessionCompletion.HARD)) {
            val done = {
                continuing = result.hasNext
                activity.dismissCompletion(result)
            }
            Dialog(onDismissRequest = done,
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
            ) {
                CelebrationBars(activity)
                CompletionScreen(result, done)
            }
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
        IconButton(onClick = onSettings) {
            Symbol("Sliders", "Settings", tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ModeControl(mode: FocusMode, onChange: (FocusMode) -> Unit, modifier: Modifier = Modifier,
                         state: FocusSnapshot? = null, pager: PagerState? = null) {
    val colors = MaterialTheme.colorScheme
    val now = SystemClock.elapsedRealtime()
    BoxWithConstraints(modifier.fillMaxWidth().background(colors.surfaceContainerHighest.copy(alpha = .75f), FocusDesign.card)
        .padding(4.dp)) {
        val width = (maxWidth - 4.dp) / 2
        val offset = if (pager == null) animateDpAsState(if (mode == FocusMode.Hard) 0.dp else width + 4.dp,
            animationSpec = tween(FocusDesign.pageMs), label = "mode position") else null
        Box(Modifier.matchParentSize()) {
            Surface(Modifier.offset {
                val dx = if (pager != null) (width + 4.dp) *
                    (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                else requireNotNull(offset).value
                IntOffset(dx.roundToPx(), 0)
            }.width(width).fillMaxHeight(), color = colors.surface,
                shape = FocusDesign.segment, shadowElevation = 2.dp) {}
        }
        Row(Modifier.fillMaxWidth().selectableGroup().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FocusMode.entries.forEach { item ->
                val selected = mode == item
                val hard = item == FocusMode.Hard
                val active = state != null && if (hard) state.hardEndElapsed > now else state.soft.active(now)
                val warning = active && if (hard) !state.hardEnforced else !state.blockingConnected
                val paused = active && !hard && !warning && !state.soft.test && state.breaks.until > now
                val status = when {
                    warning -> "Needs attention"
                    paused -> "On a break"
                    active -> "Running"
                    else -> null
                }
                val ink by animateColorAsState(when {
                    warning -> colors.error
                    paused -> breakColor()
                    selected -> colors.primary
                    else -> colors.onSurfaceVariant
                }, tween(FocusDesign.fadeMs), label = "mode label")
                Row(Modifier.weight(1f).fillMaxHeight().clip(FocusDesign.segment)
                    .selectable(selected, role = Role.Tab, onClick = { onChange(item) })
                    .semantics { if (status != null) stateDescription = status }
                    .heightIn(min = 48.dp).padding(vertical = 7.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
                    if (active) Symbol(if (warning) "Alert" else if (paused) "Pause" else "Lock",
                        modifier = Modifier.size(16.dp), tint = ink)
                    Text(item.label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                        color = ink, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                }
            }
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
        RunningTimer(title, countdownEnd, unlock, showCountdown = onlyTest || release.end != 0L,
            warning = !onlyTest && !state.hardEnforced) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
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
            GroupCard { ActionRow("Schedules", icon = "Calendar", onClick = activity::openSchedules) }
        }
    } else {
        val needsSetup = !state.admin || !state.secure
        SessionTimer(activity.hardEditor.quickDuration, { activity.sheet = Sheet.Duration },
            if (needsSetup) "Set up" else "Start", { activity.startHard() },
            "Schedules", "Calendar", activity::openSchedules,
            test = if (needsSetup) ({ activity.startHard(test = true) }) else null)
    }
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
    FocusDialog("Schedules", close) {
        Column(Modifier.weight(1f, fill = false).heightIn(max = 540.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (changesAllowed) {
                GroupCard {
                    ActionRow("One-time lock", icon = "Clock") { activity.startScheduleDraft(false) }
                    InsetDivider()
                    ActionRow("Repeating lock", icon = "Repeat") { activity.startScheduleDraft(true) }
                }
            } else Caption("Editing available after Soft Lock ends.")
            if (scheduled.isEmpty()) {
                if (!changesAllowed) Caption("No schedules")
                return@Column
            }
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
private fun BreakRow(activity: MainActivity, state: FocusSnapshot) {
    val b = state.breaks
    if (!b.enabled || state.hardEnforced || b.until > SystemClock.elapsedRealtime()) return
    val left = b.remaining()
    if (left > 0) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
            ActionRow("Emergency break", value = "$left left", onClick = activity::offerBreak)
        }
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
                modifier = Modifier.semantics { contentDescription = activity.scheduleDescription(rule) })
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
        RunningTimer(title, countdownEnd, detail, paused = paused, warning = !state.blockingConnected) {
            when {
                session.test -> PrimaryButton("End test", SoftBlocker::endTest)
                !state.blockingConnected -> {
                    PrimaryButton("Reconnect", { activity.openSettings(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS) })
                    TextButton(onClick = { activity.openRuleTightening(state.softSessionId) }) { Text("Rules") }
                }
                else -> {
                    if (paused) PrimaryButton("Resume", { activity.resumeSoft(state.softSessionId) })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                        TextButton(onClick = { activity.openExtension(state.softSessionId) }) { Text("Add time") }
                        TextButton(onClick = { activity.openRuleTightening(state.softSessionId) }) { Text("Rules") }
                    }
                    BreakRow(activity, state)
                }
            }
        }
    } else {
        val empty = !activity.softEditor.allowlist && activity.softEditor.blockedApps.isEmpty() && activity.softEditor.blockedSites.isEmpty()
        val label = when {
            empty -> "Choose what to block"
            !state.blockingConnected -> "Connect Soft Lock"
            else -> "Start"
        }
        SessionTimer(activity.softEditor.softDuration, { activity.sheet = Sheet.Duration }, label,
            { if (empty) activity.sheet = Sheet.Rules else activity.startSoft() },
            if (empty) null else if (activity.softEditor.allowlist) "Allowlist" else "Blocklist",
            "List", { activity.sheet = Sheet.Rules },
            test = if (!state.accessibility) ({ activity.startSoft(test = true) }) else null)
    }
}

@Composable
internal fun SoftPolicyCard(allowlist: Boolean, select: (Boolean) -> Unit) {
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !allowlist, onClick = { select(false) }, label = { Text("Blocklist") })
        FilterChip(selected = allowlist, onClick = { select(true) }, label = { Text("Allowlist") })
    }
    Caption(if (allowlist) "Use only selected apps." else "Block selected apps and websites.")
}

@Composable
internal fun ActionRow(title: String, description: String? = null, value: String? = null, icon: String? = null,
    onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val stackValue = value != null && (LocalDensity.current.fontScale > 1.15f ||
        LocalConfiguration.current.screenWidthDp < 360 || value.length > 14)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = FocusDesign.actionHeight)
        .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        if (icon != null) Symbol(icon, tint = colors.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (description != null) Caption(description)
            if (stackValue) Caption(value)
        }
        if (!stackValue && value != null) Caption(value)
        Symbol("Chev", tint = colors.outline)
    }
}

@Composable
internal fun SwitchRow(title: String, checked: Boolean, onChecked: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().heightIn(min = FocusDesign.actionHeight).padding(horizontal = 16.dp, vertical = 5.dp),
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
                        size: Int = 44, centered: Boolean = false, accentSeconds: Boolean = false,
                        ink: Color = MaterialTheme.colorScheme.onSurface) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart) {
        val style = remember(clock.length, size, constraints.maxWidth, measurer, LocalDensity.current) {
            val base = TextStyle(fontSize = size.sp, fontWeight = FontWeight.Medium,
                letterSpacing = (-0.028).em, fontFeatureSettings = "'tnum'")
            val sample = "8".repeat(clock.length - 6) + ":88:88"
            val width = measurer.measure(sample, base, softWrap = false).size.width.coerceAtLeast(1)
            // Nonlinear accessibility font scaling means resizing sp once can still clip.
            var scale = (constraints.maxWidth * 0.98f / width).coerceIn(0.1f, 1f)
            while (scale > 0.1f && measurer.measure(sample, base.copy(fontSize = (size * scale).sp),
                    softWrap = false).size.width > constraints.maxWidth) scale *= 0.96f
            base.copy(fontSize = (size * scale).sp, lineHeight = (size * 1.2f * scale).sp)
        }
        val secondsColor = if (ink == MaterialTheme.colorScheme.onSurface) MaterialTheme.colorScheme.secondary else ink
        val display = buildAnnotatedString {
            append(clock)
            if (accentSeconds) {
                val separator = SpanStyle(color = secondsColor, fontWeight = FontWeight.Light)
                addStyle(separator, clock.length - 6, clock.length - 5)
                addStyle(separator, clock.length - 3, clock.length - 2)
                addStyle(SpanStyle(color = secondsColor), clock.length - 2, clock.length)
            }
        }
        Text(display, style = style, color = ink, maxLines = 1, softWrap = false)
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 780)
@Composable
private fun HomePreview() = WorkspacePreview(FocusMode.Hard)

@Preview(showBackground = true, widthDp = 360, heightDp = 680)
@Composable
private fun AllowlistPreview() = WorkspacePreview(FocusMode.Soft)

@Composable
private fun WorkspacePreview(mode: FocusMode) {
    FocusTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                WorkspaceHeader(Modifier.padding(horizontal = FocusDesign.gutter, vertical = 8.dp), {}, {})
                ModeControl(mode, {}, Modifier.padding(horizontal = FocusDesign.gutter))
                val hard = mode == FocusMode.Hard
                SessionTimer(DurationInput.of(if (hard) DEFAULT_HARD_MINUTES else Rule.DAY),
                    {}, "Start", {}, if (hard) "Schedules" else "Allowlist", if (hard) "Calendar" else "List", {})
            }
        }
    }
}

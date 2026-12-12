package com.focuslock.app

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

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
    val accessibility: Boolean,
    val blockingConnected: Boolean,
    val breaks: EmergencyBreaks
)

internal const val DEFAULT_HARD_MINUTES = 60
internal const val DEFAULT_REPEAT_NAME = "Repeating lock"

internal val repeatDayPresets = mapOf(127 to "Every day", 31 to "Weekdays", 96 to "Weekends")
internal val focusDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

internal fun repeatingDaysLabel(mask: Int): String = repeatDayPresets[mask]
    ?: focusDays.filterIndexed { index, _ -> mask and (1 shl index) != 0 }.joinToString(", ")

internal fun durationLabel(total: Int): String = DurationLabels.fromMinutes(total)

class MainActivity : ComponentActivity() {
    private lateinit var hardStore: FocusStore
    private lateinit var softStore: SoftStore
    private lateinit var completionStore: SessionCompletion
    private val completionChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            SessionCompletion.PENDING, SessionCompletion.HARD_RESULT, SessionCompletion.SOFT_RESULT,
            SessionCompletion.HARD_TIME, SessionCompletion.SOFT_TIME -> updateCompletion()
        }
    }
    private val handler = Handler(Looper.getMainLooper())
    private val updateBoundary = Runnable { update() }
    private val blockingChanged = Runnable {
        update()
        if (SoftBlocker.isConnected()) resumeSetup()
    }
    private val hardChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> update() }
    private val softChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "end_elapsed") update()
    }

    internal var autoCelebration by mutableStateOf(false)
        private set

    internal var use24Hour by mutableStateOf(false)
        private set

    internal fun dateLabel(time: Long) = ClockLabels.dateTime(time, use24Hour)
    internal fun timeLabel(minute: Int) = ClockLabels.time(minute, use24Hour)
    internal fun releaseAfter(state: Rule.State, end: Long, now: Long): Rule.Release =
        state.releaseAfter(end, now, ZoneId.systemDefault())

    internal var snapshot by mutableStateOf<FocusSnapshot?>(null)
        private set
    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            update()
        }
    }
    internal var completion by mutableStateOf<CompletedLock?>(null)
        private set
    internal var navigationRequest by mutableStateOf(0L)
        private set
    internal var mode by mutableStateOf(FocusMode.Soft)
    internal var quickDuration by mutableStateOf(DurationInput.of(DEFAULT_HARD_MINUTES))
    internal var softDuration by mutableStateOf(DurationInput.of(Rule.DAY))
    internal var allowlist by mutableStateOf(false)
    internal var allowBrowserTabs by mutableStateOf(false)
    internal var strictSites by mutableStateOf(false)
    internal var blockedApps by mutableStateOf(emptySet<String>())
    internal var allowedApps by mutableStateOf(emptySet<String>())
    internal var blockedSites by mutableStateOf(emptySet<String>())
    private enum class SetupAction { Hard, HardTest, Soft, SoftTest, Schedule }
    private enum class SetupPermission { ScreenLock, Admin, Alarms, Accessibility }

    private var setupAction: SetupAction? = null
    private var setupPermission: SetupPermission? = null
    private var checkingApps: Job? = null
    internal var extensionChoice = SoftExtension.DEFAULT
    internal var extensionSessionId: String? = null
    internal var diagnosticsOrigin = "settings"
    internal var pendingSoftTest by mutableStateOf(false)
        private set
    private var scheduleForReview: Rule? = null
    internal var hardStartReview by mutableStateOf<HardStartReview?>(null)
    internal var prompt by mutableStateOf<Prompt?>(null)
    internal var schedule by mutableStateOf<Rule?>(null)
    internal var sheet by mutableStateOf<String?>(null)
    internal var tighteningSessionId: String? = null
        private set

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshHard()
        refreshSoftNotification()
    }

    override fun attachBaseContext(newBase: Context) {
        val english = Configuration().apply { setLocale(Locale.ENGLISH) }
        super.attachBaseContext(newBase.createConfigurationContext(english))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cleanupUpdateCache(applicationContext)
        hardStore = FocusStore(this)
        softStore = SoftStore(this)
        completionStore = SessionCompletion(this)
        mode = if (savedInstanceState != null) {
            if (savedInstanceState.getBoolean("soft_mode", true)) FocusMode.Soft else FocusMode.Hard
        } else {
            intent.lockMode() ?: FocusMode.Soft
        }
        quickDuration = savedInstanceState.readDuration("hard", DurationInput.of(DEFAULT_HARD_MINUTES))
        softDuration = savedInstanceState.readDuration("soft", DurationInput.of(Rule.DAY))
        blockedApps = savedInstanceState?.getStringArrayList("soft_apps")?.toSet() ?: softStore.selectedApps(false)
        allowedApps = savedInstanceState?.getStringArrayList("allowed_apps")?.toSet() ?: softStore.selectedApps(true)
        blockedSites = savedInstanceState?.getStringArrayList("soft_sites")?.toSet() ?: softStore.blockedSites()
        strictSites = savedInstanceState?.getBoolean("unverifiable") ?: softStore.blockUnverifiable()
        allowBrowserTabs = savedInstanceState?.getBoolean("allow_browser_tabs") ?: softStore.draftTabs()
        allowlist = savedInstanceState?.getBoolean("allowlist") ?: softStore.draftAllowlist()
        sheet = savedInstanceState?.getString("rule_editor")
        pendingSoftTest = savedInstanceState?.getBoolean("pending_soft_test") == true
        tighteningSessionId = savedInstanceState?.getString("editing_session")
        extensionChoice = savedInstanceState?.getString("extension_choice")?.let(SoftExtension::valueOf)
            ?: SoftExtension.DEFAULT
        extensionSessionId = savedInstanceState?.getString("extension_session")
        schedule = savedInstanceState?.getBundle("schedule_editor")?.readSchedule()
        scheduleForReview = savedInstanceState?.getBundle("schedule_review")?.readSchedule()
        setupAction = savedInstanceState?.getString("setup_action")?.let(SetupAction::valueOf)
        setupPermission = savedInstanceState?.getString("setup_permission")?.let(SetupPermission::valueOf)
        styleSystemBars(resources.configuration)
        update()
        openReminderSchedule(intent)
        if (savedInstanceState == null) openSoftBreak(intent)
        setContent { FocusTheme { FocusWorkspace(this) } }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        styleSystemBars(newConfig)
    }

    private fun styleSystemBars(configuration: Configuration) {
        val night = configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val transparent = android.graphics.Color.TRANSPARENT
        val style = androidx.activity.SystemBarStyle.auto(transparent, transparent) { night }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (sheet == CELEBRATION_PREVIEW) sheet = null
        intent.lockMode()?.let {
            mode = it
            navigationRequest++
        }
        update()
        openReminderSchedule(intent)
        openSoftBreak(intent)
    }

    private fun openSoftBreak(intent: Intent) {
        if (intent.action != LockNotifications.OPEN_SOFT_BREAK ||
            intent.getStringExtra("session") != softStore.sessionId()) return
        if (snapshot?.soft?.let { !it.test && it.active(SystemClock.elapsedRealtime()) } == true) offerBreak()
    }

    private fun openReminderSchedule(intent: Intent) {
        if (intent.action != LockNotifications.OPEN_SCHEDULE || schedule != null || sheet != null || prompt != null) return
        val id = intent.getStringExtra(LockNotifications.RULE_ID)
        val current = snapshot ?: return
        if (current.hard.active.any { it.rule.id == id }) return
        current.rules.firstOrNull { it.id == id && it.enabled && !it.quick() }?.let {
            if (current.soft.active(SystemClock.elapsedRealtime())) openSchedules() else editSchedule(it)
        }
    }

    private fun Intent?.lockMode(): FocusMode? = when (this?.action) {
        LockNotifications.OPEN_HARD, LockNotifications.OPEN_SCHEDULE -> FocusMode.Hard
        LockNotifications.OPEN_SOFT, LockNotifications.OPEN_SOFT_BREAK -> FocusMode.Soft
        else -> null
    }

    private fun Bundle?.readDuration(prefix: String, defaults: DurationInput = DurationInput()): DurationInput {
        return DurationInput(
            hours = this?.getString("${prefix}_hours") ?: defaults.hours,
            minutes = this?.getString("${prefix}_minutes") ?: defaults.minutes
        )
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

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("soft_mode", mode == FocusMode.Soft)
        outState.putString("hard_hours", quickDuration.hours)
        outState.putString("hard_minutes", quickDuration.minutes)
        outState.putString("soft_hours", softDuration.hours)
        outState.putString("soft_minutes", softDuration.minutes)
        outState.putBoolean("allowlist", allowlist)
        outState.putBoolean("unverifiable", strictSites)
        outState.putBoolean("allow_browser_tabs", allowBrowserTabs)
        outState.putStringArrayList("soft_apps", ArrayList(blockedApps))
        outState.putStringArrayList("allowed_apps", ArrayList(allowedApps))
        outState.putStringArrayList("soft_sites", ArrayList(blockedSites))
        outState.putBundle("schedule_editor", schedule?.saveSchedule())
        outState.putBundle("schedule_review", scheduleForReview?.saveSchedule())
        // A rotation during confirmation returns to the wheel without committing an extension.
        if (sheet == "extend" || (prompt?.timing != null && extensionSessionId != null)) {
            outState.putString("rule_editor", "extend")
            outState.putString("extension_choice", extensionChoice.name)
            outState.putString("extension_session", extensionSessionId)
        }
        if (sheet in setOf("statistics", "settings", "tighten", "current-apps", "current-sites", "rules", "apps", "sites", "tighten-apps", "tighten-sites",
                "schedules", "updates", CELEBRATION_PREVIEW)) {
            outState.putString("rule_editor", sheet)
            outState.putString("editing_session", tighteningSessionId)
        }
        outState.putBoolean("pending_soft_test", pendingSoftTest)
        outState.putString("setup_action", setupAction?.name)
        outState.putString("setup_permission", setupPermission?.name)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unlocked, filter, Context.RECEIVER_EXPORTED)
        else registerReceiver(unlocked, filter)
    }

    override fun onStop() {
        unregisterReceiver(unlocked)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        hardStore.observe(hardChanged)
        softStore.observe(softChanged)
        completionStore.observe(completionChanged)
        SoftBlocker.observeConnection(blockingChanged)
        FocusService.enforcementChanged = blockingChanged
        refreshHard()
        refreshSoftNotification()
        if (setupPermission != null) resumeSetup()
        else if (pendingSoftTest && mode == FocusMode.Soft && sheet == null && prompt == null) {
            // Rebuild the confirmation after rotation. Never start a test on resume.
            startSoft(test = true)
        }
        else if (prompt == null) {
            scheduleForReview?.let { applySchedule(it, review = true) }
        }
    }

    override fun onPause() {
        hardStore.unobserve(hardChanged)
        softStore.unobserve(softChanged)
        completionStore.unobserve(completionChanged)
        SoftBlocker.unobserveConnection(blockingChanged)
        if (FocusService.enforcementChanged === blockingChanged) FocusService.enforcementChanged = null
        handler.removeCallbacks(updateBoundary)
        super.onPause()
    }

    private fun update() {
        use24Hour = ClockLabels.is24Hour(this)
        autoCelebration = completionStore.autoEnabled()
        val clock = SessionClock(this)
        val rules = hardStore.rules()
        softStore.checkCompletion(clock, completionStore)
        val savedSoft = softStore.read()
        val soft = SoftBlocker.activeTest() ?: savedSoft
        val windows = Rule.at(rules, clock.wall, clock.elapsed, clock.boot, ZoneId.systemDefault())
        completionStore.reconcileHard(clock, windows)
        updateCompletion()
        val keyguard = getSystemService(KeyguardManager::class.java)
        val hardEndElapsed = if (windows.active.isEmpty()) 0L else clock.elapsed + (windows.activeEnd() - clock.wall)
        val hardNotices = LockNotifications.available(this, false)
        val softNotices = LockNotifications.available(this, true)
        val hardVisible = hardNotices && LockNotifications.channelVisible(this, FocusService.CHANNEL)
        val screenVisible = LockNotifications.screenVisible(this)
        val setup = when {
            !getSystemService(NotificationManager::class.java).areNotificationsEnabled() -> NotificationSetup.App
            !hardVisible -> NotificationSetup.HardChannel
            !softNotices || !LockNotifications.channelVisible(this, LockNotifications.SOFT_CHANNEL) -> NotificationSetup.SoftChannel
            !screenVisible -> NotificationSetup.LockScreen
            else -> null
        }
        snapshot = FocusSnapshot(
            rules, windows, hardEndElapsed, FocusService.hardEnforcedUntil > clock.elapsed, keyguard.isKeyguardLocked,
            soft, softStore.sessionId(), keyguard.isDeviceSecure,
            FocusAdmin.enabled(this), AlarmReceiver.canSchedule(this),
            setup, hardVisible && screenVisible, softNotices,
            SoftBlocker.enabled(this), SoftBlocker.isConnected(), EmergencyBreaks.read(this, clock, savedSoft)
        )
        handler.removeCallbacks(updateBoundary)
        val hardDelay = if (windows.next == Long.MAX_VALUE) Long.MAX_VALUE else windows.next - clock.wall
        val softDelay = if (soft.active(clock.elapsed)) soft.timer.elapsedEnd - clock.elapsed else Long.MAX_VALUE
        val until = snapshot?.breaks?.until ?: 0L
        val reset = snapshot?.breaks?.nextReset ?: Long.MAX_VALUE
        val nextDelay = minOf(hardDelay, softDelay, if (reset != Long.MAX_VALUE) reset - clock.elapsed else Long.MAX_VALUE,
            if (until > clock.elapsed) until - clock.elapsed else Long.MAX_VALUE)
        if (nextDelay != Long.MAX_VALUE) handler.postDelayed(updateBoundary, nextDelay.coerceAtLeast(1L))
    }

    private fun updateCompletion() {
        val pending = completionStore.pending()
        val mode = when {
            pending and SessionCompletion.HARD != 0 -> SessionCompletion.HARD
            pending and SessionCompletion.SOFT != 0 -> SessionCompletion.SOFT
            else -> {
                completion = null
                return
            }
        }
        completion = CompletedLock(mode, completionStore.protectedMillis(mode), hasNext = pending != mode)
    }

    internal fun dismissCompletion(result: CompletedLock) {
        if (completion != result) return
        completionStore.dismiss(result.mode)
        updateCompletion()
    }

    internal fun refreshHard() {
        update()
        val current = snapshot ?: return
        AlarmReceiver.schedule(this, current.hard)
        if (current.admin && (current.hard.active.isNotEmpty() || FocusService.running)) {
            try {
                FocusService.refresh(this)
            } catch (error: RuntimeException) {
                if (error !is IllegalStateException && error !is SecurityException) throw error
                AlarmReceiver.showStartFailure(this, current.hard)
                if (current.hard.active.isNotEmpty()) notify("Hard Lock couldn’t start. Try again.")
            }
        }
    }

    private fun refreshSoftNotification() {
        val current = snapshot ?: return
        if (current.softNotifications && current.blockingConnected && current.soft.active(SystemClock.elapsedRealtime())) {
            LockNotifications.showSoft(this, current.soft)
        }
    }

    internal fun setAutoCelebration(enabled: Boolean) {
        completionStore.setAutoEnabled(enabled)
        if (enabled && !SessionCompletion.canOpenOnUnlock(this)) {
            openSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, app = true)
        }
        update()
    }

    internal fun openSettings(action: String, app: Boolean = false) {
        val intent = Intent(action).apply { if (app) data = Uri.fromParts("package", packageName, null) }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    internal fun enableAdmin() {
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, FocusAdmin.component(this))
            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Focus Lock uses device admin to reapply the screen lock during a session.")
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            notify("Device admin settings are unavailable on this device.")
        }
    }

    internal fun openNotificationSetup(step: NotificationSetup) {
        when (step) {
            NotificationSetup.App, NotificationSetup.HardChannel -> openNotificationSettings(FocusService.CHANNEL)
            NotificationSetup.SoftChannel -> openNotificationSettings(LockNotifications.SOFT_CHANNEL)
            NotificationSetup.LockScreen -> openLockScreenSettings()
        }
    }

    internal fun openScheduleReminderSettings() {
        ScheduleReminders.channel(this)
        openNotificationSettings(ScheduleReminders.CHANNEL)
    }

    private fun openNotificationSettings(channel: String) {
        val asked = getPreferences(MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 33 &&
            !getSystemService(NotificationManager::class.java).areNotificationsEnabled() &&
            (!asked.getBoolean("asked_notice", false) || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            asked.edit().putBoolean("asked_notice", true).apply()
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val appSettings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            if (!getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
                startActivity(appSettings)
            } else {
                val channelSettings = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, channel)
                try {
                    startActivity(channelSettings)
                } catch (_: ActivityNotFoundException) {
                    startActivity(appSettings)
                }
            }
        }
    }

    private fun setupPrompt(
        action: SetupAction, permission: SetupPermission,
        title: String, message: String, button: String = "Open settings", open: () -> Unit
    ) {
        prompt = Prompt(title, message, button, cancel = {
            if (action == SetupAction.Schedule) dismissScheduleReview()
            if (action == SetupAction.SoftTest) pendingSoftTest = false
        }) {
            setupAction = action
            setupPermission = permission
            open()
        }
    }

    private fun resumeSetup() {
        val action = setupAction ?: return
        val current = snapshot ?: return
        val granted = when (setupPermission) {
            SetupPermission.ScreenLock -> current.secure
            SetupPermission.Admin -> current.admin
            SetupPermission.Alarms -> current.alarms
            SetupPermission.Accessibility -> {
                // Android may connect the enabled service shortly after the activity resumes.
                if (current.accessibility && !current.blockingConnected) return
                current.blockingConnected
            }
            null -> return
        }
        setupPermission = null
        setupAction = null
        if (!granted) {
            if (action == SetupAction.Schedule) dismissScheduleReview()
            if (action == SetupAction.SoftTest) pendingSoftTest = false
            return
        }
        when (action) {
            SetupAction.Hard, SetupAction.HardTest -> startHard(action == SetupAction.HardTest)
            SetupAction.Soft, SetupAction.SoftTest -> startSoft(action == SetupAction.SoftTest)
            SetupAction.Schedule -> scheduleForReview?.let { applySchedule(it, review = true) }
        }
    }

    private fun requireHard(action: SetupAction): Boolean {
        val current = snapshot ?: return false
        if (!current.secure) {
            setupPrompt(action, SetupPermission.ScreenLock, "Set up screen lock",
                "Set an Android PIN, pattern, or password so Focus Lock can lock the screen.") {
                openSettings(Settings.ACTION_SECURITY_SETTINGS)
            }
            return false
        }
        if (!current.admin) {
            setupPrompt(action, SetupPermission.Admin, "Allow screen locking",
                "Allow Focus Lock to activate the Android lock screen during a Hard Lock session.",
                "Continue", ::enableAdmin)
            return false
        }
        if (action == SetupAction.Schedule && Build.VERSION.SDK_INT >= 31 && !current.alarms) {
            setupPrompt(action, SetupPermission.Alarms, "Allow scheduled starts",
                "Allow Alarms & reminders so Focus Lock can start your schedule on time.") {
                openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, true)
            }
            return false
        }
        return true
    }

    internal fun openLockScreenSettings() {
        try {
            startActivity(Intent("android.settings.LOCK_SCREEN_SETTINGS"))
        } catch (_: ActivityNotFoundException) {
            openSettings(Settings.ACTION_SETTINGS)
        }
    }

    internal fun startHard(test: Boolean = false) {
        val minutes = if (test) 1 else quickDuration.total ?: return invalidDuration()
        update()
        if (!requireHard(if (test) SetupAction.HardTest else SetupAction.Hard)) return
        val current = snapshot ?: return
        if (current.hard.active.isNotEmpty()) return
        if (test) {
            if (current.hard.next - System.currentTimeMillis() <= Rule.MINUTE) {
                notify("A scheduled Hard Lock is about to start.")
                return
            }
            val controls = if (current.hardLockScreen) "To stop early, tap End test in the lock screen notification."
                else "It ends automatically."
            prompt = Prompt("Test Hard Lock?", "Locks for 1 minute. $controls", "Start test") {
                beginHard(minutes, test = true)
            }
        } else reviewHardStart(minutes)
    }

    private fun reviewHardStart(minutes: Int, updated: Boolean = false) {
        val current = snapshot ?: return
        val clock = SessionClock(this)
        val planned = clock.start(minutes * Rule.MINUTE)
        val release = releaseAfter(current.hard, planned.wallEnd, clock.wall)
        val unlock = release.end.takeIf { it > 0L }?.let { ClockLabels.deadline(it, clock.wall, use24Hour, "Unlocks") }
        val extension = release.extension?.let {
            val name = it.rule.name.orEmpty().ifBlank { "A scheduled lock" }
            "$name extends this lock."
        }
        hardStartReview = HardStartReview(unlock, extension, updated) {
            beginHard(minutes, test = false, reviewed = release)
        }
    }

    private fun beginHard(minutes: Int, test: Boolean, reviewed: Rule.Release? = null) {
        update()
        if (!requireHard(if (test) SetupAction.HardTest else SetupAction.Hard)) return
        val clock = SessionClock(this)
        val latest = hardStore.state(clock)
        if (latest.active.isNotEmpty() || (test && latest.next - clock.wall <= Rule.MINUTE)) {
            notify("A Hard Lock is already active or about to start.")
            return
        }
        val timer = clock.start(minutes * Rule.MINUTE)
        if (reviewed != null) {
            val release = releaseAfter(latest, timer.wallEnd, clock.wall)
            if (release.end / Rule.MINUTE != reviewed.end / Rule.MINUTE ||
                release.extension?.key() != reviewed.extension?.key()) {
                reviewHardStart(minutes, updated = true)
                return
            }
        }
        val rule = Rule().apply {
            id = Rule.QUICK_ID
            name = if (test) "Hard Lock test" else "Lock now"
            this.test = test
            this.timer = timer
            from = clock.wall
            to = timer.wallEnd
        }
        hardStore.put(rule)
        refreshHard()
    }

    internal fun saveRules() {
        softStore.saveDraft(allowlist, allowBrowserTabs, strictSites, allowedApps, blockedApps, blockedSites)
        val test = pendingSoftTest
        pendingSoftTest = false
        sheet = null
        if (test) startSoft(test = true)
    }

    internal fun closeRules() {
        val savedMode = softStore.draftAllowlist()
        val savedTabs = softStore.draftTabs()
        val savedStrict = softStore.blockUnverifiable()
        val allowed = softStore.selectedApps(true)
        val blocked = softStore.selectedApps(false)
        val sites = softStore.blockedSites()
        fun discard() {
            allowlist = savedMode
            allowBrowserTabs = savedTabs
            strictSites = savedStrict
            allowedApps = allowed
            blockedApps = blocked
            blockedSites = sites
            pendingSoftTest = false
            sheet = null
        }
        if (allowlist != savedMode || allowBrowserTabs != savedTabs || strictSites != savedStrict ||
            allowedApps != allowed || blockedApps != blocked || blockedSites != sites) {
            prompt = Prompt("Discard rule changes?", "Your saved rules will stay the same.", "Discard", confirm = ::discard)
        } else discard()
    }

    private fun softTiming(clock: SessionClock, from: Long, end: Long, starting: Boolean): SoftTiming {
        val overlap = LockPreview.soft(hardStore.rules(), clock.wall, clock.elapsed, clock.boot,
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
                if (hard != null) add("Schedules can’t be edited during Soft Lock.")
                val breaks = EmergencyBreaks.current(this@MainActivity)
                if (!breaks.enabled) add("Emergency breaks are off.")
                else if (breaks.remaining() == 0) add("No breaks left until midnight.")
                if (!LockNotifications.available(this@MainActivity, true)) add("Countdown notifications are off.")
            }
        }
        return SoftTiming(ClockLabels.deadline(end, clock.wall, use24Hour, "Ends"), unlock, hard, notices)
    }

    private fun startTiming(minutes: Int): SoftTiming {
        val clock = SessionClock(this)
        return softTiming(clock, clock.wall, clock.wall + minutes * Rule.MINUTE, starting = true)
    }

    internal fun startSoft(test: Boolean = false) {
        val minutes = if (test) 1 else softDuration.total ?: return invalidDuration()
        val usingAllowlist = allowlist
        val apps = if (usingAllowlist) allowedApps else blockedApps
        checkingApps?.cancel()
        pendingSoftTest = test
        checkingApps = lifecycleScope.launch {
            val hasApps = apps.isNotEmpty() && withContext(Dispatchers.IO) {
                AppCatalog.hasSelectedApp(applicationContext, apps, usingAllowlist)
            }
            if (sheet != null || prompt != null || mode != FocusMode.Soft || usingAllowlist != allowlist ||
                apps != (if (usingAllowlist) allowedApps else blockedApps) ||
                (!test && minutes != softDuration.total) ||
                snapshot?.soft?.active(SystemClock.elapsedRealtime()) == true) {
                pendingSoftTest = false
                return@launch
            }
            reviewSoftStart(test, minutes, apps, hasApps)
        }
    }

    private fun reviewSoftStart(test: Boolean, minutes: Int, apps: Set<String>, hasApps: Boolean) {
        if (!allowlist && !hasApps && blockedSites.isEmpty()) {
            sheet = "rules"
            notify("Choose apps or websites to block.")
            return
        }
        if (!requireSoftConnection(test)) return
        val usingAllowlist = allowlist
        val sites = if (usingAllowlist) emptySet() else blockedSites
        val tabs = allowBrowserTabs
        val strict = strictSites
        val timing = if (test) null else startTiming(minutes)
        var diagnostics = false
        val summary = when {
            test -> "You can end the test early."
            usingAllowlist && !hasApps -> "Essential apps only."
            usingAllowlist -> "Allowlist"
            else -> "Blocklist"
        }
        prompt = Prompt(if (test) "Start 1-minute test?" else "Start Soft Lock?", summary,
            if (test) "Start test" else "Start", timing = timing,
            cancel = { pendingSoftTest = false },
            testDiagnostics = if (test) ({ enabled -> diagnostics = enabled }) else null) {
            if (!requireSoftConnection(test)) return@Prompt
            pendingSoftTest = false
            if (SoftBlocker.activeTest() == null &&
                !softStore.read().active(SystemClock.elapsedRealtime())) {
                if (test) {
                    SoftBlocker.startTest(apps, sites, strict, usingAllowlist, tabs, diagnostics)
                } else if (startTiming(minutes) != timing) {
                    startSoft()
                } else {
                    softStore.start(minutes * Rule.MINUTE, apps, sites, strict, usingAllowlist, tabs)
                }
            }
        }
    }

    private fun requireSoftConnection(test: Boolean): Boolean {
        if (SoftBlocker.isConnected()) return true
        setupPrompt(if (test) SetupAction.SoftTest else SetupAction.Soft, SetupPermission.Accessibility,
            "Connect Soft Lock", "Turn on the Focus Lock accessibility service so it can block your selected apps and sites.") {
            openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        }
        return false
    }

    internal fun openExtension(sessionId: String) {
        extensionSessionId = sessionId
        extensionChoice = SoftExtension.DEFAULT
        sheet = "extend"
    }

    internal fun reviewSoftExtension(extension: SoftExtension, sessionId: String) {
        val session = softStore.read()
        val clock = SessionClock(this)
        sheet = null
        if (sessionId != softStore.sessionId() || !session.active(clock.elapsed)) {
            extensionSessionId = null
            notify("This Soft Lock session has ended.")
            return
        }
        val newEnd = extension.newEnd(session.timer.elapsedEnd)
        fun deadline(at: SessionClock): SoftTiming {
            val currentEnd = at.wall + (session.timer.elapsedEnd - at.elapsed)
            val proposedEnd = at.wall + (newEnd - at.elapsed)
            return softTiming(at, currentEnd, proposedEnd, starting = false)
        }
        val reviewed = deadline(clock)
        prompt = Prompt("Extend Soft Lock?", "", "Add ${extension.label}", timing = reviewed,
            cancel = { sheet = "extend" }) {
            if (deadline(SessionClock(this)) != reviewed) {
                reviewSoftExtension(extension, sessionId)
            } else {
                extensionSessionId = null
                if (!softStore.extend(extension, sessionId, session.timer.elapsedEnd)) {
                    notify("The session ended or changed. Check the current timer.")
                }
            }
        }
    }

    internal fun openRuleTightening(sessionId: String) {
        tighteningSessionId = sessionId
        sheet = "tighten"
    }

    internal fun reviewTightening(sessionId: String, allowlist: Boolean, apps: Set<String> = emptySet(),
                                 sites: Set<String> = emptySet(), labels: Map<String, String> = emptyMap()) {
        val session = softStore.read()
        if (softStore.sessionId() != sessionId || session.allowlist != allowlist ||
            !session.active(SystemClock.elapsedRealtime())) {
            sheet = null
            return notify("This Soft Lock session has ended.")
        }
        val changes = if (allowlist) apps.intersect(session.apps) else apps - session.apps
        val domains = if (allowlist) emptySet() else sites - session.sites
        val names = changes.map { labels[it] ?: it } + domains
        if (names.isEmpty()) return notify("No new restrictions selected.")
        val detail = names.sortedBy { it.lowercase() }.joinToString("\n")
        prompt = Prompt(if (allowlist) "Remove access?" else "Block now?",
            "$detail\n\nApplies now and to future sessions.", if (allowlist) "Remove" else "Block") {
            tightenSoft(sessionId, allowlist, changes, domains)
        }
    }

    private fun tightenSoft(sessionId: String, allowlist: Boolean, apps: Set<String>, sites: Set<String>) {
        if (!softStore.tighten(sessionId, allowlist, apps, sites)) {
            notify("This Soft Lock session has ended.")
            sheet = null
            return
        }
        if (allowlist) allowedApps = softStore.selectedApps(true)
        else {
            blockedApps = softStore.selectedApps(false)
            blockedSites = softStore.blockedSites()
        }
        update()
        sheet = "tighten"
    }

    internal fun hardAction(action: String) {
        val intent = Intent(this, FocusService::class.java).setAction(action)
        if (FocusService.running) startService(intent) else startForegroundService(intent)
    }

    internal fun resumeSoft(sessionId: String) {
        if (!EmergencyBreaks.resume(this, sessionId)) update()
    }

    internal fun offerBreak() {
        val sessionId = softStore.sessionId()
        val b = EmergencyBreaks.current(this)
        val clock = SessionClock(this)
        val now = clock.elapsed
        if (!SoftBlocker.isConnected() || !b.available(now)) {
            notify("No emergency break is available right now.")
            return
        }
        fun conflict(at: SessionClock, breaks: EmergencyBreaks) = hardStore.state(at).nextStart
            ?.start?.takeIf { it < at.wall + breaks.duration(at.elapsed) }
        val nextHard = conflict(clock, b)
        val duration = DurationLabels.remaining(b.duration(now))
        val warning = nextHard?.let {
            "\n" + ClockLabels.deadline(it, clock.wall, use24Hour, "Hard Lock starts") + "."
        }.orEmpty()
        val message = "Pause for up to $duration. ${b.remaining()} left today.$warning"
        prompt = Prompt("Take an emergency break?", message, "Take break") {
            val latest = EmergencyBreaks.current(this)
            val at = SessionClock(this)
            when {
                sessionId != softStore.sessionId() || !latest.available(at.elapsed) ->
                    notify("This break is no longer available.")
                latest.remaining() != b.remaining() || nextHard != conflict(at, latest) ||
                    at.elapsed - now >= Rule.MINUTE -> offerBreak()
                EmergencyBreaks.begin(this, sessionId) -> refreshHard()
                else -> notify("This break is no longer available.")
            }
        }
    }

    internal fun configureBreaks(enabled: Boolean, minutes: Int, limit: Int) {
        if (EmergencyBreaks.configure(this, enabled, minutes, limit)) {
            sheet = "settings"
            update()
        } else notify("Choose 1–60 minutes and 1–20 breaks before starting a lock.")
    }

    private fun requireScheduleChanges(): Boolean {
        if (SoftBlocker.activeTest() == null && !softStore.read().active(SystemClock.elapsedRealtime())) return true
        notify("Schedules can be changed after Soft Lock ends.")
        return false
    }

    internal fun editSchedule(rule: Rule) {
        if (requireScheduleChanges()) schedule = rule
    }

    internal fun openSchedules() {
        sheet = "schedules"
    }

    internal fun repairSchedule() {
        update()
        val current = snapshot ?: return
        fun restore() {
            when {
                !current.secure -> openSettings(Settings.ACTION_SECURITY_SETTINGS)
                !current.admin -> enableAdmin()
                current.hard.active.isNotEmpty() && !current.hardEnforced -> refreshHard()
                Build.VERSION.SDK_INT >= 31 && !current.alarms -> openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, true)
            }
        }
        if (current.hard.active.isEmpty() || current.hardEnforced) restore()
        else prompt = Prompt("Lock your phone now?", "The current schedule will lock your phone as soon as setup is complete.",
            "Continue", confirm = ::restore)
    }

    internal fun startScheduleDraft(repeating: Boolean) {
        if (!requireScheduleChanges()) return
        schedule = Rule().apply {
            from = ZonedDateTime.now().plusHours(1).withSecond(0).withNano(0).toInstant().toEpochMilli()
            to = from + (quickDuration.total ?: DEFAULT_HARD_MINUTES) * Rule.MINUTE
            days = if (repeating) 31 else 0
            startMinute = 22 * 60
            endMinute = 7 * 60
        }
    }

    internal fun dismissSchedule() {
        dismissScheduleReview()
        schedule = null
    }

    internal fun dismissScheduleReview() {
        scheduleForReview = null
    }

    internal fun saveRepeatingSchedule(rule: Rule, days: Int, start: Int, end: Int) {
        if (days == 0) return notify("Choose at least one day.")
        val draft = rule.withRepeatTimes(days, start, end)
        draft.name = rule.name.orEmpty().ifBlank { DEFAULT_REPEAT_NAME }
        applySchedule(draft, review = true)
    }

    internal fun saveOneTimeSchedule(rule: Rule, from: Long, duration: DurationInput) {
        val minutes = duration.total ?: return invalidDuration()
        val draft = rule.copy()
        draft.from = from
        draft.to = from + minutes * Rule.MINUTE
        draft.name = rule.name.orEmpty().ifBlank { "One-time lock" }
        applySchedule(draft, review = true)
    }

    private fun applySchedule(draft: Rule, review: Boolean = false, lockConfirmed: Boolean = false) {
        if (!requireScheduleChanges()) {
            dismissScheduleReview()
            return
        }
        val clock = SessionClock(this)
        if (!draft.repeats() && draft.to <= clock.wall) {
            dismissScheduleReview()
            return notify("Choose a time and duration so the lock ends in the future.")
        }
        if (draft.enabled && !requireHard(SetupAction.Schedule)) {
            scheduleForReview = draft
            return
        }
        val saved = hardStore.rules()
        val original = saved.firstOrNull { it.id == draft.id }
        val editedWindow = review && original != null && !draft.sameScheduleWindow(original)
        if (editedWindow) draft.skippedThrough = 0
        val active = Rule.at(listOf(draft), clock.wall, clock.elapsed, clock.boot, ZoneId.systemDefault()).latestActive()
        val continuous = Rule.continuousSchedule(saved, draft)
        if (continuous.isNotEmpty()) {
            dismissScheduleReview()
            val ranges = continuous.joinToString("\n") {
                "${repeatingDaysLabel(it.days)}  ${timeLabel(it.startMinute)} – ${timeLabel(it.repeatEndMinute())}"
            }
            prompt = Prompt("No unlock time", "These times cover the entire week. Leave a gap before saving.\n\n$ranges",
                "Edit", confirm = { if (schedule == null && requireScheduleChanges()) schedule = draft })
            return
        }
        if (active != null && !lockConfirmed) {
            scheduleForReview = draft
            prompt = Prompt("Lock your phone now?", "Saving this schedule will lock your phone immediately.",
                "Lock now", cancel = ::dismissScheduleReview) {
                applySchedule(draft, review, lockConfirmed = true)
            }
            return
        }
        hardStore.put(draft)
        dismissSchedule()
        refreshHard()
    }

    internal fun toggleSchedule(rule: Rule) {
        applySchedule(rule.copy().apply { enabled = !enabled })
    }

    internal fun scheduleDescription(rule: Rule): String =
        if (rule.repeats()) {
            val next = if (rule.endsNextDay()) " (next day)" else ""
            "${repeatingDaysLabel(rule.days)}\n${timeLabel(rule.startMinute)} – ${timeLabel(rule.repeatEndMinute())}$next"
        } else "${dateLabel(rule.from)}\nEnds ${dateLabel(rule.to)}"

    internal fun deleteSchedule(rule: Rule) {
        if (!requireScheduleChanges()) return
        prompt = Prompt("Delete schedule?", scheduleDescription(rule), "Delete") {
            if (!requireScheduleChanges()) return@Prompt
            hardStore.remove(rule.id)
            dismissSchedule()
            refreshHard()
        }
    }

    private fun invalidDuration() = notify("Choose a duration from 1 minute to ${Rule.MAX_LOCK_MINUTES / 60} hours.")
    internal fun notify(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}

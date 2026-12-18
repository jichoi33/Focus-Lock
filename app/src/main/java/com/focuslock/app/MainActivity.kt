package com.focuslock.app

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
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
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.ZoneId
import java.util.Locale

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
    private var softConnectionDeadline = 0L
    private val updateBoundary = Runnable {
        if (grayscale) grayscale = SoftGrayscale.sync(this)
        update()
        if (setupPermission == SetupPermission.Accessibility) resumeSetup()
    }
    private val blockingChanged = Runnable {
        update()
        if (setupPermission == SetupPermission.Accessibility && SoftBlocker.isConnected()) resumeSetup()
    }
    private val hardChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> update() }
    private val softChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "end_elapsed") update()
    }

    internal var autoCelebration by mutableStateOf(false)
        private set

    internal var grayscale by mutableStateOf(false)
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
    private enum class SetupAction { Hard, HardTest, Soft, SoftTest, Schedule, Grayscale }
    private enum class SetupPermission { ScreenLock, Admin, Alarms, Accessibility, Grayscale }

    private var setupAction: SetupAction? = null
    private var setupPermission: SetupPermission? = null
    private var checkingApps: Job? = null
    internal val statistics: StatisticsViewModel by viewModels()
    internal val appPicker = AppPickerCache()
    internal val softEditor: SoftLockViewModel by viewModels()
    internal val hardEditor: HardLockViewModel by viewModels()
    internal var hardStartReview by mutableStateOf<HardStartReview?>(null)
    internal var prompt by mutableStateOf<Prompt?>(null)
    internal var sheet by mutableStateOf<Sheet?>(null)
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
        hardEditor.restore(savedInstanceState)
        softEditor.restore(savedInstanceState, softStore)
        sheet = Sheet.restore(savedInstanceState?.getString("rule_editor"))
        if (savedInstanceState == null && intent.action == NotificationManager.ACTION_AUTOMATIC_ZEN_RULE) {
            sheet = Sheet.Settings
        }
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
        if (sheet == Sheet.Preview) sheet = null
        if (intent.action == NotificationManager.ACTION_AUTOMATIC_ZEN_RULE) sheet = Sheet.Settings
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
        if (intent.action != LockNotifications.OPEN_SCHEDULE || hardEditor.schedule != null || sheet != null || prompt != null) return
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

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("soft_mode", mode == FocusMode.Soft)
        hardEditor.save(outState)
        softEditor.save(outState, sheet, prompt?.timing != null)
        outState.putString("setup_action", setupAction?.name)
        outState.putString("setup_permission", setupPermission?.name)
        super.onSaveInstanceState(outState)
    }

    private val packagesChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_PACKAGE_REMOVED || !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
                appPicker.clear()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unlocked, filter, Context.RECEIVER_EXPORTED)
        else registerReceiver(unlocked, filter)
        val packages = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(packagesChanged, packages, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(packagesChanged, packages)
    }

    override fun onStop() {
        unregisterReceiver(unlocked)
        unregisterReceiver(packagesChanged)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        appPicker.clear()
        grayscale = SoftGrayscale.sync(this)
        hardStore.observe(hardChanged)
        softStore.observe(softChanged)
        completionStore.observe(completionChanged)
        SoftBlocker.observeConnection(blockingChanged)
        FocusService.enforcementChanged = blockingChanged
        refreshHard()
        refreshSoftNotification()
        if (setupPermission != null) resumeSetup()
        else if (softEditor.pendingSoftTest && mode == FocusMode.Soft && sheet == null && prompt == null) {
            // Rebuild the confirmation after rotation. Never start a test on resume.
            startSoft(test = true)
        }
        else if (prompt == null) {
            hardEditor.scheduleForReview?.let { applySchedule(it, review = true) }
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
        val connection = softConnection(clock.elapsed)
        snapshot = FocusSnapshot(
            rules, windows, hardEndElapsed, FocusService.hardEnforcedUntil > clock.elapsed, keyguard.isKeyguardLocked,
            soft, softStore.sessionId(), keyguard.isDeviceSecure,
            FocusAdmin.enabled(this), AlarmReceiver.canSchedule(this),
            setup, hardVisible && screenVisible, softNotices,
            connection, EmergencyBreaks.read(this, clock, savedSoft)
        )
        handler.removeCallbacks(updateBoundary)
        val hardDelay = if (windows.next == Long.MAX_VALUE) Long.MAX_VALUE else windows.next - clock.wall
        val softDelay = if (soft.active(clock.elapsed)) soft.timer.elapsedEnd - clock.elapsed else Long.MAX_VALUE
        val until = snapshot?.breaks?.until ?: 0L
        val reset = snapshot?.breaks?.nextReset ?: Long.MAX_VALUE
        val reconnectDelay = if (connection == SoftConnection.Connecting) softConnectionDeadline - clock.elapsed else Long.MAX_VALUE
        val nextDelay = minOf(hardDelay, softDelay, reconnectDelay, if (reset != Long.MAX_VALUE) reset - clock.elapsed else Long.MAX_VALUE,
            if (until > clock.elapsed) until - clock.elapsed else Long.MAX_VALUE)
        if (nextDelay != Long.MAX_VALUE) handler.postDelayed(updateBoundary, nextDelay.coerceAtLeast(1L))
    }

    // A selected service does not enforce anything until onServiceConnected.
    // Snapshot refreshes must not keep extending the grace period.
    private fun softConnection(now: Long): SoftConnection {
        if (SoftBlocker.isConnected()) {
            softConnectionDeadline = 0L
            return SoftConnection.Connected
        }
        if (!SoftBlocker.enabled(this)) {
            softConnectionDeadline = 0L
            return SoftConnection.Off
        }
        if (softConnectionDeadline == 0L) softConnectionDeadline = now + SoftBlocker.CONNECTION_GRACE_MS
        return if (now < softConnectionDeadline) SoftConnection.Connecting else SoftConnection.Disconnected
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
        if (!current.softNotifications || !current.soft.active(SystemClock.elapsedRealtime())) return
        if (current.blockingConnected) LockNotifications.showSoft(this, current.soft)
        else SoftBlocker.checkRecovery(this)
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
            if (action == SetupAction.SoftTest) softEditor.pendingSoftTest = false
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
            SetupPermission.Grayscale -> {
                setupPermission = null
                setupAction = null
                finishGrayscaleSetup(action, SoftGrayscale.hasAccess(this))
                return
            }
            SetupPermission.ScreenLock -> current.secure
            SetupPermission.Admin -> current.admin
            SetupPermission.Alarms -> current.alarms
            SetupPermission.Accessibility -> {
                // Android may connect the enabled service shortly after the activity resumes.
                if (current.softConnection == SoftConnection.Connecting) return
                current.blockingConnected
            }
            null -> return
        }
        setupPermission = null
        setupAction = null
        if (!granted) {
            if (action == SetupAction.Schedule) dismissScheduleReview()
            if (action == SetupAction.SoftTest) softEditor.pendingSoftTest = false
            return
        }
        when (action) {
            SetupAction.Grayscale -> Unit
            SetupAction.Hard, SetupAction.HardTest -> startHard(action == SetupAction.HardTest)
            SetupAction.Soft, SetupAction.SoftTest -> startSoft(action == SetupAction.SoftTest)
            SetupAction.Schedule -> hardEditor.scheduleForReview?.let { applySchedule(it, review = true) }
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
        val minutes = if (test) 1 else hardEditor.quickDuration.total ?: return invalidDuration()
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
        softEditor.saveRules(softStore)
        val test = softEditor.pendingSoftTest
        softEditor.pendingSoftTest = false
        sheet = null
        if (test) startSoft(test = true)
    }

    internal fun closeRules() {
        fun discard() {
            softEditor.discardRules(softStore)
            sheet = null
        }
        if (softEditor.hasChanges(softStore)) {
            prompt = Prompt("Discard rule changes?", "Your saved rules will stay the same.", "Discard", confirm = ::discard)
        } else discard()
    }

    private fun startTiming(minutes: Int): SoftTiming {
        val clock = SessionClock(this)
        return softEditor.timing(this, hardStore.rules(), use24Hour, clock, clock.wall, clock.wall + minutes * Rule.MINUTE, starting = true)
    }

    internal fun toggleGrayscale(enable: Boolean) {
        if (enable) offerGrayscale(SetupAction.Grayscale)
        else finishGrayscaleSetup(SetupAction.Grayscale, false)
    }

    private fun offerGrayscale(action: SetupAction) {
        val granted = SoftGrayscale.hasAccess(this)
        val starting = action != SetupAction.Grayscale
        val instructions = if (granted) "" else
            "\n\nAndroid requires Do Not Disturb access. Allow Focus Lock, then come back."
        val galaxy = SoftGrayscale.galaxy
        val explanation = if (galaxy) {
            "Focus Lock requests grayscale and sends start and stop notifications. " +
                "The switch alone may leave the screen in color.\n\n" +
                "Create two routines yourself in Samsung Modes and Routines. " +
                "See Settings → Samsung routine setup in Focus Lock for instructions."
        } else {
            "Ask Android to turn the screen black and white during Soft Lock, including breaks. " +
                "Support varies by phone. Calls and notifications stay unchanged."
        }
        prompt = Prompt(if (galaxy) "Enable grayscale triggers?" else "Grayscale during Soft Lock?",
            explanation + instructions,
            if (granted) "Enable" else "Open settings",
            cancelLabel = if (starting) "Keep color" else "Cancel",
            cancel = { if (starting) finishGrayscaleSetup(action, false) }) {
            if (granted) {
                finishGrayscaleSetup(action, true)
            } else {
                try {
                    SoftGrayscale.openAccessSettings(packageName, ::startActivity)
                    setupAction = action
                    setupPermission = SetupPermission.Grayscale
                } catch (_: ActivityNotFoundException) {
                    notify("Do Not Disturb access settings are unavailable.")
                    finishGrayscaleSetup(action, false)
                } catch (_: SecurityException) {
                    notify("Android blocked access to Do Not Disturb settings.")
                    finishGrayscaleSetup(action, false)
                }
            }
        }
    }

    private fun finishGrayscaleSetup(action: SetupAction, enable: Boolean) {
        grayscale = SoftGrayscale.configure(this, enable)
        if (enable && !grayscale) notify("Grayscale is unavailable. Check your phone’s mode settings.")
        if (action != SetupAction.Grayscale) startSoft(test = action == SetupAction.SoftTest)
    }

    internal fun startSoft(test: Boolean = false) {
        val minutes = if (test) 1 else softEditor.softDuration.total ?: return invalidDuration()
        val usingAllowlist = softEditor.allowlist
        val apps = if (usingAllowlist) softEditor.allowedApps else softEditor.blockedApps
        checkingApps?.cancel()
        softEditor.pendingSoftTest = test
        checkingApps = lifecycleScope.launch {
            val hasApps = apps.isNotEmpty() && withContext(Dispatchers.IO) {
                AppCatalog.hasSelectedApp(applicationContext, apps, usingAllowlist)
            }
            if (sheet != null || prompt != null || mode != FocusMode.Soft || usingAllowlist != softEditor.allowlist ||
                apps != (if (usingAllowlist) softEditor.allowedApps else softEditor.blockedApps) ||
                (!test && minutes != softEditor.softDuration.total) ||
                snapshot?.soft?.active(SystemClock.elapsedRealtime()) == true) {
                softEditor.pendingSoftTest = false
                return@launch
            }
            reviewSoftStart(test, minutes, apps, hasApps)
        }
    }

    private fun reviewSoftStart(test: Boolean, minutes: Int, apps: Set<String>, hasApps: Boolean) {
        if (!softEditor.allowlist && !hasApps && softEditor.blockedSites.isEmpty()) {
            sheet = Sheet.Rules
            notify("Choose apps or websites to block.")
            return
        }
        if (!requireSoftConnection(test)) return
        if (SoftGrayscale.shouldOffer(this)) {
            offerGrayscale(if (test) SetupAction.SoftTest else SetupAction.Soft)
            return
        }
        val usingAllowlist = softEditor.allowlist
        val sites = if (usingAllowlist) emptySet() else softEditor.blockedSites
        val tabs = softEditor.allowBrowserTabs
        val strict = softEditor.strictSites
        val timing = if (test) null else startTiming(minutes)
        val summary = when {
            test && grayscale && SoftGrayscale.galaxy -> "Check your grayscale routines at the start and end. You can end the test early."
            test && grayscale -> "Android will receive a grayscale request. You can end the test early."
            test -> "You can end the test early."
            usingAllowlist && !hasApps -> "Essential apps only"
            usingAllowlist -> "Allowlist"
            else -> "Blocklist"
        } + when {
            !grayscale || test -> ""
            SoftGrayscale.galaxy -> " · Grayscale triggers"
            else -> " · Grayscale requested"
        }
        prompt = Prompt(if (test) "Start 1-minute test?" else "Start Soft Lock?", summary,
            if (test) "Start test" else "Start", timing = timing,
            cancel = { softEditor.pendingSoftTest = false }) {
            if (!requireSoftConnection(test)) return@Prompt
            softEditor.pendingSoftTest = false
            if (SoftBlocker.activeTest() == null &&
                !softStore.read().active(SystemClock.elapsedRealtime())) {
                if (test) {
                    if (SoftBlocker.startTest(apps, sites, strict, usingAllowlist, tabs)) {
                        SoftGrayscale.started(this)
                    }
                } else if (startTiming(minutes) != timing) {
                    startSoft()
                } else {
                    softStore.start(minutes * Rule.MINUTE, apps, sites, strict, usingAllowlist, tabs)
                    SoftGrayscale.started(this)
                }
            }
        }
    }

    internal fun openSoftAccessibility() {
        softConnectionDeadline = 0L
        // Only some Settings apps allow third-party apps to open this specific page.
        val details = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
            .putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(this, SoftBlocker::class.java).flattenToString())
        try {
            startActivity(details)
        } catch (_: ActivityNotFoundException) {
            openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        } catch (_: SecurityException) {
            openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        }
    }

    private fun requireSoftConnection(test: Boolean): Boolean {
        if (SoftBlocker.isConnected()) return true
        val action = if (test) SetupAction.SoftTest else SetupAction.Soft
        val connection = softConnection(SystemClock.elapsedRealtime())
        if (connection == SoftConnection.Connecting) {
            setupAction = action
            setupPermission = SetupPermission.Accessibility
            update()
            return false
        }
        setupPrompt(action, SetupPermission.Accessibility, "Connect Soft Lock",
            "Soft Lock needs accessibility to block apps and websites. " + connection.instructions(),
            "Open accessibility", ::openSoftAccessibility)
        return false
    }

    internal fun openExtension(sessionId: String) {
        softEditor.extensionSessionId = sessionId
        softEditor.extensionChoice = SoftExtension.DEFAULT
        sheet = Sheet.Extend
    }

    internal fun reviewSoftExtension(extension: SoftExtension, sessionId: String) {
        val session = softStore.read()
        val clock = SessionClock(this)
        sheet = null
        if (sessionId != softStore.sessionId() || !session.active(clock.elapsed)) {
            softEditor.extensionSessionId = null
            notify("This Soft Lock session has ended.")
            return
        }
        val newEnd = extension.newEnd(session.timer.elapsedEnd)
        fun deadline(at: SessionClock): SoftTiming {
            val currentEnd = at.wall + (session.timer.elapsedEnd - at.elapsed)
            val proposedEnd = at.wall + (newEnd - at.elapsed)
            return softEditor.timing(this, hardStore.rules(), use24Hour, at, currentEnd, proposedEnd, starting = false)
        }
        val reviewed = deadline(clock)
        prompt = Prompt("Extend Soft Lock?", "", "Add ${extension.label}", timing = reviewed,
            cancel = { sheet = Sheet.Extend }) {
            if (deadline(SessionClock(this)) != reviewed) {
                reviewSoftExtension(extension, sessionId)
            } else {
                softEditor.extensionSessionId = null
                if (!softStore.extend(extension, sessionId, session.timer.elapsedEnd)) {
                    notify("The session ended or changed. Check the current timer.")
                }
            }
        }
    }

    internal fun openRuleTightening(state: FocusSnapshot) {
        softEditor.tighteningSessionId = state.softSessionId
        sheet = if (state.soft.allowlist) Sheet.TightenApps else Sheet.TightenRules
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
        if (allowlist) softEditor.allowedApps = softStore.selectedApps(true)
        else {
            softEditor.blockedApps = softStore.selectedApps(false)
            softEditor.blockedSites = softStore.blockedSites()
        }
        update()
        sheet = null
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
        val reminder = if (b.blockedApps.isEmpty()) "" else "\nYour break blocklist still applies."
        val message = "Pause for up to $duration. ${b.remaining()} left today.$reminder$warning"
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

    internal fun addBreakApps(sessionId: String, additions: Set<String>) {
        if (!EmergencyBreaks.addBlockedApps(this, sessionId, additions)) {
            notify("The Soft Lock session changed. No apps were added.")
        }
        update()
    }

    internal fun configureBreaks(enabled: Boolean, minutes: Int, limit: Int, blockedApps: Set<String>) {
        if (EmergencyBreaks.configure(this, enabled, minutes, limit, blockedApps)) {
            sheet = Sheet.Settings
            update()
        } else notify("Choose 1–60 minutes and 1–20 breaks before starting a lock.")
    }

    private fun softLockActive() =
        SoftBlocker.activeTest() != null || softStore.read().active(SystemClock.elapsedRealtime())

    private fun requireScheduleChanges(): Boolean {
        if (!softLockActive()) return true
        notify("During Soft Lock you can only turn on existing schedules.")
        return false
    }

    internal fun editSchedule(rule: Rule) {
        if (requireScheduleChanges()) hardEditor.schedule = rule
    }

    internal fun openSchedules() {
        sheet = Sheet.Schedules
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
        hardEditor.beginSchedule(repeating)
    }

    internal fun dismissSchedule() {
        dismissScheduleReview()
        hardEditor.schedule = null
    }

    internal fun dismissScheduleReview() {
        hardEditor.scheduleForReview = null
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

    private data class ScheduleReview(val start: Long, val unlock: Long, val immediate: Boolean,
                                      val restricted: Boolean, val zone: ZoneId)

    private fun applySchedule(request: Rule, review: Boolean = false, approved: ScheduleReview? = null) {
        val saved = hardStore.rules()
        val original = saved.firstOrNull { it.id == request.id }
        // Recheck after setup or confirmation. Only the enabled flag may change.
        val restricted = softLockActive()
        val draft = if (!restricted) request else {
            if (original == null || original.quick() || original.enabled || !request.enabled ||
                !original.sameScheduleWindow(request) || original.name != request.name) {
                dismissScheduleReview()
                return notify("During Soft Lock you can only turn on existing schedules.")
            }
            original.copy().apply { enabled = true }
        }
        val clock = SessionClock(this)
        if (!draft.repeats() && draft.to <= clock.wall) {
            dismissScheduleReview()
            return notify("Choose a time and duration so the lock ends in the future.")
        }
        if (draft.enabled && !requireHard(SetupAction.Schedule)) {
            hardEditor.scheduleForReview = draft
            return
        }
        val editedWindow = review && original != null && !draft.sameScheduleWindow(original)
        if (editedWindow) draft.skippedThrough = 0
        val continuous = Rule.continuousSchedule(saved, draft)
        if (continuous.isNotEmpty()) {
            dismissScheduleReview()
            val ranges = continuous.joinToString("\n") {
                "${repeatingDaysLabel(it.days)}  ${timeLabel(it.startMinute)} – ${timeLabel(it.repeatEndMinute())}"
            }
            prompt = Prompt("No unlock time", "These times cover the entire week. Leave a gap before saving.\n\n$ranges",
                if (restricted) "OK" else "Edit", confirm = {
                    if (!restricted && hardEditor.schedule == null && requireScheduleChanges()) hardEditor.schedule = draft
                })
            return
        }
        val zone = ZoneId.systemDefault()
        val windows = Rule.at(listOf(draft), clock.wall, clock.elapsed, clock.boot, zone)
        val active = windows.latestActive()
        val enabling = draft.enabled && original?.enabled == false
        if (active != null || enabling || approved != null) {
            val occurrence = active ?: windows.nextStart
            if (occurrence == null) {
                dismissScheduleReview()
                return notify("No upcoming start. Check the schedule.")
            }
            // Evaluate the proposed schedule together with every adjoining lock.
            val proposed = saved.filterNot { it.id == draft.id } + draft
            val unlock = Rule.finalRelease(proposed, occurrence, clock.wall, clock.elapsed, clock.boot, zone)
            val plan = ScheduleReview(occurrence.start, unlock, active != null, restricted, zone)
            if (approved != plan) {
                hardEditor.scheduleForReview = draft
                val message = buildString {
                    if (plan.immediate) append("Your phone will lock immediately.")
                    else append(ClockLabels.deadline(plan.start, clock.wall, use24Hour, "Starts"))
                    append("\n")
                    if (unlock == 0L) append("No upcoming phone unlock found.")
                    else append(ClockLabels.deadline(unlock, clock.wall, use24Hour, "Phone unlocks"))
                    if (restricted) append("\n\nYou can’t turn this schedule off until Soft Lock ends.")
                }
                prompt = Prompt(if (plan.immediate) "Lock your phone now?" else "Enable schedule?",
                    message, if (plan.immediate) "Lock now" else "Enable", cancel = ::dismissScheduleReview) {
                    applySchedule(draft, review, approved = plan)
                }
                return
            }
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

package com.focuslock.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import com.focuslock.app.BrowserWindows.Address;
import java.util.List;
import java.util.Set;

public final class SoftBlocker extends AccessibilityService {
    private static final long GOOGLE_TRANSITION_NOTICE_MS = 1800L;
    private static final long IDLE_CHECK_MS = 1000;
    static final long CONNECTION_GRACE_MS = 2500L;
    private static final long NAVIGATION_SETTLE_MS = 250;
    // The service and activity access this state on the main thread.
    private static SoftBlocker connected;
    private static Runnable connectionListener;
    private static final Handler statusHandler = new Handler(Looper.getMainLooper());
    private static TestTrace trace;
    private static final Runnable clearTrace = () -> trace = null;
    private static Runnable recovery;

    static String testReport() {
        if (trace != null && trace.expired(SystemClock.elapsedRealtime())) clearTestReport();
        return trace == null ? null : trace.report();
    }

    static void clearTestReport() {
        statusHandler.removeCallbacks(clearTrace);
        trace = null;
    }

    private static void beginTrace(boolean live) {
        clearTestReport();
        trace = new TestTrace(SystemClock.elapsedRealtime(), live);
        statusHandler.postDelayed(clearTrace, 11 * Rule.MINUTE);
    }

    static boolean startLiveDiagnostics(String expectedSession) {
        SoftBlocker service = connected;
        long now = SystemClock.elapsedRealtime();
        if (service == null || service.session == null || service.session.test
                || !service.session.active(now) || service.breakUntil > now
                || !expectedSession.equals(service.sessionKey)) return false;
        // Observe existing decisions only. Never start a test or change the current lock.
        beginTrace(true);
        return true;
    }

    static boolean liveReport() {
        return trace != null && trace.live;
    }

    static int liveSecondsLeft() {
        if (!liveReport() || connected == null || connected.session == null) return 0;
        long now = SystemClock.elapsedRealtime();
        long remaining = connected.session.timer.elapsedEnd - now;
        return remaining <= 0 ? 0 : (int) Math.min(trace.secondsLeft(now), (remaining + 999) / 1000);
    }

    static void stopLiveDiagnostics() {
        if (liveReport()) trace.stop();
    }

    static void checkRecovery(Context context) {
        if (recovery != null) statusHandler.removeCallbacks(recovery);
        Context app = context.getApplicationContext();
        recovery = () -> {
            recovery = null;
            if (connected != null) return;
            SoftStore.Session saved = new SoftStore(app).read();
            long remaining = saved.timer.elapsedEnd - SystemClock.elapsedRealtime();
            if (remaining > 0) LockNotifications.showSoftRecovery(app, remaining);
        };
        // Give Android time to rebind after an update. A switch that is off
        // cannot recover on its own, so report the interruption before unbind returns.
        if (enabled(app)) statusHandler.postDelayed(recovery, CONNECTION_GRACE_MS);
        else recovery.run();
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable update = this::checkWindow;
    // A single preferences transaction may change the deadline and both sets.
    private final Runnable reloadSession = this::reload;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed = (prefs, key) -> {
        if ("end_elapsed".equals(key) || "end".equals(key) || "apps".equals(key) || "sites".equals(key)) {
            handler.removeCallbacks(reloadSession);
            handler.post(reloadSession);
        }
    };
    private SoftStore store;
    private FocusHistory history;
    private SessionCompletion completion;
    private String sessionKey;
    private SoftStore.Session session;
    private boolean awaitingSoftExpiry;
    private SoftStore.Session test;
    private Set<String> essentials;
    private Set<String> launchers;
    private KeyguardManager keyguard;
    private WindowManager windows;
    private BlockCover cover;
    private int coveredWindowId = -1;
    private final BrowserWindows browserWindows = new BrowserWindows();
    private final BrowserNavigation navigation = new BrowserNavigation();
    private final CoverRelease release = new CoverRelease();
    private final AppReturn appReturn = new AppReturn();
    private final BlockRules.GeminiWindows geminiWindows = new BlockRules.GeminiWindows();
    private final GeminiWindowInspector gemini = new GeminiWindowInspector(this, geminiWindows);
    private long breakUntil;
    private long breakReset;
    private long noticeMidnight;

    static void refreshHardStatus() {
        if (connected != null && connected.session != null && connected.session.active(SystemClock.elapsedRealtime())) {
            connected.updateNotice();
        }
    }

    static void refreshDeadlineNotice() {
        if (connected != null) {
            connected.refreshBreakStatus();
            connected.handler.removeCallbacks(connected.update);
            connected.checkWindow();
        }
    }

    static void refreshBreak() {
        if (connected != null) connected.reload();
        reportChange();
    }

    private long navigationUntil;
    private boolean queued;

    // Android's enabled-service list can omit a selected service while it is
    // unbound after an update or process death. Read only our own switch state.
    static boolean enabled(Context context) {
        ComponentName expected = new ComponentName(context, SoftBlocker.class);
        try {
            String selected = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (selected != null) {
                for (String id : selected.split(":")) {
                    if (expected.equals(ComponentName.unflattenFromString(id))) return true;
                }
                return false;
            }
        } catch (SecurityException unavailable) {
            // Some devices only expose the AccessibilityManager list.
        }
        AccessibilityManager manager = context.getSystemService(AccessibilityManager.class);
        for (AccessibilityServiceInfo service :
                manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            String id = service.getId();
            if (id != null && expected.equals(ComponentName.unflattenFromString(id))) return true;
        }
        return false;
    }

    static boolean isConnected() {
        return connected != null;
    }

    static void observeConnection(Runnable listener) {
        connectionListener = listener;
    }

    static void unobserveConnection(Runnable listener) {
        if (connectionListener == listener) connectionListener = null;
    }

    static SoftStore.Session activeTest() {
        if (connected == null || connected.test == null) return null;
        return connected.test.active(SystemClock.elapsedRealtime()) ? connected.test : null;
    }

    static boolean startTest(Set<String> apps, Set<String> sites, boolean strict,
                             boolean allowlist, boolean allowBrowserTabs, boolean diagnostics) {
        SoftBlocker service = connected;
        if (service == null || service.session.active(SystemClock.elapsedRealtime())) return false;
        if (diagnostics) beginTrace(false);
        else clearTestReport();
        service.geminiWindows.clear();
        service.test = new SoftStore.Session(new SessionClock(service).start(Rule.MINUTE),
                apps, sites, strict, allowlist, allowBrowserTabs, true);
        service.reload();
        reportChange();
        return true;
    }

    static void endTest() {
        if (connected == null || connected.test == null) return;
        connected.test = null;
        connected.geminiWindows.clear();
        connected.reload();
        reportChange();
    }

    private static void reportChange() {
        if (connectionListener != null) connectionListener.run();
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        BlockBackdrop.prepare(this);
        keyguard = getSystemService(KeyguardManager.class);
        windows = getSystemService(WindowManager.class);
        if (store == null) {
            store = new SoftStore(this);
            history = new FocusHistory(this, true);
            completion = new SessionCompletion(this);
            store.observe(changed);
        }
        connected = this;
        if (recovery != null) statusHandler.removeCallbacks(recovery);
        recovery = null;
        reload();
        reportChange();
    }

    private void reload() {
        handler.removeCallbacks(reloadSession);
        store.checkCompletion(new SessionClock(this), completion);
        if (test != null && !test.active(SystemClock.elapsedRealtime())) test = null;
        session = test == null ? store.read() : test;
        awaitingSoftExpiry = !session.test && session.active(SystemClock.elapsedRealtime());
        String currentSession = store.sessionId();
        if (!currentSession.equals(sessionKey) || !awaitingSoftExpiry) stopLiveDiagnostics();
        if (!currentSession.equals(sessionKey) || !geminiSelected()) geminiWindows.clear();
        sessionKey = currentSession;
        if (!session.active(SystemClock.elapsedRealtime())) {
            handler.removeCallbacks(update);
            queued = false;
            updateNotice();
            checkWindow();
            return;
        }
        essentials = AppCatalog.automatic(this, session.allowlist);
        if (geminiSelected()) {
            launchers = AppCatalog.homeApps(getPackageManager());
            gemini.readGoogleEntryActivities();
        }
        boolean inspectBrowsers = session.allowlist ? session.allowBrowserTabs : !session.sites.isEmpty();
        browserWindows.reset(inspectBrowsers ? AppCatalog.browsers(this, session.allowlist) : java.util.Collections.emptySet());
        navigation.reset();
        EmergencyBreaks breaks = EmergencyBreaks.current(this);
        breakUntil = breaks.until;
        breakReset = breaks.nextReset;
        updateNotice();
        handler.removeCallbacks(update);
        queued = false;
        release.reset();
        checkWindow();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (session == null) return;
        long now = SystemClock.elapsedRealtime();
        if (!session.active(now)) {
            hideCover();
            return;
        }
        CharSequence source = event.getPackageName();
        int type = event.getEventType();
        if (geminiSelected()) {
            if (android.os.Build.VERSION.SDK_INT >= 28 && type == AccessibilityEvent.TYPE_WINDOWS_CHANGED
                    && (event.getWindowChanges() & AccessibilityEvent.WINDOWS_CHANGE_REMOVED) != 0) {
                geminiWindows.forget(event.getWindowId(), event.getEventTime());
            } else if (source != null && type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                if (BlockRules.GOOGLE.contentEquals(source)) gemini.recordGoogleActivity(event);
                else if (launchers.contains(source.toString())) geminiWindows.leaveGemini();
            } else if (source != null && type == AccessibilityEvent.TYPE_VIEW_CLICKED
                    && (BlockRules.GOOGLE.contentEquals(source) || BlockRules.GEMINI.contentEquals(source))) {
                geminiWindows.clicked(event.getWindowId(), event.getEventTime());
            }
        }
        // A custom tab can hide its toolbar on scroll. Its activity still owns the same window.
        if (session.allowlist && session.allowBrowserTabs && source != null
                && type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            browserWindows.onActivity(event, source.toString());
        }
        if (queued) return;
        if (type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && (source == null || getPackageName().contentEquals(source))) return;
        handler.removeCallbacks(update);
        queued = true;
        handler.postDelayed(update, 30);
    }

    private void refreshBreakStatus() {
        EmergencyBreaks breaks = EmergencyBreaks.current(this);
        breakUntil = breaks.until;
        breakReset = breaks.nextReset;
        updateNotice();
        reportChange();
    }

    private void updateNotice() {
        noticeMidnight = ClockLabels.nextMidnight(System.currentTimeMillis());
        LockNotifications.showSoft(this, session, breakUntil);
    }

    private void checkWindow() {
        queued = false;
        long now = SystemClock.elapsedRealtime();
        if (session == null) return;
        boolean softActive = session.active(now);
        if (!softActive && !session.test && session.timer.elapsedEnd > 0) {
            SessionClock clock = new SessionClock(this);
            store.checkCompletion(clock, completion);
            if (awaitingSoftExpiry) {
                awaitingSoftExpiry = false;
                SessionUninstallPolicy.reconcile(this, new FocusStore(this).state(clock), session, clock);
            }
        }
        if (softActive && ((breakUntil > 0 && breakUntil <= now)
                || now >= breakReset || System.currentTimeMillis() >= noticeMidnight)) {
            refreshBreakStatus();
        }
        boolean paused = !session.test && breakUntil > now;
        boolean realSession = softActive && !session.test;
        history.sample(now, realSession ? session.timer.elapsedEnd : 0,
                realSession ? java.util.Collections.singletonMap(sessionKey, session.timer.elapsedEnd) : java.util.Collections.emptyMap(),
                paused ? breakUntil : 0);
        if (!softActive) {
            stopLiveDiagnostics();
            geminiWindows.clear();
            hideCover();
            return;
        }

        long delay = IDLE_CHECK_MS;
        if (paused || keyguard.isKeyguardLocked()) {
            if (paused) geminiWindows.leaveGemini();
            else geminiWindows.screenLocked();
            hideCover();
        }
        else if (navigationUntil > now) delay = navigationUntil - now;
        else delay = checkForeground(now);
        if (paused) delay = Math.min(delay, breakUntil - now);
        if (softActive) delay = Math.min(delay, Math.min(session.timer.elapsedEnd, breakReset) - now);
        handler.postDelayed(update, Math.max(1, delay));
    }

    private long checkForeground(long now) {
        AccessibilityNodeInfo root = foregroundRoot();
        if (root == null) {
            navigation.reset();
            return recheckUnknownCover(now);
        }
        try {
            CharSequence packageName = root.getPackageName();
            if (packageName == null || packageName.length() == 0) {
                navigation.reset();
                return recheckUnknownCover(now);
            }
            String id = packageName.toString();
            int windowId = root.getWindowId();
            browserWindows.observe(windowId, id);
            String title = null;
            String reason = "";
            boolean site = false;
            boolean geminiEnabled = geminiSelected();
            boolean geminiApp = BlockRules.GEMINI.equals(id);
            boolean googleHost = BlockRules.GOOGLE.equals(id) && geminiEnabled;
            boolean geminiSurface = googleHost && gemini.allowedGeminiSurface(root);
            if (geminiEnabled) {
                // The Google activity event can arrive after the window first becomes visible.
                if (!googleHost || geminiSurface || geminiWindows.recognized(windowId)) {
                    geminiWindows.observeForeground(windowId, geminiSurface || geminiApp, geminiApp);
                }
            }
            if (BlockRules.appBlocked(id, session.allowlist, session.apps, essentials)
                    && !geminiSurface
                    && !(!googleHost && session.allowlist && session.allowBrowserTabs && browserWindows.browser(id) && browserWindows.customTab(root, id))) {
                title = appBlockTitle(id);
            } else if (!session.allowlist && !session.sites.isEmpty() && browserWindows.browser(id)) {
                site = true;
                Address address = browserWindows.browserAddress(root, id);
                boolean alreadyCovered = cover != null && windowId == coveredWindowId
                        && cover.website;
                if (address == Address.EDITING) {
                    // Text typed in the address bar is neither a page nor a strict-mode failure.
                    navigation.reset();
                } else if (address == Address.UNKNOWN) {
                    if (BlockRules.blockUnreadableBrowser(id, session.blockUnverifiable)) {
                        long wait = navigation.unreadableDelay(id, windowId, now);
                        if (wait > 0 && !alreadyCovered) return Math.min(wait, IDLE_CHECK_MS);
                        title = "Browser blocked";
                        reason = "Address bar unavailable.";
                    } else {
                        navigation.reset();
                        if (alreadyCovered) return recheckUnknownCover(now);
                    }
                } else if (!address.domain.isEmpty() && BlockRules.matches(address.domain, session.sites)) {
                    long wait = navigation.blockedHostDelay(id, windowId, address.domain, now);
                    if (!alreadyCovered && wait > 0) return wait;
                    title = address.domain + " blocked";
                } else {
                    navigation.reset();
                }
            } else {
                navigation.reset();
            }
            if (title != null) {
                // Keep a test cover available long enough to use its End test action.
                boolean autoReturn = !session.test;
                if (!autoReturn) appReturn.reset();
                long remaining = Long.MAX_VALUE;
                if (autoReturn) {
                    // Cover unrecognized Google windows right away, then wait for the activity event
                    // before sending the user away from a possible Gemini transition.
                    remaining = appReturn.remaining(id, windowId, now,
                            googleHost && !geminiWindows.recognized(windowId)
                                    ? GOOGLE_TRANSITION_NOTICE_MS : AppReturn.NOTICE_MS);
                }
                boolean waiting = googleHost && !geminiWindows.recognized(windowId)
                        && remaining > 0 && remaining != Long.MAX_VALUE;
                traceDecision(now, id, windowId, googleHost, site,
                        waiting ? TestTrace.Decision.WAITING : TestTrace.Decision.BLOCKED);
                showCover(windowId, title, reason, site, session.timer.elapsedEnd, now);
                if (cover != null && !site) {
                    cover.appPackage = id;
                    cover.appTitle = title;
                }
                if (cover != null && remaining != Long.MAX_VALUE) {
                    if (remaining > 0) return Math.min(remaining, IDLE_CHECK_MS);
                    long current = SystemClock.elapsedRealtime();
                    if (!session.active(current)
                            || keyguard.isKeyguardLocked()) return 1L;
                    if (returnHome(windowId)) {
                        navigationUntil = current + NAVIGATION_SETTLE_MS;
                        return NAVIGATION_SETTLE_MS;
                    }
                }
            } else {
                traceDecision(now, id, windowId, googleHost, site, TestTrace.Decision.ALLOWED);
                if (cover != null && !release.confirmed(windowId, now)) return CoverRelease.CONFIRM_MS;
                hideCover();
            }
            return IDLE_CHECK_MS;
        } finally {
            root.recycle();
        }
    }

    private void traceDecision(long now, String id, int window, boolean googleHost, boolean site,
                               TestTrace.Decision decision) {
        if (trace == null || trace.live == session.test || trace.secondsLeft(now) == 0
                || id.equals(getPackageName())) return;
        // Only fixed categories and window numbers. The cover title can contain a domain.
        String category = googleHost ? geminiWindows.describe(window)
                : BlockRules.GEMINI.equals(id) ? "Gemini"
                : essentials.contains(id) ? "System tool"
                : site ? (decision == TestTrace.Decision.ALLOWED ? "Browser" : "Website rule")
                : browserWindows.ownsTab(window) ? "In-app browser"
                : session.allowlist ? "Allowlist" : "Blocklist";
        trace.add(now, id, window, decision, category);
    }

    private boolean geminiSelected() {
        return session.allowlist && session.apps.contains(BlockRules.GEMINI)
                && !session.apps.contains(BlockRules.GOOGLE);
    }

    private long recheckUnknownCover(long now) {
        if (cover == null) return IDLE_CHECK_MS;
        // A full-screen overlay can prevent Android from exposing the app below it.
        // Give transitions time to settle, then detach it and query the foreground again.
        if (release.shouldRecheckWithoutCover(now)) detachCover();
        return CoverRelease.CONFIRM_MS;
    }

    private AccessibilityNodeInfo foregroundRoot() {
        List<AccessibilityWindowInfo> visible = getWindows();
        try {
            AccessibilityWindowInfo focused = null;
            AccessibilityWindowInfo active = null;
            AccessibilityWindowInfo covered = null;
            AccessibilityWindowInfo top = null;
            for (AccessibilityWindowInfo window : visible) {
                if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                if (top == null) top = window;
                if (focused == null && window.isFocused()) focused = window;
                if (active == null && window.isActive()) active = window;
                if (window.getId() == coveredWindowId) covered = window;
            }
            if (focused != null && focused != covered) {
                AccessibilityNodeInfo root = focused.getRoot();
                if (root != null) return root;
            }
            if (active != null && active != covered && active != focused) {
                AccessibilityNodeInfo root = active.getRoot();
                if (root != null) return root;
            }
            // The cover can leave the old app with stale focus flags. A newly
            // visible app above it takes precedence if it covers the old app.
            if (cover != null && top != null && top != covered
                    && (covered == null || obscures(top, covered))) {
                return top.getRoot();
            }
            if (covered != null) return covered.getRoot();
        } finally {
            for (AccessibilityWindowInfo window : visible) window.recycle();
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return null;
        AccessibilityWindowInfo window = root.getWindow();
        boolean application = window != null && window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION;
        if (window != null) window.recycle();
        if (application) return root;
        root.recycle();
        return null;
    }

    static boolean obscures(AccessibilityWindowInfo upper, AccessibilityWindowInfo lower) {
        Rect intersection = new Rect();
        Rect original = new Rect();
        upper.getBoundsInScreen(intersection);
        lower.getBoundsInScreen(original);
        if (!intersection.intersect(original)) return false;
        long overlap = (long) intersection.width() * intersection.height();
        long area = (long) original.width() * original.height();
        return overlap * 10 >= area * 9;
    }

    private String appBlockTitle(String packageName) {
        if (cover != null && packageName.equals(cover.appPackage)) return cover.appTitle;
        String title;
        try {
            PackageManager packages = getPackageManager();
            String label = packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0)).toString().trim();
            title = label.isEmpty() ? "App blocked" : label + " blocked";
        } catch (PackageManager.NameNotFoundException unavailable) {
            title = "App blocked";
        }
        return title;
    }

    private void showCover(int windowId, String title, String reason, boolean site, long end, long now) {
        release.reset();
        boolean testing = session.test && session.active(now);
        long wallNow = System.currentTimeMillis();
        long remaining = Math.max(0, end - SystemClock.elapsedRealtime());
        String until = site && testing ? ClockLabels.deadline(wallNow + remaining, wallNow, ClockLabels.is24Hour(this), "Available") : "";
        if (cover != null) {
            coveredWindowId = windowId;
            cover.updateMessage(title, reason, until, site, testing);
            return;
        }
        BlockCover layout = new BlockCover(this,
                () -> scheduleCoverCheck(returnHome(coveredWindowId) ? NAVIGATION_SETTLE_MS : 0),
                SoftBlocker::endTest);
        layout.updateMessage(title, reason, until, site, testing);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.OPAQUE);
        params.setTitle("Focus Lock");
        try {
            windows.addView(layout, params);
            cover = layout;
            coveredWindowId = windowId;
            layout.requestFocus();
        } catch (WindowManager.BadTokenException unavailable) {
            returnHome(windowId);
        }
    }

    private boolean returnHome(int windowId) {
        if (liveReport()) {
            trace.add(SystemClock.elapsedRealtime(), "", windowId, TestTrace.Decision.HOME, "Soft Lock");
        }
        appReturn.markAttempted(SystemClock.elapsedRealtime());
        if (!performGlobalAction(GLOBAL_ACTION_HOME)) {
            try {
                startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (ActivityNotFoundException | SecurityException unavailable) {
                return false;
            }
        }
        geminiWindows.leaveGemini();
        detachCover();
        return true;
    }

    private void scheduleCoverCheck(long delay) {
        navigationUntil = SystemClock.elapsedRealtime() + delay;
        handler.removeCallbacks(update);
        queued = true;
        handler.postDelayed(update, delay);
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (cover != null) cover.updateAppearance(configuration);
    }

    private void hideCover() {
        appReturn.reset();
        navigationUntil = 0L;
        detachCover();
    }

    private void detachCover() {
        release.reset();
        BlockCover visible = cover;
        cover = null;
        coveredWindowId = -1;
        if (visible != null) windows.removeViewImmediate(visible);
    }

    @Override public void onInterrupt() {
        hideCover();
    }

    @Override public void onDestroy() {
        disconnect();
        super.onDestroy();
    }

    @Override public boolean onUnbind(Intent intent) {
        disconnect();
        return super.onUnbind(intent);
    }

    private void disconnect() {
        handler.removeCallbacksAndMessages(null);
        if (history != null) history.stop();
        if (store != null) {
            store.unobserve(changed);
            store = null;
        }
        session = null;
        test = null;
        if (connected != this) return;
        stopLiveDiagnostics();
        connected = null;
        LockNotifications.hideSoft(this);
        checkRecovery(this);
        hideCover();
        reportChange();
    }
}

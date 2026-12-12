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
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class SoftBlocker extends AccessibilityService {
    private static final Set<String> CHROMIUM = new HashSet<>(Arrays.asList(
            "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
            "com.brave.browser", "com.brave.browser_beta", "com.microsoft.emmx", "org.chromium.chrome"));
    private static final Set<String> FIREFOX = new HashSet<>(Arrays.asList(
            "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.fennec_fdroid"));
    private static final Set<String> LOCAL_PAGES = new HashSet<>(Arrays.asList(
            "about:blank", "about:newtab", "about:home", "chrome://newtab", "chrome://newtab/",
            "chrome-native://newtab", "chrome-native://newtab/", "edge://newtab", "edge://newtab/"));
    private static final int FIREFOX_SCAN_LIMIT = 96;
    private static final long GOOGLE_TRANSITION_NOTICE_MS = 1800L;
    private static final long IDLE_CHECK_MS = 1000;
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
        statusHandler.postDelayed(recovery, 2500);
    }

    private static final class Address {
        static final Address UNKNOWN = new Address("");
        static final Address EDITING = new Address("");
        static final Address LOCAL = new Address("");
        final String domain;

        Address(String domain) {
            this.domain = domain;
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable update = this::checkWindow;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed = (prefs, key) -> {
        if ("end_elapsed".equals(key) || "end".equals(key) || "apps".equals(key) || "sites".equals(key)) reload();
    };
    private SoftStore store;
    private FocusHistory history;
    private SessionCompletion completion;
    private String sessionKey;
    private SoftStore.Session session;
    private boolean awaitingSoftExpiry;
    private SoftStore.Session test;
    private Set<String> detectedBrowsers;
    private Set<String> essentials;
    private Set<String> launchers;
    private final Set<String> googleEntryActivities = new HashSet<>();
    private KeyguardManager keyguard;
    private WindowManager windows;
    private BlockCover cover;
    private String customTabPackage = "";
    private int customTabWindow = -1;
    private int coveredWindowId = -1;
    private final BrowserNavigation navigation = new BrowserNavigation();
    private final CoverRelease release = new CoverRelease();
    private final AppReturn appReturn = new AppReturn();
    private final BlockRules.GeminiWindows geminiWindows = new BlockRules.GeminiWindows();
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

    static boolean enabled(Context context) {
        AccessibilityManager manager = context.getSystemService(AccessibilityManager.class);
        ComponentName expected = new ComponentName(context, SoftBlocker.class);
        for (AccessibilityServiceInfo service :
                manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            if (expected.equals(ComponentName.unflattenFromString(service.getId()))) return true;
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
        store.checkCompletion(new SessionClock(this), completion);
        if (test != null && !test.active(SystemClock.elapsedRealtime())) test = null;
        session = test == null ? store.read() : test;
        awaitingSoftExpiry = !session.test && session.active(SystemClock.elapsedRealtime());
        String currentSession = store.sessionId();
        if (!currentSession.equals(sessionKey) || !awaitingSoftExpiry) stopLiveDiagnostics();
        if (!currentSession.equals(sessionKey) || !geminiSelected()) geminiWindows.clear();
        sessionKey = currentSession;
        essentials = AppCatalog.automatic(this, session.allowlist);
        if (geminiSelected()) {
            launchers = AppCatalog.homeApps(getPackageManager());
            readGoogleEntryActivities();
        }
        boolean inspectBrowsers = session.allowlist ? session.allowBrowserTabs : !session.sites.isEmpty();
        detectedBrowsers = inspectBrowsers ? AppCatalog.browsers(this, session.allowlist) : java.util.Collections.emptySet();
        customTabWindow = -1;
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
                if (BlockRules.GOOGLE.contentEquals(source)) recordGoogleActivity(event);
                else if (launchers.contains(source.toString())) geminiWindows.leaveGemini();
            } else if (source != null && type == AccessibilityEvent.TYPE_VIEW_CLICKED
                    && (BlockRules.GOOGLE.contentEquals(source) || BlockRules.GEMINI.contentEquals(source))) {
                geminiWindows.clicked(event.getWindowId(), event.getEventTime());
            }
        }
        // A custom tab can hide its toolbar on scroll. Its activity still owns the same window.
        if (session.allowlist && session.allowBrowserTabs && source != null
                && type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            String owner = source.toString();
            String activity = String.valueOf(event.getClassName());
            if (browser(owner) && activity.endsWith("Activity")) {
                customTabWindow = BlockRules.customTabActivity(activity) ? event.getWindowId() : -1;
                customTabPackage = owner;
            }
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
            if (windowId != customTabWindow || !id.equals(customTabPackage)) customTabWindow = -1;
            String title = null;
            String reason = "";
            boolean site = false;
            boolean geminiEnabled = geminiSelected();
            boolean geminiApp = BlockRules.GEMINI.equals(id);
            boolean googleHost = BlockRules.GOOGLE.equals(id) && geminiEnabled;
            boolean geminiSurface = googleHost && allowedGeminiSurface(root);
            if (geminiEnabled) {
                // The Google activity event can arrive after the window first becomes visible.
                if (!googleHost || geminiSurface || geminiWindows.recognized(windowId)) {
                    geminiWindows.observeForeground(windowId, geminiSurface || geminiApp, geminiApp);
                }
            }
            if (BlockRules.appBlocked(id, session.allowlist, session.apps, essentials)
                    && !geminiSurface
                    && !(!googleHost && session.allowlist && session.allowBrowserTabs && browser(id) && customTab(root, id))) {
                title = appBlockTitle(id);
            } else if (!session.allowlist && !session.sites.isEmpty() && browser(id)) {
                site = true;
                Address address = browserAddress(root, id);
                boolean alreadyCovered = cover != null && windowId == coveredWindowId
                        && cover.website;
                if (address == Address.EDITING) {
                    // Text typed in the address bar is neither a page nor a strict-mode failure.
                    navigation.reset();
                } else if (address == Address.UNKNOWN) {
                    if (BlockRules.blockUnreadableBrowser(id, session.blockUnverifiable)) {
                        long wait = navigation.unreadableDelay(id, windowId, now);
                        if (wait > 0 && !alreadyCovered) return Math.min(wait, IDLE_CHECK_MS);
                        title = "Browser is blocked";
                        reason = "Focus Lock cannot read this browser's address bar.";
                    } else {
                        navigation.reset();
                        if (alreadyCovered) return recheckUnknownCover(now);
                    }
                } else if (!address.domain.isEmpty() && BlockRules.matches(address.domain, session.sites)) {
                    long wait = navigation.blockedHostDelay(id, windowId, address.domain, now);
                    if (!alreadyCovered && wait > 0) return wait;
                    title = address.domain + " is blocked";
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
                : customTabWindow == window ? "In-app browser"
                : session.allowlist ? "Allowlist" : "Blocklist";
        trace.add(now, id, window, decision, category);
    }

    private boolean geminiSelected() {
        return session.allowlist && session.apps.contains(BlockRules.GEMINI)
                && !session.apps.contains(BlockRules.GOOGLE);
    }

    private void readGoogleEntryActivities() {
        googleEntryActivities.clear();
        Intent app = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(BlockRules.GOOGLE);
        for (ResolveInfo entry : getPackageManager().queryIntentActivities(app, 0)) {
            googleEntryActivities.add(entry.activityInfo.name);
            if (entry.activityInfo.targetActivity != null) googleEntryActivities.add(entry.activityInfo.targetActivity);
        }
        googleEntryActivities.add(BlockRules.GOOGLE + ".SearchActivity");
    }

    private void recordGoogleActivity(AccessibilityEvent event) {
        CharSequence name = event.getClassName();
        if (name == null) return;
        String activity = name.toString();
        if (BlockRules.GeminiWindows.geminiActivity(activity)) {
            geminiWindows.recordActivity(event.getWindowId(), activity, false, event.getEventTime());
            return;
        }
        if (googleEntryActivities.contains(activity)) {
            geminiWindows.recordActivity(event.getWindowId(), activity, true, event.getEventTime());
            return;
        }
        if (BlockRules.GeminiWindows.menuClass(activity)) {
            // On unlock a profile event can precede the Gemini base. Leave it unverified
            // until we can inspect its actual parent instead of classifying it as Search.
            geminiWindows.recordMenu(event.getWindowId(), activity, event.getEventTime());
            return;
        }
        if (activity.startsWith("android.") || !activity.contains(".")) return;
        try {
            getPackageManager().getActivityInfo(new ComponentName(BlockRules.GOOGLE, activity), 0);
            geminiWindows.recordActivity(event.getWindowId(), activity, false, event.getEventTime());
        } catch (PackageManager.NameNotFoundException ignored) {
            // A dialog or view event does not replace the activity associated with the window.
        }
    }

    private boolean allowedGeminiSurface(AccessibilityNodeInfo root) {
        int windowId = root.getWindowId();
        String activity = String.valueOf(root.getClassName());
        if (googleEntryActivities.contains(activity)) {
            geminiWindows.recordActivity(windowId, activity, true, SystemClock.uptimeMillis());
            return false;
        }
        if (geminiWindows.recognized(windowId)) return geminiWindows.allows(windowId, -1);
        if (BlockRules.GeminiWindows.geminiActivity(activity)) {
            geminiWindows.recordActivity(windowId, activity, false, SystemClock.uptimeMillis());
            return true;
        }
        AccessibilityWindowInfo window = root.getWindow();
        if (window == null) return false;
        try {
            int parentId = -1;
            int anchorId = -1;
            AccessibilityWindowInfo parent = window.getParent();
            if (parent != null) {
                try {
                    parentId = parent.getId();
                    if (geminiWindows.recordAttached(windowId, parentId, activity)) return true;
                } finally {
                    parent.recycle();
                }
            }
            AccessibilityNodeInfo anchor = window.getAnchor();
            if (anchor != null) {
                try {
                    if (BlockRules.GOOGLE.equals(String.valueOf(anchor.getPackageName()))
                            || BlockRules.GEMINI.equals(String.valueOf(anchor.getPackageName()))) {
                        anchorId = anchor.getWindowId();
                        if (geminiWindows.recordAttached(windowId, anchorId, activity)) return true;
                    }
                } finally {
                    anchor.recycle();
                }
            }
            if (geminiWindows.recordMenu(windowId, activity, SystemClock.uptimeMillis())) return true;
            return verifyVisibleMenu(window, activity, parentId, anchorId);
        } finally {
            window.recycle();
        }
    }

    private boolean verifyVisibleMenu(AccessibilityWindowInfo popup, String activity, int parent, int anchor) {
        Rect bounds = new Rect();
        popup.getBoundsInScreen(bounds);
        if (bounds.isEmpty()) return false;
        List<AccessibilityWindowInfo> visible = getWindows();
        try {
            for (AccessibilityWindowInfo base : visible) {
                if (base.getType() != AccessibilityWindowInfo.TYPE_APPLICATION
                        || base.getLayer() >= popup.getLayer()) continue;
                if (android.os.Build.VERSION.SDK_INT >= 30 && base.getDisplayId() != popup.getDisplayId()) continue;
                Rect baseBounds = new Rect();
                base.getBoundsInScreen(baseBounds);
                if (!Rect.intersects(bounds, baseBounds)) continue;
                // Windows are ordered top to bottom. Do not look past a different app
                // for a background Gemini window, even in split screen.
                boolean attached = base.getId() == parent || base.getId() == anchor;
                if (!attached && (parent >= 0 || anchor >= 0)) return false;
                if (!attached && geminiWindows.foregroundGeminiIs(base.getId())) {
                    return baseBounds.contains(bounds) && !obscures(popup, base)
                            && geminiWindows.recordPopup(popup.getId(), activity);
                }
                if (!attached && !baseBounds.contains(bounds)) return false;
                AccessibilityNodeInfo owner = base.getRoot();
                if (owner == null) return false;
                try {
                    String ownerClass = String.valueOf(owner.getClassName());
                    if (!owner.isVisibleToUser() || googleEntryActivities.contains(ownerClass)) return false;
                    return geminiWindows.restoreMenu(popup.getId(), activity, base.getId(),
                            String.valueOf(owner.getPackageName()), ownerClass, attached);
                } finally {
                    owner.recycle();
                }
            }
        } finally {
            for (AccessibilityWindowInfo window : visible) window.recycle();
        }
        return false;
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

    private static boolean obscures(AccessibilityWindowInfo upper, AccessibilityWindowInfo lower) {
        Rect intersection = new Rect();
        Rect original = new Rect();
        upper.getBoundsInScreen(intersection);
        lower.getBoundsInScreen(original);
        if (!intersection.intersect(original)) return false;
        long overlap = (long) intersection.width() * intersection.height();
        long area = (long) original.width() * original.height();
        return overlap * 10 >= area * 9;
    }

    private boolean browser(String id) {
        return CHROMIUM.contains(id) || FIREFOX.contains(id) || BlockRules.SAMSUNG_INTERNET.equals(id)
                || detectedBrowsers.contains(id);
    }

    private boolean customTab(AccessibilityNodeInfo root, String id) {
        // Match browser-owned custom tab controls, never a generic address bar or page content.
        if (customTabWindow >= 0 && root.getWindowId() == customTabWindow && id.equals(customTabPackage)) return true;
        boolean recognized = hasVisibleView(root, id, "custom_tabs_toolbar")
                || hasVisibleView(root, id, "custom_tabs_close_button")
                || hasVisibleView(root, id, "mozac_feature_customtabs_close");
        if (recognized) {
            customTabWindow = root.getWindowId();
            customTabPackage = id;
        }
        return recognized;
    }

    private Address browserAddress(AccessibilityNodeInfo root, String id) {
        if (CHROMIUM.contains(id)) {
            Address address = findAddress(root, id, "url_bar");
            if (address == Address.UNKNOWN && hasVisibleView(root, id, "search_box_text")) return Address.LOCAL;
            return address;
        }
        if (FIREFOX.contains(id)) {
            Address address = findAddress(root, id, "mozac_browser_toolbar_url_view", "mozac_browser_toolbar_edit_url_view");
            return address == Address.UNKNOWN ? findFirefoxAddress(root, id) : address;
        }
        if (BlockRules.SAMSUNG_INTERNET.equals(id)) {
            return findAddress(root, id, "location_bar_edit_text", "url_bar");
        }
        return Address.UNKNOWN;
    }

    private boolean hasVisibleView(AccessibilityNodeInfo root, String id, String resource) {
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id + ":id/" + resource);
        boolean found = false;
        for (AccessibilityNodeInfo node : nodes) {
            found |= node.isVisibleToUser();
            node.recycle();
        }
        return found;
    }

    private Address findAddress(AccessibilityNodeInfo root, String id, String... resources) {
        Address result = Address.UNKNOWN;
        for (String resource : resources) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id + ":id/" + resource);
            for (AccessibilityNodeInfo node : nodes) {
                if (result == Address.UNKNOWN || result == Address.EDITING) {
                    Address address = readAddress(node);
                    if (address != Address.UNKNOWN) result = address;
                }
                node.recycle();
            }
            if (result != Address.UNKNOWN && result != Address.EDITING) return result;
        }
        return result;
    }

    private Address findFirefoxAddress(AccessibilityNodeInfo root, String id) {
        // Firefox's Compose toolbar exposes virtual accessibility nodes with test-tag IDs.
        ArrayDeque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(AccessibilityNodeInfo.obtain(root));
        int collected = 1;
        try {
            while (!pending.isEmpty()) {
                AccessibilityNodeInfo node = pending.remove();
                try {
                    String type = String.valueOf(node.getClassName());
                    if ("android.webkit.WebView".equals(type) || "org.mozilla.geckoview.GeckoView".equals(type)) continue;
                    String viewId = node.getViewIdResourceName();
                    if ("ADDRESSBAR_URL".equals(viewId) || (id + ":id/ADDRESSBAR_URL").equals(viewId)
                            || "ADDRESSBAR_URL_BOX".equals(viewId) || (id + ":id/ADDRESSBAR_URL_BOX").equals(viewId)) {
                        Address address = readAddress(node);
                        if (address != Address.UNKNOWN) return address;
                    }
                    for (int i = 0; i < node.getChildCount() && collected < FIREFOX_SCAN_LIMIT; i++) {
                        AccessibilityNodeInfo child = node.getChild(i);
                        if (child != null) {
                            pending.add(child);
                            collected++;
                        }
                    }
                } finally {
                    node.recycle();
                }
            }
            return Address.UNKNOWN;
        } finally {
            for (AccessibilityNodeInfo node : pending) node.recycle();
        }
    }

    private Address readAddress(AccessibilityNodeInfo node) {
        if (!node.isVisibleToUser()) return Address.UNKNOWN;
        if (node.isEditable() && node.isFocused()) return Address.EDITING;
        CharSequence value = node.getText();
        if (value == null || node.isShowingHintText()) return Address.UNKNOWN;
        if (LOCAL_PAGES.contains(value.toString().trim())) return Address.LOCAL;
        String domain = BlockRules.browserDomain(value);
        return domain.isEmpty() ? Address.UNKNOWN : new Address(domain);
    }

    private String appBlockTitle(String packageName) {
        if (cover != null && packageName.equals(cover.appPackage)) return cover.appTitle;
        String title;
        try {
            PackageManager packages = getPackageManager();
            String label = packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0)).toString().trim();
            title = label.isEmpty() ? "App is blocked" : label + " is blocked";
        } catch (PackageManager.NameNotFoundException unavailable) {
            title = "App is blocked";
        }
        return title;
    }

    private void showCover(int windowId, String title, String reason, boolean site, long end, long now) {
        release.reset();
        boolean testing = session.test && session.active(now);
        long wallNow = System.currentTimeMillis();
        long remaining = Math.max(0, end - SystemClock.elapsedRealtime());
        String until = site ? ClockLabels.deadline(wallNow + remaining, wallNow, ClockLabels.is24Hour(this), "Available") : "";
        if (cover != null) {
            coveredWindowId = windowId;
            cover.updateMessage(title, reason, until, site, testing);
            return;
        }
        BlockCover layout = new BlockCover();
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

    private final class BlockCover extends ScrollView {
        private final LinearLayout content;
        private final TextView heading;
        private final TextView deadline;
        private final TextView detail;
        private final Button stopTest;
        private boolean website;
        private String appPackage;
        private String appTitle;

        BlockCover() {
            super(SoftBlocker.this);
            setFillViewport(true);
            setFocusableInTouchMode(true);
            setClickable(true);

            content = new LinearLayout(getContext());
            content.setOrientation(LinearLayout.VERTICAL);
            content.setGravity(Gravity.CENTER);
            content.setPadding(dp(24), dp(28), dp(24), dp(28));
            addView(content, new ScrollView.LayoutParams(
                    ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

            ImageView icon = new ImageView(getContext());
            icon.setImageResource(R.drawable.ic_focus);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            content.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));

            heading = addText(30, 16);
            heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
            deadline = addText(16, 8);
            deadline.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            detail = addText(15, 8);

            stopTest = addButton("End test", SoftBlocker::endTest, 24);
            updateAppearance(getResources().getConfiguration());
        }

        void updateMessage(String title, String reason, String until, boolean site, boolean testing) {
            updateText(heading, title);
            updateText(deadline, until);
            deadline.setVisibility(until.isEmpty() ? GONE : VISIBLE);
            updateText(detail, testing ? (reason.isEmpty() ? "Soft Lock test" : "Soft Lock test\n" + reason) : reason);
            detail.setVisibility(detail.length() == 0 ? GONE : VISIBLE);
            stopTest.setVisibility(testing ? VISIBLE : GONE);
            website = site;
        }

        void updateAppearance(Configuration configuration) {
            boolean dark = (configuration.uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            setBackgroundColor(dark ? 0xff10151f : 0xfff7f9fd);
            heading.setTextColor(dark ? 0xffecf2ff : 0xff142038);
            deadline.setTextColor(dark ? 0xffa9c7ff : 0xff173f87);
            detail.setTextColor(dark ? 0xffbbc4d5 : 0xff555e70);
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(dark ? 0xffa9c7ff : 0xff1659cd);
            shape.setCornerRadius(dp(16));
            stopTest.setTextColor(dark ? 0xff102e62 : 0xffffffff);
            stopTest.setBackground(new RippleDrawable(ColorStateList.valueOf(dark ? 0x33ffffff : 0x26000000),
                    shape, null));
        }

        @Override public boolean dispatchKeyEvent(KeyEvent event) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) scheduleCoverCheck(returnHome(coveredWindowId) ? NAVIGATION_SETTLE_MS : 0);
                return true;
            }
            // Let the user navigate overlay buttons with a hardware keyboard.
            super.dispatchKeyEvent(event);
            return true;
        }

        private TextView addText(int size, int topMargin) {
            TextView view = new TextView(getContext());
            view.setTextSize(size);
            view.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = dp(topMargin);
            content.addView(view, params);
            return view;
        }

        private Button addButton(String text, Runnable action, int topMargin) {
            Button button = new Button(getContext());
            button.setAllCaps(false);
            button.setText(text);
            button.setElevation(0);
            button.setStateListAnimator(null);
            button.setMinHeight(dp(48));
            button.setOnClickListener(view -> action.run());
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    dp(224), LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = dp(topMargin);
            content.addView(button, params);
            return button;
        }

        private int dp(int size) {
            return Math.round(size * getResources().getDisplayMetrics().density);
        }

        private void updateText(TextView view, String text) {
            if (!text.contentEquals(view.getText())) view.setText(text);
        }
    }
}

package com.focuslock.app;

import android.content.Context;
import android.os.SystemClock;
import java.time.LocalDate;
import java.time.ZoneId;

// Only the service and storage boundaries are simulated. The histories and quota code are real.
final class AppCatalog {
    static java.util.Set<String> homeAndInstallerApps(Context context) {
        return java.util.Set.of("example.home");
    }
    static java.util.Set<String> settingsApps(Context context) {
        return java.util.Set.of("com.android.settings");
    }
}

final class SessionClock {
    final int boot = 1;
    final long elapsed = SystemClock.elapsedRealtime();
    final long wall = LocalDate.of(2026, 12, 14).atStartOfDay(ZoneId.systemDefault())
            .toInstant().toEpochMilli() + elapsed;
    SessionClock(Context context) {}
    TimedDeadline start(long duration) { return TimedDeadline.start(boot, elapsed, wall, duration); }
    TimedDeadline restore(TimedDeadline timer) { return timer.restore(boot, elapsed, wall); }
    TimedDeadline rebase(TimedDeadline timer) { return timer.rebase(boot, elapsed, wall); }
}

final class ClockLabels {
    static long nextMidnight(long wall) {
        ZoneId zone = ZoneId.systemDefault();
        return java.time.Instant.ofEpochMilli(wall).atZone(zone).toLocalDate().plusDays(1)
                .atStartOfDay(zone).toInstant().toEpochMilli();
    }
}

final class SessionUninstallPolicy {
    static void reconcile(Context context, Rule.State state, SoftStore.Session soft, SessionClock clock) {}
}

final class FocusStore {
    FocusStore(Context context) {}
    Rule.State state(SessionClock clock) { return new Rule.State(); }
    boolean emergencyAllowed() { return true; }
    void setEmergencyAllowed(boolean enabled) { throw new UnsupportedOperationException(); }
}

final class FocusService {
    static long hardEnforcedUntil;
}

final class SoftBlocker {
    static boolean connected = true;
    static boolean isConnected() { return connected; }
    static SoftStore.Session activeTest() { return null; }
    static void refreshBreak() {}
}

final class LockNotifications {
    static int modes;
    static void showSoftCompletion(Context context, int pending) { modes = pending; }
    static void showCompletion(Context context, int pending) { modes = pending; }
    static void hideCompletion(Context context) { modes = 0; }
}

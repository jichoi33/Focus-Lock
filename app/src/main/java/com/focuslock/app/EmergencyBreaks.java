package com.focuslock.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** The Soft Lock quota follows the device’s calendar day. All callers run on the main thread. */
final class EmergencyBreaks {
    final int minutes, limit, used;
    final long until, sessionEnd, nextReset;
    final boolean enabled;
    final Set<String> blockedApps;

    private EmergencyBreaks(int minutes, int limit, int used, long until, long sessionEnd, long nextReset,
                            boolean enabled, Set<String> blockedApps) {
        this.minutes = minutes;
        this.limit = limit;
        this.used = used;
        this.until = until;
        this.sessionEnd = sessionEnd;
        this.nextReset = nextReset;
        this.enabled = enabled;
        this.blockedApps = Collections.unmodifiableSet(blockedApps);
    }

    int remaining() { return Math.max(0, limit - used); }

    boolean available(long now) {
        return enabled && remaining() > 0 && until <= now && sessionEnd > now
                && FocusService.hardEnforcedUntil <= now;
    }

    long duration(long now) { return Math.min(minutes * Rule.MINUTE, Math.max(0, sessionEnd - now)); }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("emergency_breaks", Context.MODE_PRIVATE);
    }

    static EmergencyBreaks current(Context c) {
        SoftStore.Session soft = new SoftStore(c).read();
        return read(c, new SessionClock(c), soft);
    }

    static EmergencyBreaks read(Context c, SessionClock clock, SoftStore.Session soft) {
        SharedPreferences p = prefs(c);
        Set<String> active = new HashSet<>();
        long end = 0;
        if (!soft.test && soft.active(clock.elapsed)) {
            active.add(new SoftStore(c).sessionId());
            end = Math.max(end, soft.timer.elapsedEnd);
        }
        Set<String> previous = p.getStringSet("sessions", Collections.emptySet());
        boolean continuing = !Collections.disjoint(previous, active);
        LocalDate today = localDay(clock);
        int used = (int) Math.min(Integer.MAX_VALUE, new FocusHistory(c, true).breaks(today));
        long until = 0;
        SharedPreferences.Editor edit = p.edit();
        boolean changed = !previous.equals(active);
        long nextReset = active.isEmpty() ? Long.MAX_VALUE
                : clock.elapsed + (ClockLabels.nextMidnight(clock.wall) - clock.wall);
        if (changed) edit.putStringSet("sessions", active);
        if (p.contains("reset_wall") || p.contains("used")) {
            edit.remove("reset_wall").remove("reset_elapsed").remove("reset_boot").remove("used");
            changed = true;
        }
        if (p.contains("wall")) {
            TimedDeadline timer = new TimedDeadline(p.getInt("boot", -1), p.getLong("elapsed", 0),
                    p.getLong("wall", 0), p.getLong("budget", 0));
            TimedDeadline restored = clock.restore(timer);
            if (continuing && restored.elapsedEnd > clock.elapsed) {
                until = Math.min(end, restored.elapsedEnd);
                if (restored != timer) { storeTimer(edit, restored); changed = true; }
            } else { edit.remove("wall"); changed = true; }
        }
        if (changed) edit.apply();
        if (nextReset >= end) nextReset = Long.MAX_VALUE;
        return new EmergencyBreaks(p.getInt("minutes", 5), p.getInt("limit", 3), used, until, end, nextReset,
                new FocusStore(c).emergencyAllowed(), p.getStringSet("blocked_apps", Collections.emptySet()));
    }

    private static LocalDate localDay(SessionClock clock) {
        return Instant.ofEpochMilli(clock.wall).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private static void storeTimer(SharedPreferences.Editor edit, TimedDeadline t) {
        edit.putLong("wall", t.wallEnd).putLong("elapsed", t.elapsedEnd).putInt("boot", t.boot).putLong("budget", t.budget);
    }

    static void rebase(Context c) {
        SharedPreferences p = prefs(c);
        SessionClock clock = new SessionClock(c);
        if (!p.contains("wall")) return;
        TimedDeadline saved = new TimedDeadline(p.getInt("boot", -1), p.getLong("elapsed", 0),
                p.getLong("wall", 0), p.getLong("budget", 0));
        SharedPreferences.Editor edit = p.edit();
        if (saved.remaining(clock.boot, clock.elapsed, clock.wall) == 0) edit.remove("wall");
        else storeTimer(edit, clock.rebase(saved));
        edit.apply();
    }

    static boolean configure(Context c, boolean enabled, int minutes, int limit, Set<String> blockedApps) {
        if (current(c).sessionEnd > 0 || SoftBlocker.activeTest() != null ||
                minutes < 1 || minutes > 60 || limit < 1 || limit > 20) return false;
        prefs(c).edit().putInt("minutes", minutes).putInt("limit", limit)
                .putStringSet("blocked_apps", new HashSet<>(blockedApps)).apply();
        new FocusStore(c).setEmergencyAllowed(enabled);
        return true;
    }

    static boolean addBlockedApps(Context c, String sessionId, Set<String> additions) {
        EmergencyBreaks breaks = current(c);
        if (!breaks.enabled || breaks.sessionEnd <= android.os.SystemClock.elapsedRealtime()
                || !new SoftStore(c).sessionId().equals(sessionId)) return false;
        // Merge with the latest saved list, even if another picker was open.
        Set<String> merged = new HashSet<>(breaks.blockedApps);
        if (merged.addAll(additions)) {
            prefs(c).edit().putStringSet("blocked_apps", merged).apply();
            SoftBlocker.refreshBreak();
        }
        return true;
    }

    static boolean resume(Context c, String sessionId) {
        if (!SoftBlocker.isConnected() || !new SoftStore(c).sessionId().equals(sessionId)) return false;
        if (current(c).until <= android.os.SystemClock.elapsedRealtime()) return false;
        // Keep today's usage count. Only the currently running break ends.
        prefs(c).edit().remove("wall").remove("elapsed").remove("boot").remove("budget").apply();
        SoftBlocker.refreshBreak();
        return true;
    }

    static boolean begin(Context c, String expectedSession) {
        SoftStore store = new SoftStore(c);
        if (!SoftBlocker.isConnected() || !store.sessionId().equals(expectedSession)) return false;
        SoftStore.Session soft = store.read();
        SessionClock clock = new SessionClock(c);
        EmergencyBreaks b = read(c, clock, soft);
        if (!b.available(clock.elapsed)) return false;
        long duration = b.duration(clock.elapsed);
        new FocusHistory(c, true).breakUsed(localDay(clock));
        SharedPreferences.Editor edit = prefs(c).edit();
        storeTimer(edit, clock.start(duration));
        edit.apply();
        SoftBlocker.refreshBreak();
        return true;
    }
}

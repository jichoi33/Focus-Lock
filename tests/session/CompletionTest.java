package com.focuslock.app;

import android.content.Context;
import android.os.SystemClock;
import java.util.Map;
import static com.focuslock.app.Rule.MINUTE;
import static com.focuslock.app.SessionCompletion.HARD;
import static com.focuslock.app.SessionCompletion.SOFT;

public final class CompletionTest {
    public static void main(String[] args) {
        pendingPair();
        // Durations at either end of the timer range still use the exact recorded time.
        for (int minutes : new int[]{1, 15, 60, 24 * 60, 120 * 60, Rule.MAX_LOCK_MINUTES}) {
            singleResult(minutes * MINUTE);
        }
        System.out.println("Independent completion times, breaks, notification retention and dismissal passed");
    }

    private static void singleResult(long duration) {
        Context context = new Context();
        SystemClock.now = 0;
        SessionClock start = new SessionClock(context);
        SessionCompletion results = new SessionCompletion(context);
        new FocusHistory(context, true).sample(0, duration, Map.of("soft", duration));
        SystemClock.now = duration;
        results.checkSoft(new SessionClock(context), start.wall + duration, duration, start.boot, "soft", false);
        check(results.pending() == SOFT && LockNotifications.modes == SOFT, "one Soft Lock result");
        check(results.protectedMillis(SOFT) == duration, "recorded time " + duration);
        results.dismiss(SOFT);
        check(results.pending() == 0 && LockNotifications.modes == 0, "clear single result");
    }

    private static void pendingPair() {
        Context context = new Context();
        SystemClock.now = 0;
        SessionClock start = new SessionClock(context);
        SessionCompletion results = new SessionCompletion(context);
        results.setAutoEnabled(true);
        Rule.State active = new Rule.State();
        Rule rule = new Rule();
        rule.name = "Repeating lock";
        long hardEnd = 60 * MINUTE;
        Rule.Window window = new Rule.Window(rule, start.wall, start.wall + hardEnd);
        active.active.add(window);
        results.trackHard(start, active);
        new FocusHistory(context, false).sample(0, hardEnd, Map.of(window.key(), hardEnd));

        long softEnd = 45 * MINUTE;
        // A two-minute break puts this session just below the 45-minute threshold.
        FocusHistory soft = new FocusHistory(context, true);
        soft.sample(0, softEnd, Map.of("id", softEnd));
        soft.sample(10 * MINUTE, softEnd, Map.of("id", softEnd), 12 * MINUTE);
        SystemClock.now = hardEnd;
        SessionClock end = new SessionClock(context);
        results.checkSoft(end, start.wall + softEnd, softEnd, start.boot, "id", true);
        results.reconcileHard(end, new Rule.State());
        check(results.pending() == (HARD | SOFT), "both pending");
        check(results.protectedMillis(HARD) == hardEnd, "independent hard time");
        check(results.autoOpenRemaining(end) > 0, "hard auto-open");
        results.dismiss(HARD);
        results.dismiss(HARD);
        results = new SessionCompletion(context);
        check(results.autoOpenRemaining(end) == 0, "clear only hard auto-open");
        check(results.pending() == SOFT && LockNotifications.modes == SOFT, "soft still available");
        check(results.protectedMillis(SOFT) == 43 * MINUTE, "exclude break");
        results.dismiss(SOFT);
        results.checkSoft(end, start.wall + softEnd, softEnd, start.boot, "id", true);
        check(results.pending() == 0 && LockNotifications.modes == 0, "no duplicate after Done");
    }

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
    }
}

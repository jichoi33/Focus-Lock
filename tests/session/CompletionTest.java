package com.focuslock.app;

import android.content.Context;
import android.os.SystemClock;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import static com.focuslock.app.Rule.MINUTE;
import static com.focuslock.app.SessionCompletion.HARD;
import static com.focuslock.app.SessionCompletion.SOFT;

public final class CompletionTest {
    public static void main(String[] args) {
        int[] minutes = {0, 15, 45, 120, 360, 1080, 2880, 7200};
        Set<String> messages = new HashSet<>();
        check(CompletionStage.values().length == minutes.length, "stage count");
        for (int i = 0; i < minutes.length; i++) {
            long boundary = minutes[i] * MINUTE;
            CompletionStage stage = CompletionStage.forTime(boundary);
            check(stage.ordinal() == i, "stage at " + minutes[i]);
            long sample = stage.previewMillis();
            check(sample == (i == 0 ? 5 * MINUTE : boundary), "sample time for " + stage);
            check(CompletionStage.forTime(sample) == stage, "preview selects its own stage");
            check(sample <= Rule.MAX_LOCK_MINUTES * MINUTE, "sample fits the timer");
            check(CompletionStage.forTime(boundary - 1).ordinal() == Math.max(0, i - 1), "just before threshold");
            for (boolean soft : new boolean[]{false, true}) {
                check(messages.add(stage.message(soft)), "distinct messages for every mode and stage");
            }
        }
        check(CompletionStage.forTime(60 * MINUTE - 500) == CompletionStage.FORTY_FIVE_MINUTES, "one hour");
        check(CompletionStage.forTime(1440 * MINUTE - 500) == CompletionStage.EIGHTEEN_HOURS, "one day");
        check(CompletionStage.forTime(300L * 60 * MINUTE) == CompletionStage.FIVE_DAYS, "extended session");
        pendingPair();
        System.out.println("Celebration thresholds, previews, messages, independent results and dismissal passed");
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
        check(CompletionStage.forTime(results.protectedMillis(SOFT)) == CompletionStage.QUARTER_HOUR,
                "use recorded time for award");
        results.dismiss(SOFT);
        results.checkSoft(end, start.wall + softEnd, softEnd, start.boot, "id", true);
        check(results.pending() == 0 && LockNotifications.modes == 0, "no duplicate after Done");
    }

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
    }
}

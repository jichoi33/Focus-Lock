package com.focuslock.app;

import android.content.Context;
import java.time.LocalDate;

public final class HistoryWindowTest {
    public static void main(String[] args) {
        Context context = new Context();
        FocusHistory history = new FocusHistory(context, true);
        var prefs = context.getSharedPreferences("soft_history", 0);
        LocalDate today = LocalDate.of(2026, 12, 31);
        for (int i = 0; i < 365; i++) {
            LocalDate day = today.minusDays(i);
            prefs.edit().putLong("time/" + day, 1000L).putLong("sessions/" + day, 2)
                    .putLong("breaks/" + day, 1).apply();
        }
        HistoryWindow all = new HistoryWindow(history, true);
        var first = all.update(today, null);
        check(first.protectedMillis() == 365000L && first.sessions() == 730 && first.breaks() == 365, "totals");
        check(first.days().get(364).date().equals(today) && first.activeDays() == 365, "sorted dates");
        check(prefs.scans == 1 && prefs.reads == 1095, "read the complete range once");
        check(all.update(today, "protected/session") == null && prefs.reads == 1095, "ignore tracker updates");
        String key = "time/" + today.minusDays(120);
        prefs.edit().putLong(key, 4000L).apply();
        var corrected = all.update(today, key);
        check(prefs.scans == 1 && prefs.reads == 1098, "refresh just the corrected date");
        check(corrected.protectedMillis() == 368000L && first.protectedMillis() == 365000L, "immutable totals");
        check(all.update(today, key) == null, "unchanged value does not re-render");
        HistoryWindow week = new HistoryWindow(history, false);
        check(week.update(today, null).protectedMillis() == 7000L, "independent week");
        check(week.update(today, key) == null && prefs.scans == 1, "ignore out of range");
        LocalDate tomorrow = today.plusDays(1);
        var next = week.update(tomorrow, null);
        check(next.days().size() == 7 && next.days().get(6).date().equals(tomorrow)
                && next.activeDays() == 6 && next.protectedMillis() == 6000L, "midnight");
        history.breakUsed(tomorrow);
        check(week.update(tomorrow, "breaks/" + tomorrow).breaks() == 7, "first break in new year");
        check(all.update(tomorrow, null).breaks() == 366, "all time includes break before first save");
        check(new HistoryWindow(new FocusHistory(context, false), true).update(today, null)
                .days().isEmpty(), "Hard Lock stays independent");
        System.out.println("Statistics passed, 1095 initial reads and 3 for a single date correction");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}

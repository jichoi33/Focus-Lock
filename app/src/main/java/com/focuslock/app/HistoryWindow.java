package com.focuslock.app;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** One instance per open report, confined to its collector. Re-read only a changed day. */
final class HistoryWindow {
    record Day(LocalDate date, long millis, long sessions, long breaks) {}
    record Report(LocalDate today, long protectedMillis, long sessions, long breaks,
                  int activeDays, List<Day> days) {}

    private final FocusHistory history;
    private final boolean allTime;
    private final TreeMap<LocalDate, Day> days = new TreeMap<>();
    private LocalDate today;
    private long millis, sessions, breaks;
    private int activeDays;

    HistoryWindow(FocusHistory history, boolean allTime) {
        this.history = history;
        this.allTime = allTime;
    }

    // A null key marks initial display, a clock change, or a full clear.
    Report update(LocalDate now, String key) {
        if (key == null || !now.equals(today)) {
            days.clear();
            today = now;
            millis = sessions = breaks = 0;
            activeDays = 0;
            if (allTime) {
                for (LocalDate date : history.recordedDates()) replace(date);
            } else {
                for (int i = 6; i >= 0; i--) replace(today.minusDays(i));
            }
        } else {
            if (!isDailyKey(key)) return null;
            LocalDate date = LocalDate.parse(key.substring(key.indexOf('/') + 1));
            if (!allTime && !days.containsKey(date)) return null;
            if (!replace(date)) return null;
        }
        return new Report(today, millis, sessions, breaks, activeDays, new ArrayList<>(days.values()));
    }

    static boolean isDailyKey(String key) {
        return key.startsWith("time/") || key.startsWith("sessions/") || key.startsWith("breaks/");
    }

    private boolean replace(LocalDate date) {
        Day next = new Day(date, history.protectedMillis(date), history.sessions(date), history.breaks(date));
        Day old = days.get(date);
        if (next.equals(old)) return false;
        if (old != null) {
            millis -= old.millis();
            sessions -= old.sessions();
            breaks -= old.breaks();
            if (old.millis() > 0) activeDays--;
        }
        days.put(date, next);
        millis += next.millis();
        sessions += next.sessions();
        breaks += next.breaks();
        if (next.millis() > 0) activeDays++;
        return true;
    }
}

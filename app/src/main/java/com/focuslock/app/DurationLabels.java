package com.focuslock.app;

import java.util.Locale;

/** Elapsed hours do not wrap at midnight. Calendar labels are handled by ClockLabels. */
final class DurationLabels {
    private DurationLabels() {}

    static String fromMinutes(int minutes) { return formatSeconds(minutes * 60L); }

    static String elapsed(long millis) { return formatSeconds(Math.max(0L, millis) / 1000); }

    // Round up only for a live timer, so it never shows zero before the deadline.
    static String remaining(long millis) {
        return formatSeconds(millis <= 0 ? 0L : 1L + (millis - 1) / 1000);
    }

    private static String formatSeconds(long seconds) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    // Only the picker uses days. The applied countdown stays in total hours.
    static String wheelLabel(int step) {
        if (step < 24) return step < 10 ? "0" + step : Integer.toString(step);
        return step == 24 ? "1 day" : (step - 23) + " days";
    }

    static int hoursAt(int step) { return step <= 24 ? step : (step - 23) * 24; }
    static int stepFor(int hours) { return hours <= 24 ? hours : 23 + hours / 24; }
}

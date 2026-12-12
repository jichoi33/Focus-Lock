package com.focuslock.app;

import java.util.Locale;

/** Elapsed hours do not wrap at midnight. Calendar labels are handled by ClockLabels. */
final class DurationLabels {
    private DurationLabels() {}

    static String summary(int minutes) {
        if (minutes < 60) return minutes + " min";
        String hours = minutes / 60 + " hr";
        return minutes % 60 == 0 ? hours : hours + " " + minutes % 60 + " min";
    }

    static String countdown(long seconds) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    // Preserve the existing wheel increments above 24 hours.
    static int hoursAt(int step) { return step <= 24 ? step : (step - 23) * 24; }
    static int stepFor(int hours) { return hours <= 24 ? hours : 23 + hours / 24; }
}

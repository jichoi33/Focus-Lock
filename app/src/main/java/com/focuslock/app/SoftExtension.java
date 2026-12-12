package com.focuslock.app;

/** Whole-hour choices for extending a running Soft Lock. A day always adds 24 elapsed hours. */
enum SoftExtension {
    ONE_HOUR(1), TWO_HOURS(2), THREE_HOURS(3),
    SIX_HOURS(6), EIGHT_HOURS(8), TWELVE_HOURS(12),
    ONE_DAY(24), TWO_DAYS(48), THREE_DAYS(72),
    FOUR_DAYS(96), FIVE_DAYS(120), SEVEN_DAYS(168);

    static final SoftExtension DEFAULT = ONE_DAY;

    final String label;
    private final long millis;

    SoftExtension(int hours) {
        millis = hours * 60L * Rule.MINUTE;
        if (hours < 24) {
            label = hours == 1 ? "1 hour" : hours + " hours";
        } else {
            label = hours == 24 ? "1 day" : hours / 24 + " days";
        }
    }

    long newEnd(long currentEnd) {
        return currentEnd + millis;
    }
}

package com.focuslock.app;

public final class SoftExtensionTest {
    private static final long HOUR = 3_600_000L;

    public static void main(String[] args) {
        int[] hours = {1, 2, 3, 6, 8, 12, 24, 48, 72, 96, 120, 168};
        String[] labels = {"1 hour", "2 hours", "3 hours", "6 hours", "8 hours", "12 hours",
                "1 day", "2 days", "3 days", "4 days", "5 days", "7 days"};
        SoftExtension[] choices = SoftExtension.values();
        if (choices.length != hours.length) throw new AssertionError("Unexpected preset count");
        long now = 8_829_000_001L;
        long end = now + 7 * HOUR + 5 * Rule.MINUTE + 9_000;
        for (int i = 0; i < choices.length; i++) {
            SoftExtension option = choices[i];
            if (!option.label.equals(labels[i])) throw new AssertionError(option.label);
            long added = option.newEnd(end) - end;
            if (added != hours[i] * HOUR || added > Rule.MAX_LOCK_MINUTES * Rule.MINUTE) {
                throw new AssertionError("Unexpected time added for " + option.label);
            }
        }
        check("1 day", SoftExtension.DEFAULT.label);
        long extended = SoftExtension.DEFAULT.newEnd(end);
        check("31:05:09", DurationLabels.remaining(extended - now));
        check("31:04:39", DurationLabels.remaining(extended - (now + 30_000)));
        check("199:05:09", DurationLabels.remaining(SoftExtension.SEVEN_DAYS.newEnd(extended) - now));
        check("01:00:00", DurationLabels.remaining(SoftExtension.ONE_HOUR.newEnd(now) - now));
        System.out.println("Soft Lock extension presets, fixed elapsed days and total hours passed");
    }

    private static void check(String expected, String actual) {
        if (!expected.equals(actual)) throw new AssertionError(expected + " vs " + actual);
    }
}

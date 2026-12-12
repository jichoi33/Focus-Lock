package com.focuslock.app;

public final class DurationLabelsTest {
    public static void main(String[] args) {
        check("00:00:00", DurationLabels.countdown(0));
        check("23:59:59", DurationLabels.countdown(86399));
        check("24:00:00", DurationLabels.countdown(86400));
        check("31:00:00", DurationLabels.countdown(31L * 3600));
        check("168:02:03", DurationLabels.countdown(168L * 3600 + 123));
        check("59 min", DurationLabels.summary(59));
        check("24 hr", DurationLabels.summary(1440));
        check("31 hr", DurationLabels.summary(1860));
        check("31 hr 5 min", DurationLabels.summary(1865));
        check("168 hr", DurationLabels.summary(10080));
        for (int hours = 0; hours <= 168; hours += hours < 24 ? 1 : 24) {
            int step = DurationLabels.stepFor(hours);
            if (DurationLabels.hoursAt(step) != hours) throw new AssertionError("wheel at " + hours);
        }
        if (DurationLabels.hoursAt(25) != 48) throw new AssertionError("step after 24");
        System.out.println("Total hours, countdown and duration wheel assertions passed");
    }

    private static void check(String expected, String actual) {
        if (!expected.equals(actual)) throw new AssertionError(expected + " vs " + actual);
    }
}

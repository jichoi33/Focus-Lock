package com.focuslock.app;

public final class DurationLabelsTest {
    public static void main(String[] args) {
        check("00:00:00", DurationLabels.remaining(-1));
        check("00:00:00", DurationLabels.remaining(0));
        check("00:00:01", DurationLabels.remaining(1));
        check("00:00:59", DurationLabels.elapsed(59_999));
        check("00:01:00", DurationLabels.remaining(59_999));
        check("00:10:00", DurationLabels.elapsed(Rule.EXTEND_BY));
        check("01:00:00", DurationLabels.fromMinutes(60));
        check("23:59:59", DurationLabels.elapsed(86_399_999));
        check("24:00:00", DurationLabels.fromMinutes(1440));
        check("31:00:00", DurationLabels.fromMinutes(1860));
        check("31:05:00", DurationLabels.fromMinutes(1865));
        check("31:05:09", DurationLabels.elapsed(1865 * Rule.MINUTE + 9_600));
        check("168:00:00", DurationLabels.fromMinutes(10080));
        check("168:02:03", DurationLabels.remaining(168L * 3600000 + 123000));
        check("10000:00:00", DurationLabels.elapsed(10000L * 3600000));
        check("00", DurationLabels.wheelLabel(0));
        check("23", DurationLabels.wheelLabel(23));
        check("1 day", DurationLabels.wheelLabel(24));
        check("2 days", DurationLabels.wheelLabel(25));
        check("7 days", DurationLabels.wheelLabel(30));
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

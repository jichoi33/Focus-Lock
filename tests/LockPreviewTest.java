package com.focuslock.app;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

public final class LockPreviewTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final long NOW = local("2026-12-13T20:00", SEOUL);

    private static long local(String text, ZoneId zone) {
        return LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli();
    }
    private static long at(String time) { return local("2026-12-" + time, SEOUL); }
    private static Rule repeat(int days, int start, int end) {
        return new Rule().withRepeatTimes(days, start * 60, end * 60);
    }
    private static void check(boolean value, String test) {
        if (!value) throw new AssertionError(test);
    }
    private static LockPreview.Run preview(Rule draft, Rule... others) {
        return LockPreview.schedule(List.of(others), draft, NOW, 0, 1, SEOUL);
    }
    private static LockPreview.Overlap overlap(long end, Rule... rules) {
        long from = at("15T23:00");
        return LockPreview.soft(List.of(rules), from, 0, 1, SEOUL, from, end);
    }

    public static void main(String[] args) {
        Rule weekdays = repeat(31, 9, 9);
        var run = preview(weekdays);
        check(run.start() == at("14T09:00") && run.end() == at("19T09:00"), "five full days");
        check(preview(repeat(31, 22, 7)) == null, "ordinary overnight");
        check(preview(repeat(1, 9, 9)).end() == at("15T09:00"), "one full day");
        check(preview(repeat(96, 9, 9)).end() == at("21T09:00"), "next whole weekend");
        check(preview(repeat(65, 9, 9)).end() == at("22T09:00"), "Sunday to Tuesday");
        Rule mon = repeat(1, 22, 7);
        Rule tue = repeat(2, 7, 9);
        check(preview(mon, tue).end() == at("15T09:00"), "end joins another schedule");
        check(preview(tue, mon).start() == at("14T22:00"), "start joins another schedule");
        check(preview(mon, repeat(2, 8, 9)) == null, "first gap");
        check(preview(mon, mon.withRepeatTimes(2, 420, 540)) == null, "replace edited schedule");
        check(preview(mon, repeat(1, 22, 8)).end() == at("15T08:00"), "same start, longer existing lock");
        check(preview(mon, repeat(1, 23, 6)) == null, "contained schedule adds no time");
        Rule bridge = new Rule();
        bridge.from = at("15T07:00");
        bridge.to = at("15T11:00");
        check(preview(mon, bridge).end() == bridge.to, "one-time lock extends a repeating lock");
        tue.enabled = false;
        check(preview(mon, tue) == null, "disabled");
        Rule wed = repeat(4, 22, 7);
        Rule thu = repeat(8, 7, 9);
        var soft = overlap(at("16T23:00"), wed, thu);
        check(soft.firstHardStart() == at("16T22:00") && soft.unlock() == at("17T09:00"), "two overlaps");
        check(overlap(at("16T22:00"), wed).unlock() == at("17T07:00"), "exact start");
        check(overlap(at("17T07:00"), wed).unlock() == at("17T07:00"), "exact end");
        check(overlap(at("16T21:00"), wed).firstHardStart() == 0, "later schedule");
        check(overlap(at("16T23:00"), repeat(127, 0, 0)).unlock() == 0, "unknown release");
        var future = LockPreview.soft(List.of(wed), NOW, 0, 1, SEOUL, at("29T23:00"), at("30T23:00"));
        check(future.unlock() == at("31T07:00"), "repeated extensions past two weeks");
        var week = overlap(at("22T23:00"), repeat(2, 22, 7), repeat(4, 7, 11));
        check(week.unlock() == at("23T11:00"), "seven-day Soft Lock ending in a connected overnight chain");
        ZoneId ny = ZoneId.of("America/New_York");
        var spring = LockPreview.schedule(List.of(), repeat(32, 9, 9),
                local("2026-03-06T20:00", ny), 0, 1, ny);
        check(spring.end() - spring.start() == 23 * 60 * Rule.MINUTE, "spring transition");
        var fall = LockPreview.schedule(List.of(), repeat(32, 9, 9),
                local("2026-10-30T20:00", ny), 0, 1, ny);
        check(fall.end() - fall.start() == 25 * 60 * Rule.MINUTE, "autumn transition");
        for (int mask = 1; mask < 127; mask++) {
            int longest = 0;
            int days = 0;
            for (int day = 0; day < 14; day++) {
                days = (mask & (1 << (day % 7))) == 0 ? 0 : days + 1;
                longest = Math.max(longest, days);
            }
            var result = preview(repeat(mask, 9, 9));
            check(result.end() - result.start() == longest * Rule.DAY * Rule.MINUTE, "weekday mask " + mask);
        }
        System.out.println("Lock preview tests passed");
    }
}

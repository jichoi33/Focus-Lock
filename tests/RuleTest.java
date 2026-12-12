package com.focuslock.app;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Collections;

public final class RuleTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public static void main(String[] args) {
        long now = at("2026-11-17T22:05:00");
        Rule quick = new Rule();
        quick.from = now;
        quick.to = now + 20 * Rule.MINUTE;
        equal(0, state(quick, now - 1).active.size(), "one-shot starts at boundary");
        equal(quick.from, state(quick, now - 1).next, "one-shot start alarm");
        equal(1, state(quick, now).active.size(), "one-shot active");
        equal(quick.to, state(quick, now).next, "one-shot end alarm");
        equal(0, state(quick, quick.to).active.size(), "one-shot end is exclusive");

        Rule weekday = new Rule();
        weekday.days = 31;
        weekday.startMinute = 22 * 60;
        weekday.endMinute = 7 * 60;
        long friday = at("2026-11-20T22:00:00");
        long saturday = at("2026-11-21T07:00:00");
        long monday = at("2026-11-23T22:00:00");
        equal(friday, state(weekday, friday - 1).next, "Friday starts on Friday");
        equal(saturday, state(weekday, saturday - 1).next, "Friday runs into Saturday");
        equal(monday, state(weekday, saturday).next, "no weekend starts");

        Rule tuesday = new Rule();
        tuesday.days = 2;
        tuesday.startMinute = 22 * 60;
        tuesday.endMinute = 23 * 60;
        equal(at("2026-11-24T22:00:00"),
                state(tuesday, at("2026-11-17T23:15:00")).next, "same weekday next week");
        Rule.State overlap = Rule.at(Arrays.asList(weekday, tuesday, quick), now, SEOUL);
        equal(3, overlap.active.size(), "overlaps are tracked independently");
        equal(at("2026-11-18T07:00:00"), overlap.activeEnd(), "countdown ends with the last active lock");
        equal(0, state(quick, quick.to).activeEnd(), "no countdown without an active lock");

        weekday.skippedThrough = saturday;
        equal(0, state(weekday, friday + Rule.MINUTE).active.size(), "emergency skip current occurrence");
        equal(monday, state(weekday, friday + Rule.MINUTE).next, "emergency keeps later occurrences");
        tuesday.enabled = false;
        equal(Long.MAX_VALUE, state(tuesday, now).next, "disabled rule has no boundaries");

        ZoneId newYork = ZoneId.of("America/New_York");
        long spring = Rule.atMinute(LocalDate.of(2026, 3, 8), 150, newYork);
        equal(3, java.time.Instant.ofEpochMilli(spring).atZone(newYork).getHour(), "DST spring gap");
        Rule durationRule = new Rule();
        durationRule.days = 64;
        durationRule.startMinute = 60;
        durationRule.durationMinutes = 120;
        long beforeGap = Rule.atMinute(LocalDate.of(2026, 3, 8), 60, newYork);
        Rule.State acrossGap = Rule.at(Collections.singletonList(durationRule), beforeGap, newYork);
        equal(beforeGap + 120 * Rule.MINUTE, acrossGap.next, "saved duration rules keep elapsed time across DST");
        equal(180, durationRule.repeatEndMinute(), "saved duration rules have a displayable end time");

        Rule timeRange = new Rule();
        timeRange.days = 64;
        timeRange.startMinute = 60;
        timeRange.endMinute = 180;
        Rule.State wallRange = Rule.at(Collections.singletonList(timeRange), beforeGap, newYork);
        equal(beforeGap + 60 * Rule.MINUTE, wallRange.next, "time ranges end at the selected local time");

        timeRange.endMinute = timeRange.startMinute;
        equal(1, timeRange.endsNextDay() ? 1 : 0, "matching times mean the next day");
        equal(Rule.atMinute(LocalDate.of(2026, 3, 9), 60, newYork),
                Rule.at(Collections.singletonList(timeRange), beforeGap, newYork).next,
                "a full day ends at the same local time next day");
        equal(540, weekday.requestedDuration(), "existing overnight rule displays its duration");
        equal(20, quick.requestedDuration(), "one-shot displays its elapsed duration");
        equal(420, weekday.repeatEndMinute(), "overnight schedules show their saved end time");
        equal(1, weekday.endsNextDay() ? 1 : 0, "overnight labels show that the end is the next day");
        Rule overnight = weekday.withRepeatTimes(31, 22 * 60, 7 * 60);
        overnight.skippedThrough = 0;
        Rule.State current = state(overnight, friday + Rule.MINUTE);
        equal(friday, current.latestActive().start, "the save prompt sees the current Friday occurrence");
        equal(saturday, current.latestActive().end, "the save prompt shows the actual overnight end");
        equal(monday, current.nextStart.start, "the preview shows Monday as the next occurrence");
        equal(at("2026-11-24T07:00:00"), current.nextStart.end, "the next occurrence includes the following date");
        overnight.skippedThrough = current.latestActive().start + 1;
        equal(0, state(overnight, friday + Rule.MINUTE).active.size(), "deferred save leaves Friday inactive");
        equal(1, state(overnight, monday).active.size(), "deferred schedule starts on Monday");
        Rule edited = overnight.withRepeatTimes(31, 21 * 60, 7 * 60);
        equal(0, edited.sameScheduleWindow(overnight) ? 1 : 0, "changed start invalidates old deferral");
        equal(1, overnight.copy().sameScheduleWindow(overnight) ? 1 : 0, "unchanged window retains deferral");
        edited.skippedThrough = 0;
        equal(1, state(edited, friday + Rule.MINUTE).active.size(), "edited overnight lock applies this evening");
        equal(1, state(edited, saturday - Rule.MINUTE).active.size(), "edited lock includes the following morning");
        equal(0, state(edited, saturday).active.size(), "exact end is outside the edited window");
        equal(0, overnight.repeatsWithoutGap() ? 1 : 0, "weekday schedules have a weekend gap");
        equal(1, overnight.withRepeatTimes(127, 540, 540).repeatsWithoutGap() ? 1 : 0, "equal daily times are continuous");

        Rule renamed = durationRule.withRepeatTimes(64, 60, 180);
        equal(120, renamed.durationMinutes, "editing the name or days retains legacy duration");
        Rule.Window dstPreview = Rule.at(Collections.singletonList(renamed), beforeGap - Rule.MINUTE, newYork).nextStart;
        equal(beforeGap + 120 * Rule.MINUTE, dstPreview.end, "legacy preview uses the scheduler's DST-adjusted end");
        equal(0, durationRule.withRepeatTimes(64, 60, 240).durationMinutes, "editing the times opts into wall-clock scheduling");
        equal(1, state(quick, now - 1).upcoming.size(), "future one-time locks can generate reminders");
        Rule instant = quick.copy();
        instant.id = Rule.QUICK_ID;
        equal(0, state(instant, now - 1).upcoming.size(), "quick locks never generate schedule reminders");

        Rule first = new Rule();
        first.from = now + Rule.MINUTE;
        first.to = now + 15 * Rule.MINUTE;
        Rule overlapping = new Rule();
        overlapping.from = first.to - Rule.MINUTE;
        overlapping.to = first.to + 10 * Rule.MINUTE;
        Rule adjacent = new Rule();
        adjacent.from = overlapping.to;
        adjacent.to = overlapping.to + 20 * Rule.MINUTE;
        Rule later = new Rule();
        later.from = adjacent.to + Rule.MINUTE;
        later.to = later.from + Rule.MINUTE;
        Rule.Window occurrence = state(first, now).nextStart;
        equal(first.to, Rule.finalRelease(Collections.singletonList(first), occurrence, now, 0L, -1, SEOUL),
                "a single occurrence releases at its own end");
        equal(adjacent.to, Rule.finalRelease(Arrays.asList(first, adjacent, later, overlapping), occurrence, now, 0L, -1, SEOUL),
                "overlapping and adjacent locks extend the release through the first gap");
        Rule.State pending = Rule.at(Arrays.asList(adjacent, later, overlapping), now, SEOUL);
        Rule.Release quickRelease = pending.releaseAfter(first.to, now, SEOUL);
        equal(adjacent.to, quickRelease.end, "a quick lock includes an overlapping and back-to-back schedule");
        if (quickRelease.extension.rule != adjacent) {
            throw new AssertionError("the last extending schedule is used as the reason");
        }
        Rule.Release beforeNext = pending.releaseAfter(overlapping.from - 1, now, SEOUL);
        equal(overlapping.from - 1, beforeNext.end, "a gap before a scheduled lock keeps the quick end");
        if (beforeNext.extension != null) throw new AssertionError("a gap has no extending schedule");
        adjacent.enabled = false;
        equal(overlapping.to, Rule.finalRelease(Arrays.asList(first, adjacent, overlapping), occurrence, now, 0L, -1, SEOUL),
                "disabled locks do not extend the release");

        Rule continuous = overnight.withRepeatTimes(127, 540, 540);
        continuous.skippedThrough = 0;
        equal(0, Rule.finalRelease(Collections.singletonList(continuous), state(continuous, now).latestActive(), now, 0L, -1, SEOUL),
                "continuous schedules have no release in the preview horizon");

        long weekEnd = now + Rule.MAX_LOCK_MINUTES * Rule.MINUTE;
        Rule followOn = new Rule();
        followOn.from = weekEnd;
        followOn.to = weekEnd + 30 * Rule.MINUTE;
        equal(followOn.to, state(followOn, now).releaseAfter(weekEnd, now, SEOUL).end,
                "a full-week timer ends after the adjacent scheduled lock");
        equal(0, state(continuous, now).releaseAfter(weekEnd, now, SEOUL).end,
                "a full-week timer still detects a continuous repeating lock");
        ZoneId eastern = ZoneId.of("America/New_York");
        long beforeDst = ZonedDateTime.parse("2026-03-07T12:00:00-05:00[America/New_York]").toInstant().toEpochMilli();
        long elapsedWeek = beforeDst + 7L * Rule.DAY * Rule.MINUTE;
        equal(elapsedWeek, new Rule.State().releaseAfter(elapsedWeek, beforeDst, eastern).end,
                "seven elapsed days show an exact unlock across spring daylight saving");

        Rule night = new Rule().withRepeatTimes(127, 22 * 60, 7 * 60);
        Rule day = new Rule().withRepeatTimes(127, 7 * 60, 22 * 60);
        equal(2, Rule.continuousSchedule(Arrays.asList(night), day).size(), "complementary daily ranges");
        equal(0, Rule.continuousSchedule(Arrays.asList(night), day.withRepeatTimes(127, 421, 1320)).size(),
                "even a one-minute gap permits saving");
        equal(0, Rule.continuousSchedule(Arrays.asList(night), night.withRepeatTimes(127, 420, 1320)).size(),
                "editing replaces the old schedule");
        equal(1, Rule.continuousSchedule(Collections.emptyList(), continuous).size(), "single endless lock");
        Rule school = new Rule().withRepeatTimes(31, 0, 0);
        Rule weekend = new Rule().withRepeatTimes(96, 0, 0);
        equal(2, Rule.continuousSchedule(Arrays.asList(school), weekend).size(), "weekday and weekend combination");
        weekend.enabled = false;
        equal(0, Rule.continuousSchedule(Arrays.asList(weekend), school).size(), "ignore disabled schedules");
        equal(0, Rule.continuousSchedule(Arrays.asList(school), weekend).size(), "disabling is always possible");
        equal(0, Rule.continuousSchedule(Arrays.asList(school), first).size(), "one-time does not repeat");
        quickExtensions();
        reminderGroups();
        System.out.println("Scheduling, extensions, reminders and weekly continuity assertions passed");

    }

    private static void quickExtensions() {
        long now = at("2026-11-17T21:40:00");
        long elapsed = 100_000L;
        int boot = 4;
        Rule night = new Rule().withRepeatTimes(127, 22 * 60, 7 * 60);
        Rule quick = new Rule();
        quick.id = Rule.QUICK_ID;
        quick.from = now;
        for (int minutes : new int[]{9, 10, 15}) {
            quick.timer = TimedDeadline.start(boot, elapsed, now, minutes * Rule.MINUTE);
            quick.to = quick.timer.wallEnd;
            Rule.State state = Rule.at(Arrays.asList(night, quick), now, elapsed, boot, SEOUL);
            Rule.Extension plan = state.quickExtension(now, elapsed, SEOUL);
            equal(quick.to + 10 * Rule.MINUTE, plan.updated.to, "only the quick timer gains ten minutes");
            equal(now + minutes * Rule.MINUTE, quick.to, "preview leaves the original timer unchanged");
            if (minutes == 9) {
                equal(at("2026-11-17T21:59:00"), plan.unlock, "one-minute gap remains");
                if (!plan.approvedBy(null, elapsed)) throw new AssertionError("safe extension needs one tap");
                continue;
            }
            equal(at("2026-11-18T07:00:00"), plan.unlock, "touching or overlapping a schedule shows its end");
            if (plan.approvedBy(null, elapsed)) throw new AssertionError("overnight extension requires confirmation");
            Rule.Extension confirmed = Rule.at(Arrays.asList(quick, night), now + 500, elapsed + 500, boot, SEOUL)
                    .quickExtension(now + 500, elapsed + 500, SEOUL);
            if (!confirmed.approvedBy(plan, elapsed + 500)) throw new AssertionError("unchanged preview accepted");
            if (confirmed.approvedBy(plan, elapsed + Rule.MINUTE)) throw new AssertionError("expired preview rejected");
            Rule longer = night.withRepeatTimes(127, 22 * 60, 8 * 60);
            Rule.Extension changed = Rule.at(Arrays.asList(quick, longer), now, elapsed, boot, SEOUL)
                    .quickExtension(now, elapsed, SEOUL);
            if (changed.approvedBy(plan, elapsed)) throw new AssertionError("changed release needs new confirmation");
            Rule.State extended = Rule.at(Arrays.asList(night, confirmed.updated), now, elapsed, boot, SEOUL);
            if (plan.current(extended.quickLock().extensionToken(), elapsed)) {
                throw new AssertionError("repeated taps cannot reuse a previous timer deadline");
            }
            if (!extended.quickExtension(now, elapsed, SEOUL).approvedBy(null, elapsed)) {
                throw new AssertionError("an already connected schedule does not add a second warning");
            }
        }
        quick.test = true;
        if (Rule.at(Collections.singletonList(quick), now, elapsed, boot, SEOUL)
                .quickExtension(now, elapsed, SEOUL) != null) throw new AssertionError("tests cannot be extended");
    }

    private static void reminderGroups() {
        long now = at("2026-11-17T21:55:00");
        Rule first = new Rule().withRepeatTimes(2, 22 * 60, 23 * 60);
        Rule second = new Rule().withRepeatTimes(2, 23 * 60, 7 * 60);
        Rule.State grouped = Rule.at(Arrays.asList(second, first), now, SEOUL);
        Rule.Window head = grouped.reminderStarts().get(0);
        equal(at("2026-11-17T22:00:00"), head.start, "the earliest reminder wins regardless of save order");
        equal(at("2026-11-18T07:00:00"), grouped.releaseAfter(head.end, head.start, SEOUL).end,
                "the reminder shows the actual release of adjacent schedules");
        equal(at("2026-11-24T22:00:00"), grouped.reminderStarts().get(1).start, "one reminder per continuous lock");
        Rule.State active = Rule.at(Arrays.asList(first, second), head.start, SEOUL);
        equal(at("2026-11-24T22:00:00"), active.reminderStarts().get(0).start,
                "no second reminder midway through an active lock");
        equal(at("2026-11-17T23:00:00"), active.nextWall, "merging reminders preserves actual alarms");
        Rule shorter = first.withRepeatTimes(2, 22 * 60, 23 * 60 - 1);
        Rule.State split = Rule.at(Arrays.asList(second, shorter), now, SEOUL);
        Rule.Window edited = split.reminderStarts().get(0);
        if (!head.key().equals(edited.key())) throw new AssertionError("the existing notification can be updated");
        equal(at("2026-11-17T22:59:00"), split.releaseAfter(edited.end, edited.start, SEOUL).end,
                "editing the end updates the reminder even if its key is unchanged");
        equal(at("2026-11-17T23:00:00"), split.reminderStarts().get(1).start,
                "a one-minute gap gets a separate second reminder");
    }

    private static Rule.State state(Rule rule, long time) {
        return Rule.at(Collections.singletonList(rule), time, SEOUL);
    }

    private static long at(String value) {
        return ZonedDateTime.parse(value + "+09:00[Asia/Seoul]").toInstant().toEpochMilli();
    }

    private static void equal(long expected, long actual, String name) {
        if (expected != actual) throw new AssertionError(name + ": expected " + expected + ", got " + actual);
    }
}

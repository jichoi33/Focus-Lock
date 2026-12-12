package com.focuslock.app;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;

final class Rule {
    static final int DAY = 24 * 60;
    static final int MAX_LOCK_DAYS = 7;
    static final int MAX_LOCK_MINUTES = MAX_LOCK_DAYS * DAY;
    static final long MINUTE = 60_000L;
    static final String QUICK_ID = "quick";
    private static final long EXTEND_BY = 10 * MINUTE;

    String id = UUID.randomUUID().toString();
    String name;
    boolean enabled = true;
    boolean test;
    int days;
    int startMinute;
    int endMinute;
    int durationMinutes;
    long from;
    long to;
    long skippedThrough;
    TimedDeadline timer;

    boolean repeats() {
        return days != 0;
    }

    boolean quick() {
        return QUICK_ID.equals(id);
    }

    int requestedDuration() {
        if (!repeats()) return (int) ((to - from) / MINUTE);
        if (durationMinutes > 0) return durationMinutes;
        return endMinute > startMinute ? endMinute - startMinute : DAY + endMinute - startMinute;
    }

    int repeatEndMinute() {
        return durationMinutes > 0 ? (startMinute + durationMinutes) % DAY : endMinute;
    }

    boolean endsNextDay() {
        return repeatEndMinute() <= startMinute;
    }

    Rule copy() {
        Rule copy = new Rule();
        copy.id = id;
        copy.name = name;
        copy.enabled = enabled;
        copy.test = test;
        copy.days = days;
        copy.startMinute = startMinute;
        copy.endMinute = endMinute;
        copy.durationMinutes = durationMinutes;
        copy.from = from;
        copy.to = to;
        copy.skippedThrough = skippedThrough;
        copy.timer = timer;
        return copy;
    }

    boolean sameScheduleWindow(Rule other) {
        if (repeats() != other.repeats()) return false;
        return repeats() ? days == other.days && startMinute == other.startMinute
                && requestedDuration() == other.requestedDuration() : from == other.from && to == other.to;
    }

    Rule withRepeatTimes(int days, int start, int end) {
        Rule draft = copy();
        if (start != startMinute || end != repeatEndMinute()) draft.durationMinutes = 0;
        draft.days = days;
        draft.startMinute = start;
        draft.endMinute = end;
        return draft;
    }

    boolean repeatsWithoutGap() {
        return days == 127 && requestedDuration() == DAY;
    }

    // Inspect a full local week, independent of the finite preview and of one-time timers.
    static List<Rule> continuousSchedule(List<Rule> saved, Rule draft) {
        List<Rule> covering = new ArrayList<>();
        if (!draft.enabled || !draft.repeats()) return covering;
        BitSet week = new BitSet(DAY * 7);
        covering.add(draft);
        draft.coverWeek(week);
        for (Rule other : saved) {
            if (week.nextClearBit(0) >= DAY * 7) break;
            if (!other.enabled || !other.repeats() || other.id.equals(draft.id)) continue;
            int before = week.cardinality();
            other.coverWeek(week);
            if (before != week.cardinality()) covering.add(other);
        }
        if (week.nextClearBit(0) < DAY * 7) covering.clear();
        return covering;
    }

    private void coverWeek(BitSet week) {
        for (int day = 0; day < 7; day++) {
            if ((days & (1 << day)) == 0) continue;
            int start = day * DAY + startMinute;
            int end = start + Math.min(DAY * 7, requestedDuration());
            week.set(start, Math.min(end, DAY * 7));
            if (end > DAY * 7) week.set(0, end - DAY * 7);
        }
    }

    static class Window {
        final Rule rule;
        final long start;
        final long end;
        final long elapsedEnd;

        String key() {
            return rule.id + "/" + (rule.quick() ? rule.from : start);
        }

        // The session alone is not enough. A double tap must not extend the new deadline.
        String extensionToken() {
            return key() + "/" + rule.timer.boot + "/" + elapsedEnd;
        }

        Window(Rule rule, long start, long end) {
            this(rule, start, end, 0L);
        }

        Window(Rule rule, long start, long end, long elapsedEnd) {
            this.rule = rule;
            this.start = start;
            this.end = end;
            this.elapsedEnd = elapsedEnd;
        }
    }

    static final class Extension {
        final String token;
        final Rule updated;
        final long unlock;
        final boolean needsConfirmation;
        private final long expires;
        private final ZoneId zone;

        Extension(Window quick, long now, long elapsed, ZoneId zone, long duration, long before, long after) {
            token = quick.extensionToken();
            updated = quick.rule.copy();
            updated.timer = TimedDeadline.start(quick.rule.timer.boot, elapsed, now, duration);
            updated.to = updated.timer.wallEnd;
            unlock = after;
            needsConfirmation = after == 0 || after > before + EXTEND_BY;
            expires = elapsed + MINUTE;
            this.zone = zone;
        }

        boolean current(String activeToken, long elapsed) {
            return token.equals(activeToken) && elapsed < expires;
        }

        boolean approvedBy(Extension reviewed, long elapsed) {
            if (reviewed == null) return !needsConfirmation;
            return reviewed.current(token, elapsed)
                    && zone.equals(reviewed.zone) && unlock == reviewed.unlock;
        }
    }

    static class State {
        final List<Window> active = new ArrayList<>();
        final List<Window> upcoming = new ArrayList<>();
        Window nextStart;

        Window latestActive() {
            Window latest = null;
            for (Window window : active) {
                if (latest == null || window.start > latest.start) latest = window;
            }
            return latest;
        }
        long next = Long.MAX_VALUE;
        long nextWall = Long.MAX_VALUE;
        long nextElapsed = Long.MAX_VALUE;

        long activeEnd() {
            long end = 0L;
            for (Window window : active) end = Math.max(end, window.end);
            return end;
        }

        Window quickLock() {
            for (Window window : active) {
                if (window.rule.quick() && !window.rule.test && window.rule.timer != null) return window;
            }
            return null;
        }

        Extension quickExtension(long now, long elapsed, ZoneId zone) {
            Window quick = quickLock();
            if (quick == null || quick.elapsedEnd <= elapsed) return null;
            long remaining = quick.elapsedEnd - elapsed;
            long duration = Math.min(remaining + EXTEND_BY, MAX_LOCK_MINUTES * MINUTE);
            if (duration <= remaining) return null;
            long before = releaseAfter(activeEnd(), now, zone).end;
            long after = releaseAfter(now + duration, now, zone).end;
            return new Extension(quick, now, elapsed, zone, duration, before, after);
        }

        private List<Window> orderedUpcoming() {
            List<Window> ordered = new ArrayList<>(upcoming);
            ordered.sort(java.util.Comparator.comparingLong(window -> window.start));
            return ordered;
        }

        // A reminder belongs to the first window after a real gap, even if the
        // schedules were saved out of order. Keep each actual alarm independent.
        List<Window> reminderStarts() {
            List<Window> starts = new ArrayList<>();
            long covered = activeEnd();
            for (Window window : orderedUpcoming()) {
                if (window.start > covered) starts.add(window);
                covered = Math.max(covered, window.end);
            }
            return starts;
        }

        Release releaseAfter(long initialEnd, long start, ZoneId zone) {
            long end = initialEnd;
            Window extension = null;
            for (Window window : active) {
                if (window.end > end) {
                    end = window.end;
                    extension = window;
                }
            }
            for (Window window : orderedUpcoming()) {
                if (window.start > end) break;
                if (window.end > end) {
                    end = window.end;
                    extension = window;
                }
            }
            // A multi-day timer can reach the usual preview boundary before a
            // weekly schedule extends it. Upcoming occurrences cover fourteen days.
            int previewDays = initialEnd - start > DAY * MINUTE ? 14 : 7;
            long horizon = Instant.ofEpochMilli(start).atZone(zone).plusDays(previewDays).toInstant().toEpochMilli();
            return new Release(end > horizon ? 0L : end, extension);
        }

        void consider(Window window, long now) {
            if (window.start >= window.end || window.end <= now
                    || window.start < window.rule.skippedThrough) {
                return;
            }
            long boundary = window.start;
            if (window.start <= now) {
                active.add(window);
                boundary = window.end;
            } else if (!window.rule.quick()) {
                upcoming.add(window);
                if (nextStart == null || window.start < nextStart.start) nextStart = window;
            }
            next = Math.min(next, boundary);
            nextWall = Math.min(nextWall, boundary);
        }
    }

    static State at(List<Rule> rules, long now, ZoneId zone) {
        return at(rules, now, 0L, -1, zone);
    }

    static State at(List<Rule> rules, long now, long elapsed, int boot, ZoneId zone) {
        State state = new State();
        LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        for (Rule rule : rules) {
            if (!rule.enabled) continue;
            if (rule.quick() && rule.timer != null) {
                long remaining = rule.timer.remaining(boot, elapsed, now);
                if (remaining > 0) {
                    state.active.add(new Window(rule, now, now + remaining, elapsed + remaining));
                    state.next = Math.min(state.next, now + remaining);
                    state.nextElapsed = Math.min(state.nextElapsed, elapsed + remaining);
                }
                continue;
            }
            if (!rule.repeats()) {
                state.consider(new Window(rule, rule.from, rule.to), now);
                continue;
            }
            for (int offset = -2; offset <= 14; offset++) {
                LocalDate day = today.plusDays(offset);
                if ((rule.days & (1 << (day.getDayOfWeek().getValue() - 1))) == 0) continue;
                long start = atMinute(day, rule.startMinute, zone);
                long end;
                if (rule.durationMinutes > 0) {
                    end = start + rule.durationMinutes * MINUTE;
                } else {
                    LocalDate endDay = rule.endsNextDay() ? day.plusDays(1) : day;
                    end = atMinute(endDay, rule.endMinute, zone);
                }
                state.consider(new Window(rule, start, end), now);
            }
        }
        return state;
    }

    static final class Release {
        // Zero means there is no gap within seven days.
        final long end;
        final Window extension;

        Release(long end, Window extension) {
            this.end = end;
            this.extension = extension;
        }
    }

    static long finalRelease(List<Rule> rules, Window occurrence, long now, long elapsed, int boot, ZoneId zone) {
        long start = Math.max(now, occurrence.start);
        return at(rules, start, elapsed + (start - now), boot, zone)
                .releaseAfter(occurrence.end, start, zone).end;
    }

    static long atMinute(LocalDate day, int minute, ZoneId zone) {
        return day.atTime(minute / 60, minute % 60).atZone(zone).toInstant().toEpochMilli();
    }
}

package com.focuslock.app;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Read-only projections. Use the same local-time and elapsed-time rules as enforcement. */
final class LockPreview {
    private LockPreview() {}

    record Overlap(long firstHardStart, long unlock) {}

    // Project from the added interval, even if earlier extensions put it weeks in the future.
    // An exact hand-off at the Soft Lock deadline also prevents use of the phone.
    static Overlap soft(List<Rule> rules, long now, long elapsed, int boot, ZoneId zone,
                        long from, long end) {
        List<Rule> real = new ArrayList<>();
        for (Rule rule : rules) if (!rule.test) real.add(rule);
        Rule.State start = Rule.at(real, from, elapsed + (from - now), boot, zone);
        long first = start.active.isEmpty() ?
                (start.nextStart == null ? Long.MAX_VALUE : start.nextStart.start) :
                start.active.stream().mapToLong(w -> w.start).min().orElse(from);
        if (first > end) return new Overlap(0, end);
        Rule.State last = Rule.at(real, end, elapsed + (end - now), boot, zone);
        return new Overlap(first, last.releaseAfter(end, end, zone).end);
    }

    record Run(long start, long end) {}

    // Find the longest connected run containing a draft start over a full local week.
    // Keep a second week of windows for a run that crosses Sunday or the preview boundary.
    static Run schedule(List<Rule> saved, Rule draft, long now, long elapsed, int boot, ZoneId zone) {
        if (!draft.enabled || !draft.repeats()) return null;
        List<Rule> rules = new ArrayList<>();
        for (Rule r : saved) if (!r.id.equals(draft.id) && !r.test) rules.add(r);
        rules.add(draft);
        Rule.State state = Rule.at(rules, now, elapsed, boot, zone);
        List<Rule.Window> windows = new ArrayList<>(state.active);
        windows.addAll(state.upcoming);
        windows.sort(Comparator.comparingLong(w -> w.start));
        long week = Instant.ofEpochMilli(now).atZone(zone).plusWeeks(1).toInstant().toEpochMilli();
        long horizon = Instant.ofEpochMilli(now).atZone(zone).plusWeeks(2).toInstant().toEpochMilli();
        Run longest = null;
        for (int i = 0; i < windows.size();) {
            long start = Math.max(now, windows.get(i).start);
            if (start > week) break;
            long end = start;
            boolean containsDraft = false;
            boolean joinsAnother = false;
            do {
                Rule.Window w = windows.get(i++);
                if (w.rule == draft && w.start <= week) {
                    containsDraft = true;
                    joinsAnother |= w.start > start || end > w.end;
                }
                if (containsDraft && w.rule != draft && w.end > end) joinsAnother = true;
                end = Math.max(end, w.end);
            } while (i < windows.size() && windows.get(i).start <= end);
            if (!containsDraft || (!joinsAnother && draft.requestedDuration() < Rule.DAY)) continue;
            if (end > horizon) return new Run(start, 0);
            if (longest == null || end - start > longest.end - longest.start) longest = new Run(start, end);
        }
        return longest;
    }
}

package com.focuslock.app;

import java.util.ArrayDeque;

/** Bounded, opt-in test diagnostics. Never accept node text, page titles or URLs. */
final class TestTrace {
    private final ArrayDeque<String> entries = new ArrayDeque<>();
    private final long start;
    private String last;
    TestTrace(long start) { this.start = start; }

    void add(long now, String pkg, int window, boolean blocked, String reason) {
        if (now < start || now - start >= Rule.MINUTE) return;
        String line = (blocked ? "Blocked" : "Allowed") + " #" + window + "  " + reason + "\n" + pkg;
        if (line.equals(last)) return;
        if (entries.size() >= 50) entries.removeFirst();
        entries.addLast((now - start) / 1000 + "s  " + line);
        last = line;
    }

    boolean expired(long now) { return now - start >= 11 * Rule.MINUTE; }

    String report() {
        if (entries.isEmpty()) return "No app transitions recorded.";
        return String.join("\n\n", entries);
    }
}

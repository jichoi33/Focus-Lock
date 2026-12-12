package com.focuslock.app;

import java.util.ArrayDeque;

/** Bounded, opt-in diagnostics. Never accept node text, page titles or URLs. */
final class TestTrace {
    enum Decision {
        ALLOWED("Allowed"), BLOCKED("Blocked"), WAITING("Waiting"), HOME("Home requested");
        final String label;
        Decision(String label) { this.label = label; }
    }
    private final ArrayDeque<String> entries = new ArrayDeque<>();
    private final long start;
    final boolean live;
    private boolean stopped;
    private String last;
    TestTrace(long start, boolean live) {
        this.start = start;
        this.live = live;
    }

    void add(long now, String pkg, int window, Decision decision, String reason) {
        if (secondsLeft(now) == 0) return;
        String line = decision.label + " #" + window + "  " + reason;
        if (!live) line += "\n" + pkg;
        if (line.equals(last)) return;
        if (entries.size() >= 50) entries.removeFirst();
        entries.addLast((now - start) / 1000 + "s  " + line);
        last = line;
    }

    void stop() { stopped = true; }

    int secondsLeft(long now) {
        long remaining = Rule.MINUTE - (now - start);
        return stopped || now < start || remaining <= 0 ? 0 : (int) ((remaining + 999) / 1000);
    }

    boolean expired(long now) { return now - start >= 11 * Rule.MINUTE; }

    String report() {
        if (entries.isEmpty()) return "No app transitions recorded.";
        return String.join("\n\n", entries);
    }
}

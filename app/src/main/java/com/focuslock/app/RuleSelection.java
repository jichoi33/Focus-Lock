package com.focuslock.app;

import java.util.HashSet;
import java.util.Set;

final class RuleSelection {
    private RuleSelection() {}

    static Set<String> toggleApps(Set<String> selected, Set<String> visible, boolean searching) {
        Set<String> changed = new HashSet<>(selected);
        if (!selected.containsAll(visible)) changed.addAll(visible);
        else if (searching) changed.removeAll(visible);
        else changed.clear(); // Includes old selections no longer listed by the launcher.
        return changed;
    }

    // Report only valid addresses that narrow the user's intent to a particular page.
    static String pageDomain(String line) {
        String value = line.trim();
        int start = value.startsWith("//") ? 2 : 0;
        if (value.regionMatches(true, 0, "https://", 0, 8)) start = 8;
        else if (value.regionMatches(true, 0, "http://", 0, 7)) start = 7;
        for (int i = start; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '?' || c == '#' || (c == '/' && i + 1 < value.length())) {
                return BlockRules.domain(value);
            }
        }
        return "";
    }
}

package com.focuslock.app;

import java.util.Set;

public final class RuleSelectionTest {
    public static void main(String[] args) {
        Set<String> stored = Set.of("alpha", "beta", "missing");
        Set<String> installed = Set.of("alpha", "beta");
        check(RuleSelection.toggleApps(stored, installed, false).isEmpty(), "clear stale selections");
        check(RuleSelection.toggleApps(stored, Set.of("alpha"), true).equals(Set.of("beta", "missing")),
                "deselect only matching results");
        check(RuleSelection.toggleApps(Set.of("missing"), installed, false).equals(stored),
                "select all preserves earlier choices");
        check(RuleSelection.toggleApps(stored, Set.of("missing"), true).equals(installed),
                "clear a missing app via selected search");
        check(RuleSelection.pageDomain(" https://www.youtube.com/shorts/example ").equals("youtube.com"),
                "path preview uses the actual rule");
        check(RuleSelection.pageDomain("youtube.com/watch?v=1").equals("youtube.com"), "bare page");
        check(RuleSelection.pageDomain("//example.com#part").equals("example.com"), "fragment");
        check(RuleSelection.pageDomain("HTTPS://www.example.com?q=text").equals("example.com"), "query");
        check(RuleSelection.pageDomain("example.com").isEmpty(), "ordinary domain");
        check(RuleSelection.pageDomain("https://example.com/").isEmpty(), "root address");
        check(RuleSelection.pageDomain("https://name@example.com/page").isEmpty(), "invalid page");
        System.out.println("App selection and website preview assertions passed");
    }

    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
    }
}

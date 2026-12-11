package com.focuslock.app;

import java.net.IDN;
import java.net.URI;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

final class BlockRules {
    static final String SAMSUNG_INTERNET = "com.sec.android.app.sbrowser";
    static final String GEMINI = "com.google.android.apps.bard";
    static final String GOOGLE = "com.google.android.googlequicksearchbox";
    private static final Pattern DISPLAY_PADDING = Pattern.compile("^[\\s\\p{Cf}]+|[\\s\\p{Cf}]+$");

    private BlockRules() {}

    static boolean appBlocked(String id, boolean allowlist, Set<String> selection, Set<String> essentials) {
        if (id.isEmpty() || essentials.contains(id)) return false;
        return allowlist != selection.contains(id);
    }

    static final class GeminiWindows {
        private static final String GEMINI_ACTIVITY_PREFIX =
                "com.google.android.apps.search.assistant.surfaces.voice.robin.";
        private static final long HANDOFF_MS = 2500L;
        private record Surface(String activity, boolean gemini, boolean companion) {}
        private final Map<Integer, Surface> windows = new HashMap<>();
        private int foregroundGemini = -1;
        private long lastGeminiClick = -1L;

        static boolean geminiActivity(String className) {
            return className.startsWith(GEMINI_ACTIVITY_PREFIX) && className.endsWith("Activity");
        }

        void recordActivity(int window, String activity, boolean standalone, long now) {
            if (window < 0) return;
            if (geminiActivity(activity)) {
                windows.put(window, new Surface(activity, true, false));
                lastGeminiClick = -1L;
                return;
            }
            Surface previous = windows.get(window);
            boolean keepCompanion = previous != null && previous.companion && previous.activity.equals(activity);
            boolean recentClick = lastGeminiClick >= 0 && now >= lastGeminiClick && now - lastGeminiClick <= HANDOFF_MS;
            boolean companion = !standalone && (keepCompanion || recentClick);
            if (!companion) leaveGemini();
            lastGeminiClick = -1L;
            windows.put(window, new Surface(activity, false, companion));
        }

        void observeForeground(int window, boolean allowed, boolean geminiApp) {
            if (!allowed) {
                leaveGemini();
                return;
            }
            foregroundGemini = geminiApp || isGemini(window) ? window : -1;
        }

        void clicked(int window, long now) {
            if (window >= 0 && window == foregroundGemini) lastGeminiClick = now;
        }

        boolean allows(int window, int attachedTo) {
            Surface surface = windows.get(window);
            if (surface != null) return surface.gemini || surface.companion;
            Surface parent = windows.get(attachedTo);
            return parent != null && (parent.gemini || parent.companion);
        }

        boolean recognized(int window) {
            return windows.containsKey(window);
        }

        void forget(int window) {
            windows.remove(window);
            if (window == foregroundGemini) foregroundGemini = -1;
        }

        void leaveGemini() {
            foregroundGemini = -1;
            lastGeminiClick = -1L;
            windows.values().removeIf(surface -> surface.companion);
        }

        void clear() {
            leaveGemini();
            windows.clear();
        }

        private boolean isGemini(int window) {
            Surface surface = windows.get(window);
            return surface != null && surface.gemini;
        }
    }

    static boolean customTabActivity(String name) {
        return name.endsWith(".CustomTabActivity") || name.endsWith(".CustomTabsActivity")
                || name.endsWith(".TranslucentCustomTabActivity") || name.endsWith(".ExternalAppBrowserActivity");
    }

    static Set<String> tightenedApps(boolean allowlist, Set<String> current, Set<String> apps) {
        Set<String> next = new HashSet<>(current);
        if (allowlist) next.removeAll(apps);
        else next.addAll(apps);
        return next;
    }

    static boolean blockUnreadableBrowser(String id, boolean strict) {
        // Samsung Internet can omit the address bar from its accessibility tree during normal use.
        return strict && !SAMSUNG_INTERNET.equals(id);
    }

    static String domain(String input) {
        if (input == null) return "";
        String value = input.trim();
        if (value.isEmpty() || value.startsWith("/") && !value.startsWith("//")) return "";
        if (!value.startsWith("//") && !value.contains("://")) value = "//" + value;
        try {
            URI uri = URI.create(value);
            if (uri.getScheme() != null && !uri.getScheme().equalsIgnoreCase("https")
                    && !uri.getScheme().equalsIgnoreCase("http")) return "";
            String authority = uri.getRawAuthority();
            if (authority == null || authority.contains("@") || authority.contains("%")) return "";
            String host = authority.replaceFirst(":[0-9]+$", "").replaceFirst("\\.$", "");
            host = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
            if (host.startsWith("www.")) host = host.substring(4);
            return host.contains(".") && host.length() <= 253 ? host : "";
        } catch (IllegalArgumentException invalid) {
            return "";
        }
    }

    static String browserDomain(CharSequence text) {
        if (text == null) return "";
        String value = DISPLAY_PADDING.matcher(text).replaceAll("");
        int authorityStart = 0;
        if (value.startsWith("//")) authorityStart = 2;
        else if (value.regionMatches(true, 0, "https://", 0, 8)) authorityStart = 8;
        else if (value.regionMatches(true, 0, "http://", 0, 7)) authorityStart = 7;
        // The toolbar may display a decoded path or omit part of it. Only parse the origin.
        for (int end = authorityStart; end < value.length(); end++) {
            char character = value.charAt(end);
            if (character == '/' || character == '?' || character == '#') {
                return domain(value.substring(0, end));
            }
        }
        return domain(value);
    }

    static boolean matches(String host, Set<String> blocked) {
        for (String domain : blocked) {
            if (host.equals(domain) || host.endsWith("." + domain)) return true;
        }
        return false;
    }
}

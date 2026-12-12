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
        private static final long MENU_TRANSITION_MS = 1000L;
        private enum Kind { GEMINI, GOOGLE, COMPANION, POPUP, ATTACHED, RESTORED }
        private record Surface(String activity, Kind kind, int origin) {
            boolean allowed() { return kind != Kind.GOOGLE; }
            boolean popup() { return kind == Kind.POPUP || kind == Kind.ATTACHED || kind == Kind.RESTORED; }
        }
        private final Map<Integer, Surface> windows = new HashMap<>();
        // A previous link is a hint only. It never grants access without a visible Gemini base.
        private final Map<Integer, Integer> suspendedMenus = new HashMap<>();
        private int foregroundGemini = -1;
        private long lastGeminiClick = -1L;
        private long geminiWindowHiddenAt = -1L;

        static boolean geminiActivity(String className) {
            return className.startsWith(GEMINI_ACTIVITY_PREFIX) && className.endsWith("Activity");
        }

        static boolean menuClass(String name) {
            return name.equals("android.widget.PopupWindow")
                    || name.endsWith(".PopupDecorView") || name.endsWith(".ListPopupWindow")
                    || name.equals("android.app.Dialog") || name.endsWith(".AlertDialog")
                    || name.equals("androidx.compose.ui.window.PopupLayout")
                    || name.equals("androidx.compose.ui.window.DialogWrapper")
                    || name.startsWith("com.google.android.libraries.onegoogle.accountmenu.");
        }

        boolean recordMenu(int window, String className, long now) {
            // A modal menu can hide its underlying Gemini window from accessibility.
            boolean openingMenu = geminiWindowHiddenAt >= 0 && now >= geminiWindowHiddenAt
                    && now - geminiWindowHiddenAt <= MENU_TRANSITION_MS;
            if (!menuClass(className)) return false;
            Surface known = windows.get(window);
            // Account menus can announce their Activity more than once.
            if (known != null) return known.popup();
            return (foregroundGemini >= 0 || openingMenu) && addPopup(window, className, foregroundGemini, Kind.POPUP);
        }

        boolean recordPopup(int window, String className) {
            return foregroundGemini >= 0 && addPopup(window, className, foregroundGemini, Kind.POPUP);
        }

        boolean recordAttached(int window, int parent, String className) {
            Surface origin = windows.get(parent);
            if (origin == null || !origin.allowed() || parent == window) return false;
            if (foregroundGemini != parent && !sameChain(parent)) return false;
            return addPopup(window, className, parent, Kind.ATTACHED);
        }

        void screenLocked() {
            // Keep the IDs of the current menu chain, without retaining click or handoff permissions.
            int id = foregroundGemini;
            for (int i = 0; i < windows.size() && id >= 0; i++) {
                Surface s = windows.get(id);
                if (s == null || !s.popup() || s.origin < 0) break;
                suspendedMenus.put(id, s.origin);
                id = s.origin;
            }
            resetForeground();
        }

        boolean restoreMenu(int window, String className, int base, String basePackage,
                            String baseClass, boolean attached) {
            if (window < 0 || base < 0 || window == base || windows.containsKey(window)) return false;
            if (!attached && suspendedMenus.getOrDefault(window, -1) != base) return false;
            Surface known = windows.get(base);
            if (known != null && !known.allowed()) return false;
            if (GEMINI.equals(basePackage)) {
                windows.put(base, new Surface(GEMINI, Kind.GEMINI, -1));
            } else if (GOOGLE.equals(basePackage)) {
                if (geminiActivity(baseClass)) windows.put(base, new Surface(baseClass, Kind.GEMINI, -1));
                else if (known == null || known.kind != Kind.GEMINI || !geminiActivity(known.activity)) return false;
            } else return false;
            suspendedMenus.remove(window);
            return addPopup(window, className, base, attached ? Kind.ATTACHED : Kind.RESTORED);
        }

        private boolean sameChain(int parent) {
            int id = foregroundGemini;
            for (int i = 0; i < windows.size() && id >= 0; i++) {
                Surface current = windows.get(id);
                if (current == null || !current.popup()) break;
                id = current.origin;
                if (id == parent) return true;
            }
            return false;
        }

        String describe(int window) {
            Surface s = windows.get(window);
            if (s == null) return "Google window, no verified link";
            return switch (s.kind) {
                case GEMINI -> "Gemini";
                case GOOGLE -> "Google activity, separate";
                case COMPANION -> "Gemini feature";
                case POPUP -> s.origin >= 0 ? "Gemini menu from #" + s.origin : "Gemini modal";
                case ATTACHED -> "Gemini menu attached to #" + s.origin;
                case RESTORED -> "Gemini menu restored over #" + s.origin;
            };
        }

        private boolean addPopup(int window, String className, int origin, Kind kind) {
            if (window < 0 || windows.containsKey(window)) return false;
            windows.put(window, new Surface(className, kind, origin));
            geminiWindowHiddenAt = -1L;
            return true;
        }

        boolean foregroundGeminiIs(int window) {
            return window >= 0 && window == foregroundGemini;
        }

        void recordActivity(int window, String activity, boolean standalone, long now) {
            if (window < 0) return;
            if (geminiActivity(activity)) {
                windows.put(window, new Surface(activity, Kind.GEMINI, -1));
                lastGeminiClick = -1L;
                return;
            }
            Surface previous = windows.get(window);
            boolean keepCompanion = previous != null && previous.kind == Kind.COMPANION && previous.activity.equals(activity);
            boolean recentClick = lastGeminiClick >= 0 && now >= lastGeminiClick && now - lastGeminiClick <= HANDOFF_MS;
            boolean companion = !standalone && (keepCompanion || recentClick);
            if (!companion) leaveGemini();
            lastGeminiClick = -1L;
            windows.put(window, new Surface(activity, companion ? Kind.COMPANION : Kind.GOOGLE, -1));
        }

        void observeForeground(int window, boolean allowed, boolean geminiApp) {
            if (!allowed) {
                leaveGemini();
                return;
            }
            if (geminiApp && window >= 0) windows.put(window, new Surface(GEMINI, Kind.GEMINI, -1));
            Surface surface = windows.get(window);
            foregroundGemini = surface != null && surface.allowed() ? window : -1;
        }

        void clicked(int window, long now) {
            // A companion can present a menu but cannot authorize arbitrary further activities.
            if (window < 0 || window != foregroundGemini) return;
            Surface source = windows.get(window);
            if (source != null && source.kind != Kind.COMPANION) lastGeminiClick = now;
        }

        boolean allows(int window, int attachedTo) {
            Surface surface = windows.get(window);
            if (surface != null) return surface.allowed();
            Surface parent = windows.get(attachedTo);
            return parent != null && parent.allowed();
        }

        boolean recognized(int window) {
            return windows.containsKey(window);
        }

        void forget(int window, long now) {
            windows.remove(window);
            suspendedMenus.remove(window);
            suspendedMenus.values().removeIf(id -> id == window);
            if (foregroundGeminiIs(window)) {
                foregroundGemini = -1;
                geminiWindowHiddenAt = now;
            }
        }

        void leaveGemini() {
            suspendedMenus.clear();
            resetForeground();
        }

        private void resetForeground() {
            foregroundGemini = -1;
            geminiWindowHiddenAt = -1L;
            lastGeminiClick = -1L;
            windows.values().removeIf(surface -> surface.kind == Kind.COMPANION || surface.popup());
        }

        void clear() {
            leaveGemini();
            windows.clear();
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

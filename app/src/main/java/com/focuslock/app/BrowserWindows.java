package com.focuslock.app;

import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Browser window identity and address-bar extraction. No navigation or blocking side effects. */
final class BrowserWindows {
    private static final Set<String> CHROMIUM = new HashSet<>(Arrays.asList(
            "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
            "com.brave.browser", "com.brave.browser_beta", "com.microsoft.emmx", "org.chromium.chrome"));
    private static final Set<String> FIREFOX = new HashSet<>(Arrays.asList(
            "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.fennec_fdroid"));
    private static final Set<String> LOCAL_PAGES = new HashSet<>(Arrays.asList(
            "about:blank", "about:newtab", "about:home", "chrome://newtab", "chrome://newtab/",
            "chrome-native://newtab", "chrome-native://newtab/", "edge://newtab", "edge://newtab/"));
    private static final int FIREFOX_SCAN_LIMIT = 96;
    private String customTabPackage = "";
    private int customTabWindow = -1;
    private Set<String> detectedBrowsers;
    static final class Address {
        static final Address UNKNOWN = new Address("");
        static final Address EDITING = new Address("");
        static final Address LOCAL = new Address("");
        final String domain;

        Address(String domain) {
            this.domain = domain;
        }
    }

    void reset(Set<String> browsers) {
        detectedBrowsers = browsers;
        customTabWindow = -1;
        customTabPackage = "";
    }

    void observe(int windowId, String id) {
        if (windowId != customTabWindow || !id.equals(customTabPackage)) customTabWindow = -1;
    }

    boolean ownsTab(int window) {
        return window >= 0 && customTabWindow == window;
    }

    void onActivity(AccessibilityEvent event, String owner) {
        String activity = String.valueOf(event.getClassName());
        if (browser(owner) && activity.endsWith("Activity")) {
            customTabWindow = BlockRules.customTabActivity(activity) ? event.getWindowId() : -1;
            customTabPackage = owner;
        }
    }

    boolean browser(String id) {
        return CHROMIUM.contains(id) || FIREFOX.contains(id) || BlockRules.SAMSUNG_INTERNET.equals(id)
                || detectedBrowsers.contains(id);
    }

    boolean customTab(AccessibilityNodeInfo root, String id) {
        // Match browser-owned custom tab controls, never a generic address bar or page content.
        if (customTabWindow >= 0 && root.getWindowId() == customTabWindow && id.equals(customTabPackage)) return true;
        boolean recognized = hasVisibleView(root, id, "custom_tabs_toolbar")
                || hasVisibleView(root, id, "custom_tabs_close_button")
                || hasVisibleView(root, id, "mozac_feature_customtabs_close");
        if (recognized) {
            customTabWindow = root.getWindowId();
            customTabPackage = id;
        }
        return recognized;
    }

    Address browserAddress(AccessibilityNodeInfo root, String id) {
        if (CHROMIUM.contains(id)) {
            Address address = findAddress(root, id, "url_bar");
            if (address == Address.UNKNOWN && hasVisibleView(root, id, "search_box_text")) return Address.LOCAL;
            return address;
        }
        if (FIREFOX.contains(id)) {
            Address address = findAddress(root, id, "mozac_browser_toolbar_url_view", "mozac_browser_toolbar_edit_url_view");
            return address == Address.UNKNOWN ? findFirefoxAddress(root, id) : address;
        }
        if (BlockRules.SAMSUNG_INTERNET.equals(id)) {
            return findAddress(root, id, "location_bar_edit_text", "url_bar");
        }
        return Address.UNKNOWN;
    }

    private boolean hasVisibleView(AccessibilityNodeInfo root, String id, String resource) {
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id + ":id/" + resource);
        boolean found = false;
        for (AccessibilityNodeInfo node : nodes) {
            found |= node.isVisibleToUser();
            node.recycle();
        }
        return found;
    }

    private Address findAddress(AccessibilityNodeInfo root, String id, String... resources) {
        Address result = Address.UNKNOWN;
        for (String resource : resources) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id + ":id/" + resource);
            for (AccessibilityNodeInfo node : nodes) {
                if (result == Address.UNKNOWN || result == Address.EDITING) {
                    Address address = readAddress(node);
                    if (address != Address.UNKNOWN) result = address;
                }
                node.recycle();
            }
            if (result != Address.UNKNOWN && result != Address.EDITING) return result;
        }
        return result;
    }

    private Address findFirefoxAddress(AccessibilityNodeInfo root, String id) {
        // Firefox's Compose toolbar exposes virtual accessibility nodes with test-tag IDs.
        ArrayDeque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(AccessibilityNodeInfo.obtain(root));
        int collected = 1;
        try {
            while (!pending.isEmpty()) {
                AccessibilityNodeInfo node = pending.remove();
                try {
                    String type = String.valueOf(node.getClassName());
                    if ("android.webkit.WebView".equals(type) || "org.mozilla.geckoview.GeckoView".equals(type)) continue;
                    String viewId = node.getViewIdResourceName();
                    if ("ADDRESSBAR_URL".equals(viewId) || (id + ":id/ADDRESSBAR_URL").equals(viewId)
                            || "ADDRESSBAR_URL_BOX".equals(viewId) || (id + ":id/ADDRESSBAR_URL_BOX").equals(viewId)) {
                        Address address = readAddress(node);
                        if (address != Address.UNKNOWN) return address;
                    }
                    for (int i = 0; i < node.getChildCount() && collected < FIREFOX_SCAN_LIMIT; i++) {
                        AccessibilityNodeInfo child = node.getChild(i);
                        if (child != null) {
                            pending.add(child);
                            collected++;
                        }
                    }
                } finally {
                    node.recycle();
                }
            }
            return Address.UNKNOWN;
        } finally {
            for (AccessibilityNodeInfo node : pending) node.recycle();
        }
    }

    private Address readAddress(AccessibilityNodeInfo node) {
        if (!node.isVisibleToUser()) return Address.UNKNOWN;
        if (node.isEditable() && node.isFocused()) return Address.EDITING;
        CharSequence value = node.getText();
        if (value == null || node.isShowingHintText()) return Address.UNKNOWN;
        if (LOCAL_PAGES.contains(value.toString().trim())) return Address.LOCAL;
        String domain = BlockRules.browserDomain(value);
        return domain.isEmpty() ? Address.UNKNOWN : new Address(domain);
    }
}

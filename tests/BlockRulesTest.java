package com.focuslock.app;

import java.util.Collections;
import java.util.Set;

public final class BlockRulesTest {
    public static void main(String[] args) {
        equals("youtube.com", BlockRules.domain(" HTTPS://WWW.YouTube.Com:443/watch?v=1 "));
        equals("m.youtube.com", BlockRules.domain("m.youtube.com/shorts"));
        equals("xn--3e0b707e.kr", BlockRules.domain("한국.kr"));
        equals("reddit.com", BlockRules.domain("reddit.com.:8443/path"));
        equals("", BlockRules.domain("https://youtube.com@elsewhere.com/"));
        equals("", BlockRules.domain("file:///youtube.com/"));
        equals("", BlockRules.domain("*.youtube.com"));
        equals("", BlockRules.domain("/youtube.com"));

        Set<String> target = Collections.singleton("youtube.com");
        check(BlockRules.matches("youtube.com", target), "exact domain");
        check(BlockRules.matches("a.m.youtube.com", target), "nested subdomain");
        check(!BlockRules.matches("notyoutube.com", target), "suffix requires dot boundary");
        check(!BlockRules.matches("youtube.com.example.com", target), "not substring matching");
        check(!BlockRules.matches("", target), "empty host");
        check(BlockRules.appBlocked(BlockRules.GOOGLE, true, Set.of(BlockRules.GEMINI), Set.of()),
                "selecting Gemini does not allow the Google package");
        check(!BlockRules.appBlocked(BlockRules.GOOGLE, true, Set.of(BlockRules.GOOGLE), Set.of()),
                "Google can still be explicitly selected");
        check(BlockRules.appBlocked(BlockRules.GOOGLE, false, Set.of(BlockRules.GOOGLE), Set.of()),
                "explicit Blocklist restrictions still apply");
        var tools = new java.util.HashSet<String>();
        String care = "com.samsung.android.lool";
        String capture = "com.samsung.android.app.smartcapture";
        String clipboard = "com.samsung.android.clipboarduiservice";
        String browser = "com.sec.android.app.sbrowser";
        SystemTools.addVerified(tools, Set.of(care, capture, clipboard, browser, BlockRules.GOOGLE)::contains);
        check(tools.equals(Set.of(care, capture, clipboard)), "system installation alone does not allow an app");
        for (String id : tools) check(!BlockRules.appBlocked(id, true, Set.of(), tools), "verified Galaxy tool");
        check(BlockRules.appBlocked("com.samsung.android.sm", true, Set.of(), tools), "unverified tool");
        check(BlockRules.appBlocked(browser, true, Set.of(), tools), "standalone browser");
        check(BlockRules.separateGemini(true, Set.of(BlockRules.GEMINI)), "Gemini alone allowed");
        check(BlockRules.separateGemini(false, Set.of(BlockRules.GOOGLE)), "Google blocked in session or break");
        for (boolean list : new boolean[]{true, false}) {
            check(!BlockRules.separateGemini(list, Set.of()), "same default rule");
            check(!BlockRules.separateGemini(list, Set.of(BlockRules.GEMINI, BlockRules.GOOGLE)), "same explicit rule");
        }
        var gemini = new BlockRules.GeminiWindows();
        check(gemini.inspectTitle(1, "Gemini"), "restored Gemini without activity event");
        gemini.observeForeground(1, true, false);
        check(gemini.recordMenu(2, "android.app.Dialog", 50), "restored Gemini owns dialogs");
        check(!gemini.inspectTitle(1, "Gemini - Google Search"), "search query is not a Gemini title");
        check(!gemini.allows(1, -1) && !gemini.allows(2, -1), "changed title revokes window and dialog");
        check(gemini.inspectTitle(1, "Google Gemini"), "full app title");
        gemini.recordActivity(1, BlockRules.GOOGLE + ".SearchActivity", true, 70);
        check(!gemini.inspectTitle(1, "Gemini") && !gemini.allows(1, -1), "search supersedes title");
        gemini.clear();
        String main = "com.google.android.apps.search.assistant.surfaces.voice.robin.main.MainActivity";
        String feature = "com.google.android.apps.search.assistant.surfaces.voice.robin.feature.FeatureActivity";
        String search = BlockRules.GOOGLE + ".SearchActivity";
        String helper = "com.google.android.apps.search.FeatureActivity";
        check(BlockRules.GeminiWindows.geminiActivity(main), "Google-hosted Gemini activity is recognized");
        check(BlockRules.GeminiWindows.geminiActivity(feature), "Gemini features can use other screens");
        check(!BlockRules.GeminiWindows.geminiActivity(search), "Google search is not Gemini");
        String frame = "android.widget.FrameLayout";
        gemini.recordActivity(70, main, false, 10);
        gemini.observeForeground(70, true, false);
        gemini.longPressed(70, 20);
        gemini.recordActivity(70, main, false, 25);
        check(gemini.recordHiddenMenu(71, frame, 30), "long press opens chat actions without a removal event");
        check(!gemini.recordHiddenMenu(72, frame, 35), "one gesture opens only one sheet");
        gemini.observeForeground(71, true, false);
        gemini.clicked(71, 2000);
        gemini.forget(71, 2010);
        gemini.recordActivity(70, main, false, 2015);
        gemini.observeForeground(70, true, false);
        check(gemini.recordHiddenMenu(72, frame, 2050), "delete confirmation after the actions close");
        gemini.observeForeground(72, true, false);
        gemini.forget(72, 2100);
        check(gemini.allows(70, -1), "conversation survives dialog dismissal");
        gemini.observeForeground(70, true, false);
        gemini.longPressed(70, 2200);
        check(!gemini.recordHiddenMenu(73, frame, 3300), "expired long press cannot authorize a window");
        gemini.longPressed(70, 3400);
        gemini.recordActivity(74, helper, false, 3500);
        check(!gemini.allows(74, -1), "long press does not authorize another Google activity");
        gemini.observeForeground(70, true, false);
        gemini.longPressed(70, 3600);
        gemini.leaveGemini();
        check(!gemini.recordHiddenMenu(75, frame, 3700), "leaving Gemini cancels a pending long press");
        gemini.clear();
        gemini.recordActivity(60, main, false, 100);
        gemini.observeForeground(60, true, false);
        check(!gemini.recordOverlay(61, frame, 59, true), "unrelated base under full screen menu");
        check(!gemini.recordOverlay(61, search, 60, true), "search is not a full screen menu");
        check(gemini.recordOverlay(61, frame, 60, true), "full screen Compose menu over Gemini");
        gemini.observeForeground(61, true, false);
        check(gemini.recordMenu(62, "com.google.android.material.bottomsheet.BottomSheetDialog", 125),
                "profile sheet from full screen menu");
        gemini.observeForeground(62, true, false);
        gemini.clicked(62, 130);
        gemini.forget(62, 140);
        check(gemini.recordHiddenMenu(63, frame, 150), "modal profile hides its source after a tap");
        check(!gemini.recordHiddenMenu(64, frame, 155), "one tap cannot authorize another popup");
        gemini.recordActivity(63, search, true, 160);
        check(!gemini.allows(63, -1), "late Search event overrides a modal");
        gemini.observeForeground(60, true, false);
        gemini.forget(60, 170);
        check(!gemini.recordHiddenMenu(65, frame, 180), "no permission from removal alone");
        gemini.clear();
        gemini.recordActivity(5, main, false, 1000);
        check(gemini.allows(5, -1), "recognized Gemini window is allowed");
        gemini.recordActivity(6, helper, false, 1010);
        check(!gemini.allows(6, -1), "separate Google window is blocked while Gemini is in the background");
        check(gemini.allows(7, 5), "a dialog attached to Gemini is allowed");
        gemini.recordActivity(7, search, true, 1030);
        check(!gemini.allows(7, 5), "an independent Google activity stays blocked");
        gemini.observeForeground(5, true, false);
        gemini.clicked(5, 1100);
        gemini.recordActivity(8, helper, false, 1150);
        check(gemini.allows(8, -1), "a Google feature opened from foreground Gemini is allowed");
        gemini.recordActivity(8, helper, false, 5000);
        check(gemini.allows(8, -1), "same feature stays allowed through activity re-announcements");
        gemini.leaveGemini();
        check(!gemini.allows(8, -1), "opening a former companion from Home does not grant access");
        gemini.observeForeground(5, true, false);
        gemini.clicked(5, 5100);
        gemini.recordActivity(9, search, true, 5150);
        check(!gemini.allows(9, -1), "standalone Google stays blocked even after a Gemini click");
        gemini.observeForeground(5, true, false);
        gemini.clicked(5, 5200);
        gemini.recordActivity(9, helper, false, 7999);
        check(!gemini.allows(9, -1), "an old click cannot allow a later Google activity");
        gemini.observeForeground(5, true, false);
        gemini.clicked(5, 8100);
        gemini.leaveGemini();
        gemini.recordActivity(9, helper, false, 8150);
        check(!gemini.allows(9, -1), "the launcher cancels an in-flight handoff");
        gemini.observeForeground(10, true, true);
        gemini.clicked(10, 8160);
        gemini.recordActivity(11, helper, false, 8170);
        check(gemini.allows(11, -1), "the Gemini package can itself open a Google feature");
        gemini.recordActivity(5, search, true, 8200);
        check(!gemini.allows(5, -1), "Google activity replaces Gemini even on the same window id");
        gemini.recordActivity(8, feature, false, 8300);
        gemini.forget(8, 8310);
        check(!gemini.allows(8, -1), "a removed window id no longer grants access");
        gemini.recordActivity(9, main, false, 8400);
        gemini.clear();
        check(!gemini.allows(9, -1), "ending a session clears recognized windows");
        gemini.recordActivity(10, main, false, 8500);
        gemini.observeForeground(10, true, false);
        check(gemini.recordMenu(11, "android.widget.PopupWindow", 8510), "overflow menu without a click event or anchor");
        check(gemini.allows(11, -1), "unanchored Gemini menu stays visible");
        gemini.observeForeground(11, true, false);
        check(gemini.recordMenu(12, "com.google.android.libraries.onegoogle.accountmenu.AccountMenuActivity", 8530),
                "profile menu can open from a foreground Gemini surface");
        check(gemini.allows(12, -1), "profile menu remains available without a new click");
        gemini.recordActivity(12, search, true, 8600);
        check(!gemini.allows(12, -1), "Google Search supersedes the menu even on the same window");
        check(!gemini.recordMenu(13, "android.app.AlertDialog", 8610), "a Google dialog cannot borrow a background Gemini window");
        gemini.observeForeground(10, true, false);
        check(gemini.recordPopup(14, "android.widget.FrameLayout"), "a floating menu inside the foreground Gemini bounds");
        gemini.leaveGemini();
        check(!gemini.allows(14, -1), "leaving Gemini revokes the floating menu");
        check(!gemini.recordPopup(14, "android.widget.FrameLayout"), "separately opening an unrecognized Google window remains blocked");
        gemini.observeForeground(10, true, false);
        check(!gemini.recordPopup(12, "android.widget.FrameLayout"), "standalone Google remains blocked even if floating");
        gemini.forget(10, 8630);
        check(gemini.recordMenu(15, "android.app.AlertDialog", 8670), "a modal menu can obscure its origin");
        gemini.observeForeground(15, true, false);
        gemini.forget(15, 8700);
        check(!gemini.recordMenu(16, "android.app.AlertDialog", 9800), "old Gemini windows cannot authorize a menu");
        gemini.clear();
        gemini.recordActivity(21, main, false, 10000);
        gemini.observeForeground(21, true, false);
        check(gemini.recordAttached(22, 21, "android.widget.FrameLayout"), "attached menu keeps a Gemini origin");
        gemini.observeForeground(22, true, false);
        check(gemini.foregroundGeminiIs(22), "attached menu remains a foreground Gemini surface");
        check(gemini.recordMenu(23, "android.app.Dialog", 10030), "nested modal inherits the attached menu");
        gemini.observeForeground(23, true, false);
        String profile = "com.google.android.libraries.onegoogle.accountmenu.AccountMenuActivity";
        check(gemini.recordMenu(24, profile, 10050), "nested profile menu");
        gemini.observeForeground(24, true, false);
        check(gemini.recordMenu(24, profile, 10100), "repeated profile event still belongs to Gemini");
        gemini.clicked(24, 10110);
        gemini.recordActivity(25, helper, false, 10150);
        check(gemini.allows(25, -1), "feature triggered by a profile click");
        gemini.observeForeground(25, true, false);
        check(gemini.recordAttached(28, 25, "Dialog"), "feature can own its own menu");
        gemini.clicked(25, 10155);
        gemini.recordActivity(29, helper, false, 10157);
        check(!gemini.allows(29, -1), "secondary Google activity cannot extend a handoff indefinitely");
        gemini.leaveGemini();
        check(!gemini.recordAttached(26, 21, "Dialog"), "background Gemini cannot allow another window");
        check(!gemini.recordMenu(24, profile, 10160), "old profile does not grant access");
        gemini.recordActivity(24, search, true, 10170);
        check(!gemini.allows(24, -1), "Google after leaving Gemini stays blocked");
        gemini.observeForeground(31, true, true);
        check(gemini.recordAttached(32, 31, "Dialog"), "Gemini package can also own menus");
        gemini.recordActivity(32, search, true, 10200);
        check(!gemini.recordMenu(32, profile, 10250), "a menu cannot overwrite a known Search window");

        gemini.clear();
        gemini.recordActivity(40, main, false, 10300);
        gemini.observeForeground(40, true, false);
        check(gemini.recordMenu(41, profile, 10301), "profile opens from Gemini");
        gemini.observeForeground(41, true, false);
        gemini.screenLocked();
        gemini.screenLocked();
        check(!gemini.allows(41, -1), "locking drops previous menu access");
        check(!gemini.recordMenu(41, profile, 10400), "a profile event alone is not proof");
        check(!gemini.restoreMenu(41, profile, 40, "other.app", "View", false), "an unrelated visible base is rejected");
        check(!gemini.restoreMenu(42, profile, 40, BlockRules.GOOGLE, "View", false), "a new unrelated popup is rejected");
        check(gemini.restoreMenu(41, profile, 40, BlockRules.GOOGLE, "View", false),
                "the same profile can return over its visible Google-hosted Gemini base");
        gemini.observeForeground(41, true, false);
        gemini.screenLocked();
        check(gemini.restoreMenu(42, "Dialog", 40, BlockRules.GOOGLE, "View", true),
                "an attached dialog may be detected before foreground Gemini after unlock");
        gemini.observeForeground(42, true, false);
        gemini.screenLocked();
        gemini.leaveGemini();
        check(!gemini.restoreMenu(42, "Dialog", 40, BlockRules.GOOGLE, "View", false),
                "launching another app revokes the old menu relationship");
        gemini.recordActivity(42, search, true, 10500);
        check(!gemini.restoreMenu(42, profile, 40, BlockRules.GOOGLE, main, true), "Search cannot be restored as a menu");
        check(!gemini.restoreMenu(44, profile, 42, BlockRules.GOOGLE, "View", true), "Search cannot act as a base");
        check(!gemini.restoreMenu(44, profile, 43, BlockRules.GOOGLE, "View", true), "unidentified Google is not Gemini");
        check(gemini.restoreMenu(44, profile, 43, BlockRules.GEMINI, "View", true), "a visible Gemini app can own a menu");
        gemini.observeForeground(44, true, false);
        gemini.screenLocked();
        gemini.forget(44, 10800);
        check(!gemini.restoreMenu(44, profile, 43, BlockRules.GEMINI, "View", false), "reused window IDs cannot restore menus");

        Set<String> selected = Collections.singleton("com.example.study");
        Set<String> essential = Collections.singleton("com.example.home");
        check(!BlockRules.appBlocked("com.example.study", true, selected, essential),
                "allowed app stays accessible");
        check(BlockRules.appBlocked("com.example.browser", true, selected, essential),
                "unlisted browser is blocked without inspecting a URL");
        check(!BlockRules.appBlocked("com.example.home", true, selected, essential),
                "home remains available");
        check(!BlockRules.appBlocked("", true, selected, essential),
                "unidentified application window does not trigger lockout");
        check(BlockRules.appBlocked("com.example.study", false, selected, essential),
                "existing blocklist remains available");
        check(!BlockRules.appBlocked("com.example.browser", false, selected, essential),
                "blocklist leaves unselected apps available");
        check(BlockRules.appBlocked("com.example.browser", true, Collections.emptySet(), essential),
                "empty allowlist restricts all non-essential apps");
        check(BlockRules.customTabActivity("org.chromium.chrome.browser.customtabs.CustomTabActivity"),
                "Chromium custom tab receives the opt-in exception");
        check(BlockRules.customTabActivity("org.mozilla.fenix.customtabs.ExternalAppBrowserActivity"),
                "Firefox external app tab is recognized");
        check(BlockRules.customTabActivity("org.chromium.chrome.browser.customtabs.TranslucentCustomTabActivity"),
                "translucent custom tab");
        check(BlockRules.customTabActivity("browser.customtabs.CustomTabsActivity"), "plural custom tabs activity");
        check(!BlockRules.customTabActivity("org.chromium.chrome.browser.ChromeTabbedActivity"),
                "opening the standalone browser ends the exception");
        Set<String> changes = Set.of("com.example.browser", "com.example.home");
        check(BlockRules.tightenedApps(false, selected, changes).equals(Set.of("com.example.study", "com.example.browser", "com.example.home")),
                "tightening a blocklist adds apps and retains existing blocks");
        check(BlockRules.tightenedApps(true, selected, changes).equals(selected),
                "tightening an allowlist cannot add an app");
        check(BlockRules.tightenedApps(true, selected, selected).isEmpty(),
                "tightening an allowlist can revoke the final allowed app");
        check(!BlockRules.blockUnreadableBrowser(BlockRules.SAMSUNG_INTERNET, true),
                "a missing Samsung Internet address bar does not trigger a strict block");
        check(BlockRules.blockUnreadableBrowser("com.android.chrome", true), "strict mode still covers other browsers");
        check(!BlockRules.blockUnreadableBrowser("com.android.chrome", false), "strict mode must be enabled");
        equals("reddit.com", BlockRules.browserDomain("\u200ehttps://www.reddit.com/r/a b\u200f"));
        equals("reddit.com", BlockRules.browserDomain("reddit.com/out/https://example.com"));
        equals("reddit.com", BlockRules.browserDomain("reddit.com?query=value"));
        equals("", BlockRules.browserDomain("ftp://reddit.com/path"));
        equals("", BlockRules.browserDomain("https://reddit.com@example.org/path"));
        equals("", BlockRules.browserDomain("Search or enter address"));
        equals("", BlockRules.browserDomain(null));

        CoverRelease release = new CoverRelease();
        check(!release.confirmed(42, 1000), "one allowed result keeps the cover");
        check(!release.confirmed(42, 1099), "hold through transient focus changes");
        release.reset();
        check(!release.confirmed(42, 1100), "unidentified window breaks the allowed streak");
        check(!release.confirmed(43, 1200), "another window needs its own confirmation");
        check(release.confirmed(43, 1300), "stable allowed window can dismiss the cover");

        check(!release.shouldRecheckWithoutCover(1400), "a missing foreground root can be transient");
        check(!release.shouldRecheckWithoutCover(1999), "keep the cover during the recovery grace period");
        check(release.shouldRecheckWithoutCover(2000), "a persistently missing root triggers a fresh check without the cover");
        release.reset();
        check(!release.shouldRecheckWithoutCover(2100), "a fresh cover has a fresh recovery period");
        check(!release.confirmed(43, 2150), "an unknown window interrupts allowed-window confirmation");
        check(!release.shouldRecheckWithoutCover(2700), "an allowed observation ends the unknown-window streak");

        AppReturn appReturn = new AppReturn();
        check(appReturn.remaining("blocked.one", 7, 2000, 900) == 900, "notice before going home");
        check(appReturn.remaining("blocked.one", 7, 2500, 900) == 400, "rechecks do not restart the notice");
        check(appReturn.remaining("blocked.one", 7, 2900, 900) == 0, "return after the notice");
        appReturn.markAttempted(2900);
        check(appReturn.remaining("blocked.one", 7, 3400, 900) > 0, "let Home settle");
        check(appReturn.remaining("blocked.one", 7, 4100, 900) == 0, "one retry for the original blocked window");
        appReturn.markAttempted(4100);
        check(appReturn.remaining("blocked.one", 7, 34500, 900) == Long.MAX_VALUE, "no Home loop");
        check(appReturn.remaining("blocked.one", 8, 35000, 900) == 900, "new window is a new decision");
        check(appReturn.remaining("blocked.two", 8, 35100, 900) == 900, "a different app gets a fresh notice");
        appReturn.reset();
        check(appReturn.remaining("google", 5, 3600, 1800) == 1800, "wait for the unknown window to settle");
        check(appReturn.remaining("google", 5, 3750, 1800) == 1650, "rechecks do not extend the wait");
        check(appReturn.remaining("google", 6, 3800, 1800) == 1800, "another window gets its own notice");
        appReturn.reset();
        check(appReturn.remaining("blocked.two", 6, 4000, 900) == 900, "reopening after dismissal starts a new notice");
        gemini.clear();
        for (int round = 0; round < 3; round++) {
            long now = 30000 + round * 3000L;
            gemini.recordActivity(51, main, false, now);
            gemini.observeForeground(51, true, false);
            gemini.clicked(51, now + 10);
            check(gemini.recordMenu(52, profile, now + 30), "menu after toolbar click");
            gemini.observeForeground(52, true, false);
            gemini.forget(52, now + 100);
            gemini.observeForeground(51, true, false);
            gemini.leaveGemini();
            gemini.recordActivity(52, search, true, now + 180);
            check(!gemini.allows(52, 51), "separate Google cannot reuse a closed menu ID");
            gemini.forget(52, now + 200);
        }
        System.out.println("Domain, app, strict website, overlay release and home return assertions passed");
    }

    private static void equals(String expected, String actual) {
        check(expected.equals(actual), "expected " + expected + ", got " + actual);
    }

    private static void check(boolean success, String reason) {
        if (!success) throw new AssertionError(reason);
    }
}

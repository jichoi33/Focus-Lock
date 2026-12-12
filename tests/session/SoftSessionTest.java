package com.focuslock.app;

import android.content.Context;
import android.os.SystemClock;
import java.util.Map;
import java.util.Set;
import static com.focuslock.app.Rule.MINUTE;

public final class SoftSessionTest {
    private static final String ID = "soft/current";
    private static final long END = 60 * MINUTE;
    private static final Map<String, Long> ACTIVE = Map.of(ID, END);

    public static void main(String[] args) {
        for (int firstCheck : new int[] {12, 40, 60, 70}) {
            Context c = new Context();
            FocusHistory history = startWithBreak(c);
            if (firstCheck < 60) history.sample(firstCheck * MINUTE, END, ACTIVE, 0);
            check(total(c, Math.max(60, firstCheck)) == 58, "delayed check at " + firstCheck);
            check(total(c, 80) == 58, "completion cannot count the same time twice");
        }
        Context early = new Context();
        FocusHistory history = startWithBreak(early);
        history.sample(11 * MINUTE, END, ACTIVE, 0);
        check(total(early, 60) == 59, "early resume");
        Context disconnected = new Context();
        history = startWithBreak(disconnected);
        SystemClock.now = 11 * MINUTE;
        history.stop();
        history = new FocusHistory(disconnected, true);
        history.sample(40 * MINUTE, END, ACTIVE, 0);
        check(total(disconnected, 60) == 30, "exclude disconnected time");
        checkBreaks();
        checkRulesAndExtension();
        checkSceneSpan();
        System.out.println("Soft Lock break, daily allowance and delayed history assertions passed");
    }

    private static FocusHistory startWithBreak(Context c) {
        FocusHistory history = new FocusHistory(c, true);
        history.sample(0, END, ACTIVE, 0);
        history.sample(10 * MINUTE, END, ACTIVE, 12 * MINUTE);
        return history;
    }

    private static long total(Context c, int minute) {
        long millis = FocusHistory.sessionMillis(c, true, ID, minute * MINUTE);
        check(millis % MINUTE == 0, "exact minutes");
        return millis / MINUTE;
    }

    private static void checkBreaks() {
        Context c = new Context();
        long midnight = Rule.DAY * MINUTE;
        SystemClock.now = midnight - 4 * MINUTE;
        SoftStore store = new SoftStore(c);
        store.start(5 * MINUTE, Set.of("allowed"), Set.of(), false, true, false);
        String current = store.sessionId();
        FocusService.hardEnforcedUntil = midnight - 3 * MINUTE;
        check(!EmergencyBreaks.current(c).available(SystemClock.now), "hide while Hard Lock is enforced");
        check(!EmergencyBreaks.begin(c, current), "cannot spend under Hard Lock");
        SystemClock.now += MINUTE;
        check(!EmergencyBreaks.begin(c, "soft/old"), "reject old notification");
        SoftBlocker.connected = false;
        check(!EmergencyBreaks.begin(c, current), "reject disconnected break");
        SoftBlocker.connected = true;
        check(EmergencyBreaks.current(c).remaining() == 3, "failed actions preserve quota");
        check(EmergencyBreaks.begin(c, current), "break works after Hard Lock ends");
        check(!EmergencyBreaks.begin(c, current), "double tap");
        check(EmergencyBreaks.resume(c, current), "resume early");
        check(EmergencyBreaks.current(c).remaining() == 2, "resume keeps usage");
        SystemClock.now = midnight;
        check(EmergencyBreaks.current(c).remaining() == 3, "daily refill");
        check(EmergencyBreaks.current(c).duration(midnight) == MINUTE, "preview uses actual session time left");
        check(EmergencyBreaks.begin(c, current), "break across day boundary");
        check(EmergencyBreaks.current(c).until == midnight + MINUTE, "end capped at session end");
    }

    private static void checkRulesAndExtension() {
        FocusService.hardEnforcedUntil = 0;
        SystemClock.now = MINUTE;
        Context disk = new Context();
        SoftStore store = new SoftStore(disk);
        Set<String> allowed = Set.of("maps", "calendar");
        Set<String> blocked = Set.of("social");
        Set<String> sites = Set.of("example.org");
        store.saveDraft(true, true, false, allowed, blocked, sites);
        check(store.draftAllowlist() && store.draftTabs(), "saved mode and tabs");
        check(store.selectedApps(false).equals(blocked) && store.blockedSites().equals(sites), "keep both lists");
        store.start(END, allowed, Set.of(), false, true, true);
        String session = store.sessionId();
        long deadline = store.read().timer.elapsedEnd;
        store.saveDraft(false, false, true, Set.of("mail"), blocked, sites);
        check(store.read().apps.equals(allowed) && store.read().allowBrowserTabs, "draft cannot change session");
        check(!store.tighten(session, false, blocked, sites), "cannot change mode");
        check(store.tighten(session, true, Set.of("maps", "other"), Set.of()), "remove permission");
        check(store.read().apps.equals(Set.of("calendar")), "allowlist only shrinks");
        check(!store.extend(SoftExtension.ONE_DAY, "old", deadline), "stale confirmation");
        check(store.read().timer.elapsedEnd == deadline, "unchanged without a valid confirmation");
        check(store.extend(SoftExtension.ONE_DAY, session, deadline), "add one day");
        check(!store.extend(SoftExtension.ONE_DAY, session, deadline), "no duplicate extension");
        check(store.read().timer.elapsedEnd == deadline + Rule.DAY * MINUTE, "24 elapsed hours");
        store = new SoftStore(disk);
        check(store.sessionId().equals(session) && store.read().timer.elapsedEnd == deadline + Rule.DAY * MINUTE,
                "reopening the store preserves the extended deadline");
        check(store.read().allowlist && store.read().apps.equals(Set.of("calendar"))
                && store.read().allowBrowserTabs && !store.draftAllowlist(), "session and draft survive independently");
        check(!store.extend(SoftExtension.ONE_DAY, session, deadline), "reject replay after relaunch");
        for (int i = 0; i < 3; i++) {
            check(EmergencyBreaks.begin(disk, session), "spend daily allowance");
            check(EmergencyBreaks.resume(disk, session), "resume before midnight");
        }
        check(!EmergencyBreaks.begin(disk, session), "exhausted after three breaks");
        SystemClock.now = Rule.DAY * MINUTE;
        check(EmergencyBreaks.current(disk).remaining() == 3, "multi-day session refills at midnight");
        check(EmergencyBreaks.begin(disk, session) && EmergencyBreaks.current(disk).remaining() == 2,
                "new allowance can be used exactly once per request");
        check(EmergencyBreaks.resume(disk, session), "resume after midnight");
        SystemClock.now = store.read().timer.elapsedEnd;
        check(!store.tighten(session, true, allowed, Set.of()), "expired session");
        store.start(END, blocked, sites, true, false, false);
        check(store.tighten(store.sessionId(), false, Set.of("video"), Set.of("example.com")), "block more");
        check(store.read().apps.equals(Set.of("social", "video")) &&
                store.read().sites.equals(Set.of("example.org", "example.com")), "blocklist only grows");
        System.out.println("Session rules, saved drafts and duplicate extension checks passed");
    }

    private static void checkSceneSpan() {
        Context disk = new Context();
        SoftStore store = new SoftStore(disk);
        SystemClock.now = 0;
        store.start(END, Set.of("maps"), Set.of(), false, true, false);
        long original = store.read().timer.elapsedEnd;
        check(store.sceneSpan(store.read()) == END, "light starts with the original session length");
        SystemClock.now = 30 * MINUTE;
        store.rebase();
        check(store.sceneSpan(store.read()) == END, "rebase retains elapsed part of the scene");
        check(store.read().timer.elapsedEnd == original, "display cannot change enforcement");
        check(store.extend(SoftExtension.ONE_DAY, store.sessionId(), original), "extend partway through");
        store = new SoftStore(disk);
        long full = END + Rule.DAY * MINUTE;
        check(store.sceneSpan(store.read()) == full, "extension keeps the original start");
        check(store.read().timer.elapsedEnd == original + Rule.DAY * MINUTE, "deadline after extension");
        // Earlier releases only store the deadline budget.
        disk.getSharedPreferences("soft_lock", 0).edit().remove("scene_span").apply();
        check(store.sceneSpan(store.read()) == store.read().timer.budget, "legacy storage fallback");
        check(store.read().timer.elapsedEnd == full, "legacy deadline is independent");
        System.out.println("Light cycle metadata, rebasing, extension and upgrade fallback passed");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}

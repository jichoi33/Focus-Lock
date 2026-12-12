package com.focuslock.app;

import android.content.Context;
import android.os.SystemClock;
import java.util.Map;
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
        SoftStore.session.timer = new SessionClock(c).start(5 * MINUTE);
        FocusService.hardEnforcedUntil = midnight - 3 * MINUTE;
        check(!EmergencyBreaks.current(c).available(SystemClock.now), "hide while Hard Lock is enforced");
        check(!EmergencyBreaks.begin(c, ID), "cannot spend under Hard Lock");
        SystemClock.now += MINUTE;
        check(!EmergencyBreaks.begin(c, "soft/old"), "reject old notification");
        SoftBlocker.connected = false;
        check(!EmergencyBreaks.begin(c, ID), "reject disconnected break");
        SoftBlocker.connected = true;
        check(EmergencyBreaks.current(c).remaining() == 3, "failed actions preserve quota");
        check(EmergencyBreaks.begin(c, ID), "break works after Hard Lock ends");
        check(!EmergencyBreaks.begin(c, ID), "double tap");
        check(EmergencyBreaks.resume(c, ID), "resume early");
        check(EmergencyBreaks.current(c).remaining() == 2, "resume keeps usage");
        SystemClock.now = midnight;
        check(EmergencyBreaks.current(c).remaining() == 3, "daily refill");
        check(EmergencyBreaks.current(c).duration(midnight) == MINUTE, "preview uses actual session time left");
        check(EmergencyBreaks.begin(c, ID), "break across day boundary");
        check(EmergencyBreaks.current(c).until == midnight + MINUTE, "end capped at session end");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}

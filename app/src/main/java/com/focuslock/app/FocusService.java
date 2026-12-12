package com.focuslock.app;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.admin.DevicePolicyManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import java.time.ZoneId;
import java.util.UUID;

public final class FocusService extends Service {
    static final String CHANNEL = "focus_session";
    static final String END_TEST = "com.focuslock.app.END_HARD_TEST";
    static final String EXTEND_LABEL = "Add " + DurationLabels.elapsed(Rule.EXTEND_BY);
    private static final String EXTEND = "com.focuslock.app.EXTEND";
    private static final String CONFIRM = "com.focuslock.app.CONFIRM_EXTEND";
    private static final String CANCEL = "com.focuslock.app.CANCEL_EXTEND";
    private static final int NOTIFICATION_ID = 81;
    private static final int WAITING_NOTICE_ID = 88;
    private static final long UNLOCK_RETRY_MS = 50;
    private static long nextExtensionAllowed;
    private static final long UNLOCK_RETRY_WINDOW_MS = 500;
    private static final long UNLOCK_FALLBACK_MS = 1000;
    static boolean running;
    // This service and the accessibility service run in the same process and on the main thread.
    static long hardEnforcedUntil;
    static Runnable enforcementChanged;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private FocusStore store;
    private FocusHistory history;
    private SessionCompletion completion;
    private NotificationManager notifications;
    private KeyguardManager keyguard;
    private PowerManager power;
    private int foregroundId;
    private String noticeKey = "";
    private Rule.Extension pendingExtension;
    private String confirmationId;
    private long scheduledWall = Long.MIN_VALUE;
    private long scheduledElapsed = Long.MIN_VALUE;
    private long retryUnlockUntil;
    private final Runnable tick = this::sync;
    private final Runnable unlockCheck = this::checkUnlock;
    private final BroadcastReceiver screenState = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                retryUnlockUntil = 0;
                handler.removeCallbacks(unlockCheck);
            } else if (Intent.ACTION_USER_PRESENT.equals(action)) {
                retryUnlockUntil = SystemClock.uptimeMillis() + UNLOCK_RETRY_WINDOW_MS;
                if (foregroundId != 0) updateSession(true);
            } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                sync();
            }
        }
    };

    static void refresh(Context context) {
        Intent intent = new Intent(context, FocusService.class);
        if (running) context.startService(intent);
        else context.startForegroundService(intent);
    }

    static void createChannel(NotificationManager manager) {
        LockNotifications.createChannel(manager, CHANNEL, "Hard Lock");
    }

    @Override public void onCreate() {
        super.onCreate();
        running = true;
        store = new FocusStore(this);
        history = new FocusHistory(this, false);
        completion = new SessionCompletion(this);
        notifications = getSystemService(NotificationManager.class);
        keyguard = getSystemService(KeyguardManager.class);
        power = getSystemService(PowerManager.class);
        createChannel(notifications);

        IntentFilter filter = new IntentFilter(Intent.ACTION_USER_PRESENT);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        // These protected broadcasts are sent by Android, including components outside the app UID.
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenState, filter, Context.RECEIVER_EXPORTED);
        else registerReceiver(screenState, filter);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (END_TEST.equals(action)) {
            for (Rule.Window window : store.state(new SessionClock(this)).active) {
                if (window.rule.test) {
                    store.remove(window.rule.id);
                    break;
                }
            }
        }
        if (EXTEND.equals(action) || CONFIRM.equals(action) || CANCEL.equals(action)) {
            handleExtension(action, intent.getData());
        }
        updateSession(false);
        return START_STICKY;
    }

    private static boolean hasRegularLock(Rule.State state) {
        return state.active.stream().anyMatch(window -> !window.rule.test);
    }

    private void handleExtension(String action, Uri data) {
        if (data == null) return;
        String token = data.getSchemeSpecificPart();
        Rule.Extension reviewed = pendingExtension;
        if (EXTEND.equals(action)) {
            if (reviewed != null) return;
        } else {
            if (reviewed == null || !token.equals(confirmationId)) return;
            pendingExtension = null;
            if (CANCEL.equals(action)) return;
            token = reviewed.token;
        }
        pendingExtension = requestExtension(this, token, reviewed);
        if (pendingExtension != null) confirmationId = UUID.randomUUID().toString();
    }

    // Both entry points run on the main thread. Re-read the timer and schedules
    // at the tap, and write only the newly calculated proposal.
    static Rule.Extension requestExtension(Context context, String token, Rule.Extension reviewed) {
        SessionClock clock = new SessionClock(context);
        if (clock.elapsed < nextExtensionAllowed) return null;
        FocusStore store = new FocusStore(context);
        Rule.Extension plan = store.state(clock).quickExtension(clock.wall, clock.elapsed, ZoneId.systemDefault());
        if (plan == null || !plan.token.equals(token)) return null;
        if (!plan.approvedBy(reviewed, clock.elapsed)) return plan.needsConfirmation ? plan : null;
        // A newly rendered button may already carry a new token on the second tap.
        nextExtensionAllowed = clock.elapsed + android.view.ViewConfiguration.getDoubleTapTimeout();
        store.put(plan.updated);
        return null;
    }

    private void sync() {
        if (foregroundId != 0) updateSession(false);
    }

    private void updateSession(boolean justUnlocked) {
        handler.removeCallbacks(tick);
        handler.removeCallbacks(unlockCheck);
        SessionClock clock = new SessionClock(this);
        Rule.State state = store.state(clock);
        if (state.nextWall != scheduledWall || state.nextElapsed != scheduledElapsed) {
            AlarmReceiver.schedule(this, state);
            scheduledWall = state.nextWall;
            scheduledElapsed = state.nextElapsed;
        }

        if (state.active.isEmpty() || !FocusAdmin.enabled(this)
                || !keyguard.isDeviceSecure()) {
            pendingExtension = null;
            if (state.active.isEmpty()) completion.reconcileHard(clock, state);
            else completion.cancelHard();
            setEnforcedUntil(0L);
            history.stop();
            if (state.active.isEmpty() && handleCompletion(clock, justUnlocked)) return;
            if (foregroundId == 0) publish(NOTIFICATION_ID, notification("Starting Hard Lock", 0, null, false));
            stopSelf();
            return;
        }

        boolean wasWaiting = foregroundId == WAITING_NOTICE_ID;
        if (wasWaiting) noticeKey = "";
        long end = state.activeEnd();
        boolean testing = !hasRegularLock(state);
        Rule.Window quick = state.quickLock();
        String token = quick == null ? null : quick.extensionToken();
        if (pendingExtension != null && !pendingExtension.current(token, clock.elapsed)) pendingExtension = null;
        long release = testing ? end : state.releaseAfter(end, clock.wall, ZoneId.systemDefault()).end;
        updateNotice(release, token, testing);
        if (wasWaiting && completion.pending() != 0) LockNotifications.showCompletion(this, completion.pending());
        if (!enforce()) {
            completion.cancelHard();
            return;
        }
        completion.trackHard(clock, state);
        long protectionEnd = clock.elapsed + (end - clock.wall);
        java.util.Map<String, Long> sessions = new java.util.HashMap<>();
        long regularEnd = 0;
        for (Rule.Window window : state.active) {
            if (window.rule.test) continue;
            long sessionEnd = window.elapsedEnd > 0 ? window.elapsedEnd : clock.elapsed + (window.end - clock.wall);
            sessions.put(window.key(), sessionEnd);
            regularEnd = Math.max(regularEnd, sessionEnd);
        }
        history.sample(clock.elapsed, regularEnd, sessions);
        setEnforcedUntil(protectionEnd);
        scheduleUnlockCheck();
        handler.postDelayed(tick, Math.max(1, Math.min(10_000, Math.min(state.next - clock.wall, state.nextElapsed - clock.elapsed))));
    }

    private boolean handleCompletion(SessionClock clock, boolean justUnlocked) {
        long remaining = completion.autoOpenRemaining(clock);
        if (remaining == 0) return false;
        boolean unlocked = !keyguard.isKeyguardLocked();
        if (unlocked && (justUnlocked || foregroundId == WAITING_NOTICE_ID)) {
            completion.consumeAutoOpen();
            if (enforcementChanged == null) {
                try {
                    startActivity(new Intent(this, MainActivity.class).setAction(LockNotifications.OPEN_HARD)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                    | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                } catch (IllegalStateException | SecurityException blocked) {
                    Log.i("FocusLock", "Couldn’t open completion after unlock", blocked);
                }
            }
            return false;
        }
        if (unlocked) return false;

        if (foregroundId != WAITING_NOTICE_ID) {
            publish(WAITING_NOTICE_ID,
                    LockNotifications.completion(this, completion.pending()).setAutoCancel(false).setOngoing(true).build());
            LockNotifications.hideCompletion(this);
        }
        long delay = SystemClock.uptimeMillis() < retryUnlockUntil ? UNLOCK_RETRY_MS : remaining;
        handler.postDelayed(tick, Math.min(delay, remaining));
        return true;
    }

    private void checkUnlock() {
        if (!power.isInteractive()) return;
        if (keyguard.isKeyguardLocked()) {
            scheduleUnlockCheck();
        } else {
            // Recheck session expiry and permission before asking Android to lock again.
            sync();
        }
    }

    private void scheduleUnlockCheck() {
        if (!power.isInteractive()) return;
        long delay = SystemClock.uptimeMillis() < retryUnlockUntil ? UNLOCK_RETRY_MS : UNLOCK_FALLBACK_MS;
        handler.postDelayed(unlockCheck, delay);
    }

    private boolean enforce() {
        // Android's lock screen owns the incoming and emergency call UI.
        if (keyguard.isKeyguardLocked()) return true;
        retryUnlockUntil = 0;
        try {
            getSystemService(DevicePolicyManager.class).lockNow();
            return true;
        } catch (SecurityException denied) {
            Log.i("FocusLock", "Device admin no longer available", denied);
            setEnforcedUntil(0L);
            stopSelf();
            return false;
        }
    }

    static String unlockLabel(long end, long now, boolean use24Hour) {
        return end > 0 ? ClockLabels.deadline(end, now, use24Hour, "Unlocks")
                : "No scheduled unlock in the preview window";
    }

    private void updateNotice(long end, String token, boolean testing) {
        String label = unlockLabel(pendingExtension == null ? end : pendingExtension.unlock,
                System.currentTimeMillis(), ClockLabels.is24Hour(this));
        String key = end / 1000 + "/" + token + "/" + testing + "/" + label
                + (pendingExtension == null ? "" : confirmationId);
        if (key.equals(noticeKey)) return;
        noticeKey = key;
        notifications.cancel(AlarmReceiver.SCHEDULE_NOTICE_ID);
        publish(NOTIFICATION_ID, notification(testing ? "Hard Lock test" : "Hard Lock", end, token, testing));
    }

    private void publish(int id, Notification notification) {
        if (foregroundId == id) {
            notifications.notify(id, notification);
            return;
        }
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(id, notification);
        }
        foregroundId = id;
    }

    private Notification notification(String title, long end, String token, boolean testing) {
        Notification.Builder builder;
        if (pendingExtension != null) {
            String unlock = unlockLabel(pendingExtension.unlock, System.currentTimeMillis(), ClockLabels.is24Hour(this));
            builder = LockNotifications.timer(this, CHANNEL, "Extend Hard Lock?", 0, false)
                    .setContentText(unlock)
                    .setStyle(new Notification.BigTextStyle().bigText(unlock + "\nA scheduled lock follows without a break."))
                    .addAction(action("Cancel", CANCEL, 25, confirmationId))
                    .addAction(action("Extend", CONFIRM, 26, confirmationId));
        } else {
            builder = LockNotifications.timer(this, CHANNEL, title, end, false);
            if (end == 0 && "Hard Lock".equals(title)) builder.setContentText("No scheduled unlock in the preview window");
            if (testing) builder.addAction(action("End test", END_TEST, 24, null));
            if (token != null) builder.addAction(action(EXTEND_LABEL, EXTEND, 22, token));
        }
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }

    private Notification.Action action(String label, String action, int requestCode, String token) {
        Intent intent = new Intent(this, FocusService.class).setAction(action);
        if (token != null) intent.setData(Uri.fromParts("focuslock", token, null));
        PendingIntent pending = PendingIntent.getService(this, requestCode, intent, PendingIntent.FLAG_IMMUTABLE);
        Notification.Action.Builder builder = new Notification.Action.Builder((Icon) null, label, pending);
        if (Build.VERSION.SDK_INT >= 31) builder.setAuthenticationRequired(false);
        return builder.build();
    }

    @Override public void onDestroy() {
        running = false;
        history.stop();
        setEnforcedUntil(0L);
        handler.removeCallbacksAndMessages(null);
        unregisterReceiver(screenState);
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (foregroundId == WAITING_NOTICE_ID && completion.pending() != 0) {
            LockNotifications.showCompletion(this, completion.pending());
        }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    private static void setEnforcedUntil(long end) {
        boolean changed = (hardEnforcedUntil == 0L) != (end == 0L);
        hardEnforcedUntil = end;
        if (changed) SoftBlocker.refreshHardStatus();
        if (changed && enforcementChanged != null) enforcementChanged.run();
    }
}

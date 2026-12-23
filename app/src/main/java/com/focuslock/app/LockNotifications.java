package com.focuslock.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

final class LockNotifications {
    static final String OPEN_SCHEDULE = "com.focuslock.app.SHOW_SCHEDULE";
    static final String RULE_ID = "rule_id";
    static final String OPEN_HARD = "com.focuslock.app.SHOW_HARD_LOCK";
    static final String OPEN_SOFT = "com.focuslock.app.SHOW_SOFT_LOCK";
    static final String OPEN_SOFT_BREAK = "com.focuslock.app.SHOW_SOFT_BREAK";
    static final String RESUME_SOFT = "com.focuslock.app.RESUME_SOFT";
    static final String SOFT_CHANNEL = "soft_lock_session";
    private static final int SOFT_ID = 83;
    private static final int COMPLETION_ID = 86;
    private static final String COMPLETION_CHANNEL = "focus_completion";

    private LockNotifications() {}

    static void createChannel(NotificationManager manager, String id, String name) {
        boolean sessionChannel = FocusService.CHANNEL.equals(id) || SOFT_CHANNEL.equals(id);
        NotificationChannel channel = new NotificationChannel(id, name,
                sessionChannel ? NotificationManager.IMPORTANCE_HIGH : NotificationManager.IMPORTANCE_LOW);
        if (sessionChannel) {
            channel.setSound(null, null);
            channel.enableVibration(false);
            channel.setDescription(SOFT_CHANNEL.equals(id) ? "Countdown and Emergency break controls" : "Hard Lock countdown and controls");
        }
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(channel);
    }

    static PendingIntent openApp(Context context, boolean soft) {
        return PendingIntent.getActivity(context, soft ? 23 : 20,
                new Intent(context, MainActivity.class).setAction(soft ? OPEN_SOFT : OPEN_HARD)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static boolean available(Context context, boolean soft) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        String id = soft ? SOFT_CHANNEL : FocusService.CHANNEL;
        createChannel(manager, id, soft ? "Soft Lock" : "Hard Lock");
        NotificationChannel channel = manager.getNotificationChannel(id);
        return manager.areNotificationsEnabled() && channel != null
                && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static boolean channelVisible(Context context, String id) {
        NotificationChannel channel = context.getSystemService(NotificationManager.class).getNotificationChannel(id);
        return channel != null && channel.getLockscreenVisibility() != Notification.VISIBILITY_SECRET;
    }

    static boolean screenVisible(Context context) {
        try {
            return android.provider.Settings.Secure.getInt(
                    context.getContentResolver(), "lock_screen_show_notifications", 1) != 0;
        } catch (SecurityException unavailable) {
            // The device can restrict access to its lock screen preference.
            return true;
        }
    }

    static Notification.Builder timer(Context context, String channel, String title, long end, boolean soft) {
        Notification.Builder builder = new Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentIntent(openApp(context, soft))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_STATUS)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(end > 0);
        if (end > 0) {
            builder.setWhen(end).setUsesChronometer(true).setChronometerCountDown(true);
            if (!soft) {
                // Some lock screens omit the system header timer. Keep a live timer in the body.
                android.widget.RemoteViews body = new android.widget.RemoteViews(
                        context.getPackageName(), R.layout.hard_countdown);
                long base = SystemClock.elapsedRealtime() + Math.max(0L, end - System.currentTimeMillis());
                body.setTextViewText(R.id.lock_title, title);
                body.setChronometerCountDown(R.id.lock_remaining, true);
                body.setChronometer(R.id.lock_remaining, base, null, true);
                builder.setStyle(new Notification.DecoratedCustomViewStyle())
                        .setCustomContentView(body).setCustomBigContentView(body);
            }
        }
        return builder;
    }

    static void showSoft(Context context, SoftStore.Session session) {
        showSoft(context, session, session.test ? 0 : EmergencyBreaks.current(context).until);
    }

    static void showSoft(Context context, SoftStore.Session session, long breakUntil) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        long remaining = session.timer.elapsedEnd - SystemClock.elapsedRealtime();
        if (remaining <= 0) {
            manager.cancel(SOFT_ID);
            return;
        }
        if (!available(context, true)) return;
        boolean paused = !session.test && breakUntil > SystemClock.elapsedRealtime();
        long countdown = paused ? Math.min(remaining, breakUntil - SystemClock.elapsedRealtime()) : remaining;
        Notification.Builder notification = timer(context, SOFT_CHANNEL,
                session.test ? "Soft Lock test" : paused ? "Emergency break" : "Soft Lock",
                System.currentTimeMillis() + countdown, true).setTimeoutAfter(remaining);
        if (!session.test && (paused || EmergencyBreaks.current(context).available(SystemClock.elapsedRealtime()))) {
            String sessionId = new SoftStore(context).sessionId();
            Intent action = new Intent(context, paused ? AlarmReceiver.class : MainActivity.class)
                    .setAction(paused ? RESUME_SOFT : OPEN_SOFT_BREAK)
                    .setData(android.net.Uri.fromParts("focuslock", sessionId, null))
                    .putExtra("session", sessionId);
            PendingIntent control = paused
                    ? PendingIntent.getBroadcast(context, 24, action, PendingIntent.FLAG_IMMUTABLE)
                    : PendingIntent.getActivity(context, 24,
                            action.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                            PendingIntent.FLAG_IMMUTABLE);
            notification.addAction(new Notification.Action.Builder(null, paused ? "Resume" : "Emergency break", control).build());
        }
        manager.notify(SOFT_ID, notification.build());
    }

    static void showSoftRecovery(Context context, long remaining) {
        if (remaining <= 0 || !available(context, true)) return;
        context.getSystemService(NotificationManager.class).notify(SOFT_ID,
                new Notification.Builder(context, SOFT_CHANNEL)
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle("Blocking paused")
                        .setContentText(SoftBlocker.enabled(context)
                                ? "Your timer is running. Tap for accessibility steps."
                                : "Accessibility is off. Tap to resume Soft Lock.")
                        .setContentIntent(openApp(context, true))
                        .setOnlyAlertOnce(true)
                        .setTimeoutAfter(remaining)
                        .build());
    }

    static void showCompletion(Context context, int modes) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return;
        manager.notify(COMPLETION_ID, completion(context, modes).build());
    }

    static Notification.Builder completion(Context context, int modes) {
        context.getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(COMPLETION_CHANNEL, "Session completion", NotificationManager.IMPORTANCE_LOW));
        boolean softOnly = modes == SessionCompletion.SOFT;
        boolean both = modes == (SessionCompletion.HARD | SessionCompletion.SOFT);
        String title = both ? "Both locks complete" : softOnly ? "Soft Lock complete" : "Hard Lock complete";
        return new Notification.Builder(context, COMPLETION_CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(context.getString(R.string.completion_message))
                .setContentIntent(openApp(context, softOnly))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true);
    }

    static void hideCompletion(Context context) {
        context.getSystemService(NotificationManager.class).cancel(COMPLETION_ID);
    }

    static void hideSoft(Context context) {
        context.getSystemService(NotificationManager.class).cancel(SOFT_ID);
    }
}

package com.focuslock.app

import android.app.AutomaticZenRule
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.Condition
import android.service.notification.ZenDeviceEffects
import android.util.Log
import androidx.annotation.RequiresApi

/** Use a separate Android mode so ending a timer leaves the user's other modes alone. */
internal object SoftGrayscale {
    private const val ENABLED = "enabled"
    private const val RULE = "rule"

    private fun preferences(context: Context) =
        context.getSharedPreferences("soft_grayscale", Context.MODE_PRIVATE)

    fun shouldOffer(context: Context) =
        !galaxy && Build.VERSION.SDK_INT >= 35 && !preferences(context).contains(ENABLED)

    fun hasAccess(context: Context) = Build.VERSION.SDK_INT >= 35 && safely {
        context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
    }

    fun openAccessSettings(packageName: String, launch: (Intent) -> Unit) {
        // Some Settings apps omit the per-app page or restrict it to system callers.
        val details = Intent("android.settings.NOTIFICATION_POLICY_ACCESS_DETAIL_SETTINGS",
            Uri.fromParts("package", packageName, null))
        try {
            launch(details)
        } catch (_: ActivityNotFoundException) {
            launch(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        } catch (_: SecurityException) {
            launch(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }
    }

    fun configure(context: Context, enabled: Boolean): Boolean {
        if (galaxy || Build.VERSION.SDK_INT < 35) return false
        preferences(context).edit().putBoolean(ENABLED, enabled).apply()
        return sync(context, setup = enabled)
    }

    @JvmStatic
    fun sync(context: Context): Boolean = sync(context, setup = false)

    private enum class Change { Sync, Start }

    fun started(context: Context) {
        if (!galaxy && (Build.VERSION.SDK_INT < 35 || !preferences(context).getBoolean(ENABLED, false))) return
        sync(context, setup = false, change = Change.Start)
    }

    // One UI can report an active rule without applying its display effect. Separate
    // notification texts let Modes and Routines drive Samsung's own grayscale switch.
    val galaxy: Boolean get() = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
    const val START_TEXT = "Soft Lock started"
    const val STOP_TEXT = "Soft Lock ended"
    private const val CHANNEL = "grayscale_routines"
    private const val SENT_START = "routine_started"
    private fun routineChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, "Grayscale routines", NotificationManager.IMPORTANCE_LOW)
        channel.setSound(null, null)
        channel.enableVibration(false)
        channel.setShowBadge(false)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    @JvmStatic
    fun needsSignal(context: Context, start: Boolean): Boolean {
        if (!galaxy || preferences(context).getBoolean(SENT_START, false) == start) return false
        // Preserve the user's choice if they muted routine signals in an earlier release.
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    @JvmStatic
    fun sent(context: Context, start: Boolean) {
        preferences(context).edit().putBoolean(SENT_START, start).putBoolean("session_keywords", true).apply()
    }

    // An update during a session must still finish the routine that started it.
    @JvmStatic
    fun stopText(context: Context): String =
        if (preferences(context).getBoolean("session_keywords", false)) STOP_TEXT else "Grayscale stop"

    private fun fallbackSignal(context: Context, active: Boolean) {
        val prefs = preferences(context)
        if (prefs.getBoolean(SENT_START, false) == active) return
        safely {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!manager.areNotificationsEnabled()) return@safely false
            routineChannel(context)
            if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE)
                return@safely false
            val notice = Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(if (active) "Focus timer" else "Timer finished")
                .setContentText(if (active) START_TEXT else stopText(context))
                .setContentIntent(LockNotifications.openApp(context, true))
                .setTimeoutAfter(10_000)
                .setAutoCancel(true)
                .build()
            manager.cancel(if (active) 90 else 89)
            manager.notify(if (active) 89 else 90, notice)
            sent(context, active)
            true
        }
    }

    private fun sync(context: Context, setup: Boolean, change: Change = Change.Sync): Boolean {
        val prefs = preferences(context)
        if (galaxy) {
            val session = SoftBlocker.activeTest() ?: SoftStore(context).read()
            val active = session.active(SystemClock.elapsedRealtime())
            // Retire the previous app-owned mode after an update. Signals never depend on it.
            if (Build.VERSION.SDK_INT >= 35 && prefs.contains(RULE) && hasAccess(context)) {
                safely {
                    Api35.apply(context, context.getSystemService(NotificationManager::class.java),
                        false, false, Change.Sync, session)
                }
            }
            val pending = prefs.getBoolean(SENT_START, false)
            if (pending != active) safely {
                if (active) {
                    LockNotifications.showSoft(context, session)
                } else {
                    // The backup alarm may run before the service records completion.
                    SoftStore(context).checkCompletion(SessionClock(context), SessionCompletion(context))
                }
                // Tests have no completion card. A disabled timer or completion channel
                // also needs the original silent notification as a fallback.
                fallbackSignal(context, active)
                true
            }
            if (active || pending) safely {
                AlarmReceiver.scheduleGrayscaleExpiry(context, if (active) session.timer.elapsedEnd else Long.MAX_VALUE)
                true
            }
            return false // No Android mode switch on Galaxy.
        }
        if (Build.VERSION.SDK_INT < 35) return false
        val enabled = prefs.getBoolean(ENABLED, false)
        if (!enabled && !prefs.contains(RULE)) return false
        val session = SoftBlocker.activeTest() ?: SoftStore(context).read()
        return safely {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!manager.isNotificationPolicyAccessGranted) return@safely false
            Api35.apply(context, manager, enabled, setup, change, session)
        }
    }

    // A device may revoke access or lack support for mode effects. Blocking must still work.
    private inline fun safely(block: () -> Boolean): Boolean = try {
        block()
    } catch (failure: RuntimeException) {
        Log.w("FocusLock", "Could not sync grayscale", failure)
        false
    } catch (failure: LinkageError) {
        Log.w("FocusLock", "Grayscale modes unavailable", failure)
        false
    }

    @RequiresApi(35)
    private object Api35 {
        fun apply(context: Context, manager: NotificationManager, enabled: Boolean,
                  setup: Boolean, change: Change, session: SoftStore.Session): Boolean {
            val prefs = preferences(context)
            val uri = Uri.Builder().scheme(Condition.SCHEME).authority(context.packageName)
                .appendPath("soft-lock-grayscale").build()
            val component = ComponentName.createRelative(context, ".GrayscaleSettings")
            val effects = ZenDeviceEffects.Builder().setShouldDisplayGrayscale(true).build()
            val id = if (setup) {
                prepareRule(context, manager, uri, component, effects)?.also {
                    prefs.edit().putString(RULE, it).apply()
                }
            } else prefs.getString(RULE, null)
            if (id == null) return false
            val saved = manager.getAutomaticZenRule(id) ?: return false
            if (saved.conditionId != uri || saved.configurationActivity != component) return false
            val ready = enabled && saved.isEnabled && saved.deviceEffects == effects &&
                saved.interruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
            val active = ready && session.active(SystemClock.elapsedRealtime())

            // Provide a backup deadline even if the accessibility service disconnects.
            if (active) AlarmReceiver.scheduleGrayscaleExpiry(context, session.timer.elapsedEnd)
            val state = if (active) Condition.STATE_TRUE else Condition.STATE_FALSE
            // Only explicit starts should clear an old system snooze.
            val source = if (active && (change != Change.Sync || setup)) Condition.SOURCE_USER_ACTION
                else Condition.SOURCE_SCHEDULE
            manager.setAutomaticZenRuleState(id, Condition(uri, "Soft Lock", state, source))
            if (!active) AlarmReceiver.scheduleGrayscaleExpiry(context, Long.MAX_VALUE)
            if (!enabled) prefs.edit().remove(RULE).apply()
            return ready
        }

        // Only create the mode on explicit opt-in. Respect removal and edits in system settings.
        private fun prepareRule(context: Context, manager: NotificationManager, uri: Uri,
                                component: ComponentName, effects: ZenDeviceEffects): String? {
            val existing = manager.automaticZenRules.entries.firstOrNull {
                it.value.conditionId == uri && it.value.configurationActivity == component
            }
            if (existing != null) {
                val rule = existing.value
                if (!rule.isEnabled && rule.deviceEffects == effects &&
                    rule.interruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) {
                    rule.isEnabled = true
                    manager.updateAutomaticZenRule(existing.key, rule)
                }
                return existing.key
            }
            val rule = AutomaticZenRule.Builder(context.getString(R.string.grayscale_mode), uri)
                .setConfigurationActivity(component)
                .setType(AutomaticZenRule.TYPE_OTHER)
                .setTriggerDescription("During Soft Lock")
                .setManualInvocationAllowed(false)
                .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                .setDeviceEffects(effects)
                .setEnabled(true)
                .build()
            val id = manager.addAutomaticZenRule(rule) ?: return null
            // Some Android builds accept a rule but drop its display effects.
            if (manager.getAutomaticZenRule(id)?.deviceEffects != effects) {
                manager.removeAutomaticZenRule(id)
                return null
            }
            return id
        }
    }
}

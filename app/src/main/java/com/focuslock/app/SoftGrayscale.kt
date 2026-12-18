package com.focuslock.app

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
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
        Build.VERSION.SDK_INT >= 35 && !preferences(context).contains(ENABLED)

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
        if (Build.VERSION.SDK_INT < 35) return false
        preferences(context).edit().putBoolean(ENABLED, enabled).apply()
        return sync(context, setup = enabled)
    }

    @JvmStatic
    fun sync(context: Context): Boolean = sync(context, setup = false)

    private enum class Change { Sync, Start, PauseEffect }

    fun started(context: Context) {
        if (Build.VERSION.SDK_INT < 35 || !preferences(context).getBoolean(ENABLED, false)) return
        sync(context, setup = false, change = Change.Start)
        checkActivation(context.applicationContext, retry = true, manual = false)
    }

    fun reapply(context: Context) {
        if (Build.VERSION.SDK_INT < 35) return
        val app = context.applicationContext
        // Let Android process the inactive state before requesting a fresh display change.
        sync(app, setup = false, change = Change.PauseEffect)
        Handler(Looper.getMainLooper()).postDelayed({
            // Re-read the timer and preference in case the test ended or the switch changed.
            sync(app, setup = false, change = Change.Start)
            checkActivation(app, retry = false, manual = true)
        }, 500)
    }

    @RequiresApi(35)
    private fun checkActivation(context: Context, retry: Boolean, manual: Boolean) {
        Handler(Looper.getMainLooper()).postDelayed({
            val prefs = preferences(context)
            if (!prefs.getBoolean(ENABLED, false)) return@postDelayed
            val session = SoftBlocker.activeTest() ?: SoftStore(context).read()
            if (!session.active(SystemClock.elapsedRealtime())) return@postDelayed
            val active = safely {
                val id = prefs.getString(RULE, null) ?: return@safely false
                context.getSystemService(NotificationManager::class.java)
                    .getAutomaticZenRuleState(id) == Condition.STATE_TRUE
            }
            if (!active && retry) {
                sync(context)
                checkActivation(context, retry = false, manual = false)
            } else if (!active || manual) {
                val message = if (active) "Android reports the mode is on. If colors remain, your phone may not support this effect."
                    else "Android did not activate grayscale. Soft Lock is still running."
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }, 800)
    }

    private fun sync(context: Context, setup: Boolean, change: Change = Change.Sync): Boolean {
        if (Build.VERSION.SDK_INT < 35) return false
        val prefs = preferences(context)
        val enabled = prefs.getBoolean(ENABLED, false)
        if (!enabled && !prefs.contains(RULE)) return false
        return safely {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!manager.isNotificationPolicyAccessGranted) return@safely false
            Api35.apply(context, manager, enabled, setup, change)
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
        fun apply(context: Context, manager: NotificationManager, enabled: Boolean, setup: Boolean, change: Change): Boolean {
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
            val session = SoftBlocker.activeTest() ?: SoftStore(context).read()
            val active = ready && session.active(SystemClock.elapsedRealtime())

            // Provide a backup deadline even if the accessibility service disconnects.
            if (active) AlarmReceiver.scheduleGrayscaleExpiry(context, session.timer.elapsedEnd)
            val state = if (active && change != Change.PauseEffect) Condition.STATE_TRUE else Condition.STATE_FALSE
            // Only explicit starts and retries should clear an old system snooze.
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

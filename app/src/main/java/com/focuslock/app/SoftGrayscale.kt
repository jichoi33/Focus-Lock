package com.focuslock.app

import android.app.AutomaticZenRule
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

    private fun sync(context: Context, setup: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < 35) return false
        val prefs = preferences(context)
        val enabled = prefs.getBoolean(ENABLED, false)
        if (!enabled && !prefs.contains(RULE)) return false
        return safely {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!manager.isNotificationPolicyAccessGranted) return@safely false
            Api35.apply(context, manager, enabled, setup)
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
        fun apply(context: Context, manager: NotificationManager, enabled: Boolean, setup: Boolean): Boolean {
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
            val state = if (active) Condition.STATE_TRUE else Condition.STATE_FALSE
            manager.setAutomaticZenRuleState(id, Condition(uri, "Soft Lock", state, Condition.SOURCE_SCHEDULE))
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

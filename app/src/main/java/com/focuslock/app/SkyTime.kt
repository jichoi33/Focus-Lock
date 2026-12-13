package com.focuslock.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

internal object SkySites {
    @Volatile var cached: Map<String, SkyClock.Site>? = null
        private set

    suspend fun load(context: Context) = cached ?: withContext(Dispatchers.IO) {
        cached ?: context.resources.openRawResource(R.raw.sky_zones).bufferedReader()
            .use { SkyClock.sites(it) }.also { cached = it }
    }
}

// Follow Android's minute tick only while this surface is visible. Clock and zone
// changes also refresh immediately, without adding alarms, polling or location access.
@Composable
internal fun rememberSky(visible: Boolean = true): State<SkyClock> {
    val app = LocalContext.current.applicationContext
    LaunchedEffect(app) { LandscapeArt.load(app) }
    val owner = LocalLifecycleOwner.current
    fun current(sites: Map<String, SkyClock.Site>) = SkyClock.at(Instant.now(), ZoneId.systemDefault(), sites)
    val initial = remember { current(SkySites.cached.orEmpty()) }
    return produceState(initial, owner, visible) {
        if (!visible) return@produceState
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val sites = SkySites.load(app)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) { value = current(sites) }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            try {
                value = current(sites)
                awaitCancellation()
            } finally {
                app.unregisterReceiver(receiver)
            }
        }
    }
}

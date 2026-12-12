package com.focuslock.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** Each visible mode and range has its own cache. Leaving the screen cancels both listeners. */
internal class StatisticsViewModel(application: Application) : AndroidViewModel(application) {
    fun reports(mode: FocusMode, allTime: Boolean): Flow<HistoryWindow.Report> = flow {
        val app = getApplication<Application>()
        val history = FocusHistory(app, mode == FocusMode.Soft)
        val window = HistoryWindow(history, allTime)
        changes(app, history).collect { key ->
            window.update(LocalDate.now(), key)?.let { emit(it) }
        }
    }.flowOn(Dispatchers.IO)

    private fun changes(context: Context, history: FocusHistory) = callbackFlow<String?> {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || HistoryWindow.isDailyKey(key)) trySend(key)
        }
        val clock = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { trySend(null) }
        }
        val filter = IntentFilter(Intent.ACTION_DATE_CHANGED).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, clock, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        history.observe(listener)
        trySend(null)
        awaitClose {
            history.unobserve(listener)
            context.unregisterReceiver(clock)
        }
    }.buffer(Channel.UNLIMITED)
}

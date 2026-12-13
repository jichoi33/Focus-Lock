package com.focuslock.app

import android.content.Context
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** UI-only, bounded cache. Never consulted by the accessibility service or the start checks. */
internal class AppPickerCache {
    private data class Listing(val allowlist: Boolean,
                               val loaded: Long, val entries: List<AppCatalog.Entry>)
    private var last: Listing? = null
    var revision by mutableIntStateOf(0)
        private set
    val icons = LruCache<String, ImageBitmap>(96)

    suspend fun choices(context: Context, allowlist: Boolean): List<AppCatalog.Entry> {
        val now = SystemClock.elapsedRealtime()
        last?.let {
            if (it.allowlist == allowlist && now - it.loaded < 30_000L) return it.entries
        }
        val expected = revision
        val entries = withContext(Dispatchers.IO) { AppCatalog.choices(context, allowlist) }
        if (revision == expected) last = Listing(allowlist, now, entries)
        return entries
    }

    fun clear() {
        revision++
        last = null
        icons.evictAll()
    }
}

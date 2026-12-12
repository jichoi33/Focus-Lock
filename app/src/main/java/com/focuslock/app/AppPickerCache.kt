package com.focuslock.app

import android.content.Context
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** UI-only, bounded cache. Never consulted by the accessibility service or the start checks. */
internal class AppPickerCache {
    private data class Listing(val selected: Set<String>, val allowlist: Boolean,
                               val loaded: Long, val entries: List<AppCatalog.Entry>)
    private var last: Listing? = null
    private var revision = 0
    val icons = LruCache<String, ImageBitmap>(96)

    suspend fun choices(context: Context, selected: Set<String>, allowlist: Boolean): List<AppCatalog.Entry> {
        val now = SystemClock.elapsedRealtime()
        last?.let {
            if (it.allowlist == allowlist && it.selected == selected && now - it.loaded < 30_000L) return it.entries
        }
        val expected = revision
        val entries = withContext(Dispatchers.IO) { AppCatalog.choices(context, selected, allowlist) }
        if (revision == expected) last = Listing(selected.toSet(), allowlist, now, entries)
        return entries
    }

    fun clear() {
        revision++
        last = null
        icons.evictAll()
    }
}

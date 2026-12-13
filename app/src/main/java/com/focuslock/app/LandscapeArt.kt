package com.focuslock.app

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One pair of 1086 x 362 ridgelines shared by the workspace, results and overlay. */
internal class LandscapeArt(val lake: ImageBitmap, val summit: ImageBitmap) {
    companion object {
        var current by mutableStateOf<LandscapeArt?>(null)
            private set

        suspend fun load(context: Context) {
            if (current != null) return
            withContext(Dispatchers.IO) {
                synchronized(this@Companion) {
                    if (current == null) {
                        val options = BitmapFactory.Options().apply { inSampleSize = 2 }
                        fun ridge(id: Int) = BitmapFactory.decodeResource(context.resources, id, options)
                            .also { it.prepareToDraw() }.asImageBitmap()
                        current = LandscapeArt(ridge(R.drawable.focus_lake), ridge(R.drawable.focus_summit))
                    }
                }
            }
        }
    }
}

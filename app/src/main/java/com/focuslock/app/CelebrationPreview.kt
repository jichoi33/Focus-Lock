package com.focuslock.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal const val CELEBRATION_PREVIEW = "celebration-preview"

@Composable
internal fun CelebrationPreview(initialMode: FocusMode, close: () -> Unit) {
    var mode by rememberSaveable { mutableStateOf(initialMode) }
    val samples = remember(mode) {
        val id = if (mode == FocusMode.Soft) SessionCompletion.SOFT else SessionCompletion.HARD
        CompletionStage.values().map { CompletedLock(id, it.previewMillis()) }
    }
    val grid = rememberLazyGridState()
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val page = selected
    if (page != null) {
        val done = { selected = null }
        BackHandler(onBack = done)
        val pager = rememberPagerState(initialPage = page) { samples.size }
        HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
            CompletionScreen(samples[index], done)
        }
        return
    }

    BackHandler(onBack = close)
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 580.dp).fillMaxSize().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Preview celebration", Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = close) { Symbol("Close", "Close") }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val columns = if (maxWidth >= 480.dp) 4 else 2
                val rows = (samples.size + columns - 1) / columns
                val thumbnail = ((maxHeight - 120.dp) / rows - 48.dp).coerceIn(80.dp, 136.dp)
                LazyVerticalGrid(GridCells.Fixed(columns), state = grid, modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            ModeControl(mode, { mode = it })
                            Caption("Tap a picture, then swipe to compare. No lock starts.")
                        }
                    }
                    items(samples.size) { index ->
                        val sample = samples[index]
                        Surface(onClick = { selected = index }, shape = MaterialTheme.shapes.large,
                            color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant)) {
                            Column(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(painterResource(sample.artwork), null, Modifier.size(thumbnail))
                                TimerValue(DurationLabels.elapsed(sample.millis), size = 17, centered = true)
                            }
                        }
                    }
                }
            }
        }
    }
}

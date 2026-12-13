package com.focuslock.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch

@Composable
internal fun CelebrationPreview(initialMode: FocusMode, close: () -> Unit) {
    val samples = remember(initialMode) {
        val hard = CompletedLock(SessionCompletion.HARD, 60 * Rule.MINUTE)
        val soft = CompletedLock(SessionCompletion.SOFT, 24 * 60 * Rule.MINUTE)
        if (initialMode == FocusMode.Soft) listOf(soft, hard) else listOf(hard, soft)
    }
    BackHandler(onBack = close)
    val pager = rememberPagerState { samples.size }
    val scope = rememberCoroutineScope()
    HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
        val sample = samples[index].copy(hasNext = index < samples.lastIndex)
        val playback = when {
            index != pager.settledPage -> CelebrationPlayback.Waiting
            pager.isScrollInProgress -> CelebrationPlayback.Leaving
            else -> CelebrationPlayback.Playing
        }
        CompletionScreen(sample, playback) {
            if (sample.hasNext) scope.launch { pager.animateScrollToPage(index + 1) }
            else close()
        }
    }
}

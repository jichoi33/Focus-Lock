package com.focuslock.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.drop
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
    var replay by remember(pager) { mutableIntStateOf(0) }
    LaunchedEffect(pager) {
        // Don't restart the outgoing page when the finger first moves.
        snapshotFlow { pager.isScrollInProgress }.drop(1).collect { moving ->
            if (!moving) replay++
        }
    }
    HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
        val sample = samples[index].copy(hasNext = index < samples.lastIndex)
        // Keep both landscapes moving during the swipe. Start a fresh celebration
        // when the pager settles, even if the page was prefetched or visited before.
        val landed = !pager.isScrollInProgress && pager.settledPage == index
        key(replay) {
            CompletionScreen(sample, playHaptic = landed) {
                if (sample.hasNext) scope.launch { pager.animateScrollToPage(index + 1) }
                else close()
            }
        }
    }
}

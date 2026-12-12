package com.focuslock.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

internal const val CELEBRATION_PREVIEW = "celebration-preview"

@Composable
internal fun CelebrationPreview(initialMode: FocusMode, close: () -> Unit) {
    val samples = remember(initialMode) {
        val hard = CompletedLock(SessionCompletion.HARD, 60 * Rule.MINUTE)
        val soft = CompletedLock(SessionCompletion.SOFT, 24 * 60 * Rule.MINUTE)
        if (initialMode == FocusMode.Soft) listOf(soft, hard) else listOf(hard, soft)
    }
    BackHandler(onBack = close)
    val pager = rememberPagerState { samples.size }
    HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
        CompletionScreen(samples[index], close)
    }
}

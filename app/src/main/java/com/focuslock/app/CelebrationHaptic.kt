package com.focuslock.app

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** View feedback follows the phone's touch feedback preference. Never buzz a hidden window. */
@Composable
internal fun rememberCelebrationHaptic(): () -> Unit {
    val view = LocalView.current
    return remember(view) {
        {
            if (view.isShown && view.hasWindowFocus()) {
                view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
                    else HapticFeedbackConstants.VIRTUAL_KEY)
            }
            Unit
        }
    }
}

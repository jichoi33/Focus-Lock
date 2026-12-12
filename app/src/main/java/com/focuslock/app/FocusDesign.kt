package com.focuslock.app

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Shared measures for the workspace, sheets and editors. */
internal object FocusDesign {
    val gutter = 22.dp
    val gap = 12.dp
    val actionHeight = 56.dp
    val card = RoundedCornerShape(20.dp)
    val segment = RoundedCornerShape(15.dp)
    val sheet = RoundedCornerShape(30.dp)
    val dock = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    val pill = RoundedCornerShape(50)
    const val pressMs = 80
    const val releaseMs = 165
    const val fadeMs = 190
    const val pageMs = 280
    const val wheelPulseMs = 22L
    const val wheelStrength = 220
    const val wheelIntervalMs = 38L
}

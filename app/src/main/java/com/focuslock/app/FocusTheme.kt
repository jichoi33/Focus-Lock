package com.focuslock.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.text.rememberTextMeasurer
import android.media.AudioAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.text.TextStyle

private val light = lightColorScheme(
    primary = Color(0xFF124FBF), onPrimary = Color.White, secondary = Color(0xFF465F87),
    secondaryContainer = Color(0xFFDBE8FF), onSecondaryContainer = Color(0xFF173F87),
    primaryContainer = Color(0xFFE9F1FF), onPrimaryContainer = Color(0xFF173F87),
    background = Color(0xFFF4F6FA), onBackground = Color(0xFF142038),
    surface = Color.White, onSurface = Color(0xFF142038),
    surfaceVariant = Color(0xFFF1F3F8), onSurfaceVariant = Color(0xFF555E70),
    surfaceContainer = Color(0xFFF6F7FA), surfaceContainerHighest = Color(0xFFDBE5F3),
    outline = Color(0xFF767F90), outlineVariant = Color(0xFFDBE1EB)
)
private val dark = darkColorScheme(
    primary = Color(0xFFA9C7FF), onPrimary = Color(0xFF102E62), secondary = Color(0xFFB1C5E4),
    secondaryContainer = Color(0xFF304C76), onSecondaryContainer = Color(0xFFE2EEFF),
    primaryContainer = Color(0xFF243A5F), onPrimaryContainer = Color(0xFFD5E4FF),
    background = Color(0xFF101725), onBackground = Color(0xFFF1F2F5),
    surface = Color(0xFF192439), onSurface = Color(0xFFF1F2F5),
    surfaceVariant = Color(0xFF243047), onSurfaceVariant = Color(0xFFC3CEE4),
    surfaceContainer = Color(0xFF1C283F), surfaceContainerHighest = Color(0xFF22324E),
    outline = Color(0xFF969EAC), outlineVariant = Color(0xFF374563)
)
private val focusType = Typography(
    headlineLarge = TextStyle(fontSize = 34.sp, lineHeight = 42.sp, letterSpacing = (-0.9).sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, letterSpacing = (-0.5).sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 27.sp, letterSpacing = (-0.3).sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
)

@Composable
internal fun FocusTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) dark else light
    MaterialTheme(colorScheme = colors, typography = focusType) {
        CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
    }
}

@Composable
internal fun breakColor() = if (isSystemInDarkTheme()) Color(0xFFFFCC77) else Color(0xFF905000)

private enum class GlyphPath(val path: String) {
    Lock("M7 10V7a5 5 0 0 1 10 0v3 M6 10h12a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2 Z M12 15v2"),
    Pause("M8 5v14 M16 5v14"),
    Alert("M10.3 4.1a2 2 0 0 1 3.4 0l8 14A2 2 0 0 1 20 21H4a2 2 0 0 1-1.7-2.9z M12 9v5 M12 17v.2"),
    Play("M7 4v16l13-8z"),
    Download("M12 3v12 M7 10l5 5 5-5 M4 17v4h16v-4"),
    Sliders("M5 3v3 M5 10v11 M12 3v9 M12 16v5 M19 3v2 M19 9v12 M3 8h4 M10 14h4 M17 7h4"),
    Chev("m9 6 6 6-6 6"),
    Edit("M16.5 4.5l3 3 M4 16 17 3a2.2 2.2 0 0 1 3 3L7 19l-4 1z"),
    List("M3 7l2 2 4-4 M3 16l2 2 4-4 M13 7h8 M13 16h8"),
    Calendar("M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z M7 3v4 M17 3v4 M3 11h18"),
    Repeat("M4 11V9a3 3 0 0 1 3-3h13l-3-3 M20 6l-3 3 M20 13v2a3 3 0 0 1-3 3H4l3 3 M4 18l3-3"),
    Check("m5 12 4 4L19 6"),
    Contrast("M22 12a10 10 0 1 0-20 0 10 10 0 1 0 20 0 M12 2v20 M15 3v18 M18 5v14"),
    Clock("M12 7v5l3 2 M22 12a10 10 0 1 0-20 0 10 10 0 1 0 20 0"),
    Chart("M4 20h16 M7 16v-4 M12 16V5 M17 16V8"),
    Search("M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0 M15 15l6 6"),
    Grid("M4 4h6v6H4z M14 4h6v6h-6z M4 14h6v6H4z M14 14h6v6h-6z"),
    Close("m6 6 12 12 M18 6 6 18")
}

@Composable
internal fun Symbol(name: String, description: String? = null, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val glyph = GlyphPath.valueOf(name)
    val path = remember(glyph) { PathParser().parsePathString(glyph.path).toPath() }
    val label = if (description == null) Modifier else Modifier.semantics { contentDescription = description }
    Canvas(modifier.size(20.dp).then(label)) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(path, tint, style = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = FocusDesign.card,
        color = colors.surface.copy(alpha = .94f),
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) { Column(content = content) }
}

@Composable
internal fun TimerCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = FocusDesign.sheet
    Column(
        modifier.fillMaxWidth()
            .background(colors.primaryContainer, shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
        content = content
    )
}

@Composable
internal fun DurationFields(value: DurationInput, onChange: (DurationInput) -> Unit) {
    val total = value.total ?: 30
    val hours = total / 60
    val minutes = total % 60
    val hourStep = DurationLabels.stepFor(hours)
    val minimumMinutes = if (hours == 0) 5 else 0
    val days = hours >= 24
    val reveal by animateFloatAsState(if (days) 1f else 0f, tween(190), label = "Day wheel")
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // Reserve both label baselines. The pager under the finger is never recreated,
        // even when a fling crosses the boundary between 23 hours and one day.
        Box(Modifier.graphicsLayer { alpha = 1f - reveal }
            .then(if (days) Modifier.clearAndSetSemantics {} else Modifier)) {
            WheelLabels("Hours", "Minutes")
        }
        BoxWithConstraints(Modifier.widthIn(max = 320.dp).fillMaxWidth()) {
            val half = maxWidth / 2
            WheelRow(clockColumns = if (reveal == 0f) 2 else 0) { rowHeight ->
                NumberWheel(if (days) "Days" else "Hours", hourStep,
                    0..DurationLabels.stepFor(Rule.MAX_LOCK_MINUTES / 60),
                    rowHeight, Modifier.weight(1f), format = { step ->
                        if (days && step < 24) "$step hours" else DurationLabels.wheelLabel(step)
                    }) { step ->
                    val nextHours = DurationLabels.hoursAt(step)
                    val nextMinutes = when {
                        nextHours >= 24 -> 0
                        nextHours == 0 && minutes == 0 -> 5
                        else -> minutes
                    }
                    onChange(DurationInput.of(nextHours * 60 + nextMinutes))
                }
                if (reveal < 1f) {
                    // Clip the sliding column, keeping its content and touch target at normal scale.
                    Box(Modifier.width(half * (1f - reveal)).height(rowHeight * 3)
                        .graphicsLayer { clip = true; alpha = 1f - reveal }, contentAlignment = Alignment.CenterStart) {
                        if (days) {
                            Text("00", Modifier.requiredWidth(half).clearAndSetSemantics {},
                                textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineLarge,
                                color = MaterialTheme.colorScheme.primary)
                        } else key(minimumMinutes) {
                            MinuteWheel("Minutes", minutes, minimumMinutes..55, rowHeight,
                                Modifier.requiredWidth(half)) { next ->
                                if (hours < 24) onChange(DurationInput.of(hours * 60 + next))
                            }
                        }
                    }
                }
            }
        }
        Caption(if (total == Rule.MAX_LOCK_MINUTES) "Maximum duration" else "")
    }
}

@Composable
internal fun WheelLabels(first: String, second: String) {
    Row(Modifier.widthIn(max = 320.dp).fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        for (label in listOf(first, second)) {
            Text(label, Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun WheelRow(modifier: Modifier = Modifier, clockColumns: Int = 0,
                      content: @Composable RowScope.(Dp) -> Unit) {
    val rowHeight = with(LocalDensity.current) { (42.sp.toDp() + 10.dp).coerceAtLeast(52.dp) }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val colors = MaterialTheme.colorScheme
        val fill = remember(colors) {
            Brush.verticalGradient(listOf(colors.primaryContainer.copy(.76f), colors.surfaceContainerHighest))
        }
        Spacer(Modifier.fillMaxWidth().height(rowHeight)
            .background(fill, FocusDesign.segment)
            .border(1.dp, colors.primary.copy(.12f), FocusDesign.segment))
        if (clockColumns > 1) {
            // This is decoration, so taps on either side still go to the wheels.
            Canvas(Modifier.fillMaxWidth().height(rowHeight)) {
                val x = size.width / clockColumns
                val radius = size.height * .044f
                for (sign in -1..1 step 2) {
                    drawCircle(colors.primary, radius, Offset(x, center.y + sign * size.height * .115f))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) { content(rowHeight) }
    }
}

// Preserve a previously saved minute until the user explicitly picks another value.
// Keep the options stable for the entire gesture, including configuration changes.
@Composable
internal fun MinuteWheel(label: String, value: Int, range: IntRange, rowHeight: Dp, modifier: Modifier,
                         onChange: (Int) -> Unit) {
    val initial = rememberSaveable(range.first, range.last) { value }
    val choices = remember(range, initial) { ((range step 5).toList() + initial).distinct().sorted() }
    NumberWheel(label, choices.indexOf(value), choices.indices, rowHeight, modifier,
        format = { choices[it].toString().padStart(2, '0') }) { onChange(choices[it]) }
}

@Composable
internal fun NumberWheel(label: String, value: Int, range: IntRange, rowHeight: Dp, modifier: Modifier,
                          format: (Int) -> String, onValueChange: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val pager = rememberPagerState(initialPage = value - range.first) { range.last - range.first + 1 }
    val listener by rememberUpdatedState(onValueChange)
    val latestValue by rememberUpdatedState(value)
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    LaunchedEffect(pager, view) {
        val context = view.context
        val motor = context.getSystemService(Vibrator::class.java)
        val pulse = VibrationEffect.createOneShot(FocusDesign.wheelPulseMs, FocusDesign.wheelStrength)
        val touch = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        var lastPulse = 0L
        snapshotFlow { pager.currentPage + range.first }.collect { selected ->
            if (selected != latestValue) {
                val now = SystemClock.uptimeMillis()
                if (now - lastPulse >= FocusDesign.wheelIntervalMs && view.isHapticFeedbackEnabled &&
                    Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0) {
                    if (motor?.hasVibrator() == true) motor.vibrate(pulse, touch)
                    else view.performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 27)
                        HapticFeedbackConstants.KEYBOARD_PRESS else HapticFeedbackConstants.VIRTUAL_KEY)
                    lastPulse = now
                }
                listener(selected)
            }
        }
    }
    val measurer = rememberTextMeasurer()
    val face = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "'tnum'")
    BoxWithConstraints(modifier) {
        // Size to the widest item once, including AM/PM and the three-digit hour values.
        val style = remember(measurer, face, range, label, constraints.maxWidth) {
            // Tabular digits share a width. Measure each shape once rather than all 60 minutes.
            val digits = Regex("[0-9]")
            val samples = range.map { format(it).replace(digits, "8") }.distinct()
            fun fits(style: TextStyle) = samples.all {
                measurer.measure(it, style, softWrap = false).size.width <= constraints.maxWidth
            }
            var result = face
            while (result.fontSize > 12.sp && !fits(result)) {
                result = result.copy(fontSize = result.fontSize * 0.94f, lineHeight = result.lineHeight * 0.94f)
            }
            result
        }
        VerticalPager(
            state = pager,
            modifier = Modifier.fillMaxWidth().height(rowHeight * 3)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val mask = Brush.verticalGradient(0f to Color.Transparent, .19f to Color.Black,
                        .81f to Color.Black, 1f to Color.Transparent)
                    onDrawWithContent {
                        drawContent()
                        drawRect(mask, blendMode = BlendMode.DstIn)
                    }
                }.clearAndSetSemantics {
                contentDescription = label
                stateDescription = format(value)
                if (range.first != range.last) {
                    progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat(),
                        steps = range.last - range.first - 1)
                    setProgress { requested ->
                        val index = requested.roundToInt().coerceIn(range) - range.first
                        scope.launch { pager.scrollToPage(index) }
                        true
                    }
                }
            },
            contentPadding = PaddingValues(vertical = rowHeight),
            flingBehavior = PagerDefaults.flingBehavior(pager, pagerSnapDistance = PagerSnapDistance.atMost(12),
                snapAnimationSpec = spring(dampingRatio = 1f, stiffness = 540f)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) { index ->
            val selected = index == pager.currentPage
            val number = index + range.first
            Box(Modifier.fillMaxSize().clickable { scope.launch { pager.animateScrollToPage(index) } },
                contentAlignment = Alignment.Center) {
                Text(format(number),
                    modifier = Modifier.graphicsLayer {
                        val position = pager.getOffsetDistanceInPages(index).coerceIn(-1.5f, 1.5f)
                        val distance = abs(position)
                        cameraDistance = 18f * density
                        rotationX = -34f * position
                        scaleX = 1f - .17f * distance
                        scaleY = scaleX
                        alpha = 1f - .16f * distance
                    },
                    style = style, maxLines = 1, softWrap = false,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)

@Composable
internal fun PrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
                          enabled: Boolean = true) {
    val input = remember { MutableInteractionSource() }
    val pressed by input.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.978f else 1f,
        animationSpec = tween(if (pressed) FocusDesign.pressMs else FocusDesign.releaseMs), label = "button press")
    val view = LocalView.current
    val dark = isSystemInDarkTheme()
    val fill = remember(dark) {
        Brush.linearGradient(if (dark) listOf(Color(0xFFB4D8FF), Color(0xFF9EBBFF))
            else listOf(Color(0xFF1B68D7), Color(0xFF2849C3)))
    }
    val background = if (enabled) Modifier.background(fill, FocusDesign.card) else Modifier
    Button({
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        onClick()
    }, modifier.fillMaxWidth().heightIn(min = FocusDesign.actionHeight)
        .graphicsLayer { scaleX = scale; scaleY = scale }.then(background),
        interactionSource = input, enabled = enabled, shape = FocusDesign.card,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onPrimary)) {
        Text(label, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
internal fun ChoiceStrip(options: List<String>, selected: Int, onChange: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup()) {
        options.forEachIndexed { index, label ->
            val active = selected == index
            Column(Modifier.weight(1f).fillMaxHeight()
                .selectable(active, role = Role.RadioButton, onClick = { onChange(index) })
                .heightIn(min = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).padding(vertical = 8.dp, horizontal = 3.dp),
                    contentAlignment = Alignment.Center) {
                    Text(label, color = if (active) colors.primary else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                }
                Box(Modifier.height(3.dp).fillMaxWidth().clip(FocusDesign.pill)
                    .background(if (active) colors.primary else colors.outlineVariant.copy(.5f)))
            }
        }
    }
}

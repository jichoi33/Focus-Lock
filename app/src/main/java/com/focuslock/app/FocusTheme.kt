package com.focuslock.app

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalInspectionMode
import android.media.AudioAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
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
    primary = Color(0xFF1659CD), onPrimary = Color.White, secondary = Color(0xFF526D97),
    primaryContainer = Color(0xFFE9F1FF), onPrimaryContainer = Color(0xFF173F87),
    background = Color(0xFFF7F9FD), onBackground = Color(0xFF142038),
    surface = Color.White, onSurface = Color(0xFF142038),
    surfaceVariant = Color(0xFFF1F3F8), onSurfaceVariant = Color(0xFF555E70),
    surfaceContainer = Color(0xFFF6F7FA), surfaceContainerHighest = Color(0xFFE9EDF4),
    outline = Color(0xFF767F90), outlineVariant = Color(0xFFE1E5EE)
)
private val dark = darkColorScheme(
    primary = Color(0xFFA9C7FF), onPrimary = Color(0xFF102E62), secondary = Color(0xFFA5BBDF),
    primaryContainer = Color(0xFF243A5F), onPrimaryContainer = Color(0xFFD5E4FF),
    background = Color(0xFF10151F), onBackground = Color(0xFFECF2FF),
    surface = Color(0xFF1D2532), onSurface = Color(0xFFECF2FF),
    surfaceVariant = Color(0xFF242B37), onSurfaceVariant = Color(0xFFBBC4D5),
    surfaceContainer = Color(0xFF202632), surfaceContainerHighest = Color(0xFF243046),
    outline = Color(0xFF969EAC), outlineVariant = Color(0xFF343D4F)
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

private enum class GlyphPath(val path: String) {
    Lock("M7 10V7a5 5 0 0 1 10 0v3 M6 10h12a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2 Z M12 15v2"),
    Sliders("M5 3v3 M5 10v11 M12 3v9 M12 16v5 M19 3v2 M19 9v12 M3 8h4 M10 14h4 M17 7h4"),
    Chev("m9 6 6 6-6 6"),
    Unlocked("M7 10V7a5 5 0 0 1 9.8-1.4 M6 10h12a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2 Z M12 15v2"),
    Edit("M16.5 4.5l3 3 M4 16 17 3a2.2 2.2 0 0 1 3 3L7 19l-4 1z"),
    List("M3 7l2 2 4-4 M3 16l2 2 4-4 M13 7h8 M13 16h8"),
    Calendar("M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z M7 3v4 M17 3v4 M3 11h18"),
    Repeat("M4 11V9a3 3 0 0 1 3-3h13l-3-3 M20 6l-3 3 M20 13v2a3 3 0 0 1-3 3H4l3 3 M4 18l3-3"),
    Check("m5 12 4 4L19 6"),
    Clock("M12 7v5l3 2 M22 12a10 10 0 1 0-20 0 10 10 0 1 0 20 0"),
    Chart("M4 20h16 M7 16v-4 M12 16V5 M17 16V8"),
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
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) { Column(content = content) }
}

@Composable
internal fun Modifier.focusRainbow(): Modifier {
    val swirl = ImageBitmap.imageResource(R.drawable.focus_rainbow)
    val backdrop = MaterialTheme.colorScheme.surface
    val motion = !LocalInspectionMode.current && ValueAnimator.areAnimatorsEnabled()
    val angle = if (motion) rememberInfiniteTransition(label = "Rainbow swirl").animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "Color rotation"
    ) else null
    return drawWithCache {
        val wash = Brush.radialGradient(listOf(backdrop.copy(alpha = .7f), backdrop.copy(alpha = 0f)),
            radius = size.minDimension.coerceAtLeast(1f) * .66f)
        // The viewport fits inside the texture's inscribed circle at every angle.
        val scaleX = size.width * 1.45f / swirl.width
        val scaleY = size.height * 1.45f / swirl.height
        onDrawBehind {
            withTransform({
                translate(center.x, center.y)
                scale(scaleX, scaleY, Offset.Zero)
                rotate(angle?.value ?: 0f, Offset.Zero)
            }) {
                drawImage(swirl, topLeft = Offset(-swirl.width / 2f, -swirl.height / 2f))
            }
            drawRect(wash)
        }
    }
}

@Composable
internal fun TimerCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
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
    val colors = MaterialTheme.colorScheme
    val total = value.total ?: 30
    val hours = total / 60
    val minutes = total % 60
    val hourStep = DurationLabels.stepFor(hours)
    val minimumMinutes = if (hours == 0) 1 else 0
    val rowHeight = with(LocalDensity.current) { (36.sp.toDp() + 12.dp).coerceAtLeast(48.dp) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        TimerValue(durationLabel(total), size = 23, centered = true)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.widthIn(max = 320.dp).fillMaxWidth()) {
            for (label in listOf("Hours", "Minutes")) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        Box(Modifier.widthIn(max = 320.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Spacer(Modifier.fillMaxWidth().height(rowHeight).background(colors.primaryContainer, MaterialTheme.shapes.large))
            Row(Modifier.fillMaxWidth()) {
                NumberWheel("Hours", hourStep, 0..DurationLabels.stepFor(Rule.MAX_LOCK_MINUTES / 60),
                    rowHeight, Modifier.weight(1f),
                    format = { DurationLabels.hoursAt(it).toString().padStart(2, '0') }) { step ->
                    val nextHours = DurationLabels.hoursAt(step)
                    val nextMinutes = if (nextHours >= 24) 0 else minutes
                    onChange(DurationInput.of((nextHours * 60 + nextMinutes).coerceAtLeast(1)))
                }
                // Preserve both columns when the next hour value jumps from 24 to 48.
                if (hours >= 24) {
                    Box(Modifier.weight(1f).height(rowHeight * 3).clearAndSetSemantics {
                        contentDescription = "Minutes fixed at zero"
                    }, contentAlignment = Alignment.Center) {
                        Text("00", style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Normal, color = colors.onSurfaceVariant)
                    }
                } else key(minimumMinutes) {
                    NumberWheel("Minutes", minutes, minimumMinutes..59, rowHeight,
                        Modifier.weight(1f), format = { it.toString().padStart(2, '0') }) { next ->
                        onChange(DurationInput.of(hours * 60 + next))
                    }
                }
            }
        }
        // Reserve the hint line so crossing 24 hours never moves the wheel.
        val hint = when {
            total == Rule.MAX_LOCK_MINUTES -> "Maximum duration"
            hours >= 24 -> "24-hour steps"
            else -> ""
        }
        Caption(hint)
    }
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
        val pulse = VibrationEffect.createOneShot(22, 220)
        val touch = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        var lastPulse = 0L
        snapshotFlow { pager.currentPage + range.first }.collect { selected ->
            if (selected != latestValue) {
                val now = SystemClock.uptimeMillis()
                if (now - lastPulse >= 38 && view.isHapticFeedbackEnabled &&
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
    VerticalPager(
        state = pager,
        modifier = modifier.height(rowHeight * 3).clearAndSetSemantics {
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
        flingBehavior = PagerDefaults.flingBehavior(pager, pagerSnapDistance = PagerSnapDistance.atMost(12)),
        horizontalAlignment = Alignment.CenterHorizontally
    ) { index ->
        val selected = index == pager.currentPage
        val number = index + range.first
        Box(Modifier.fillMaxSize().clickable { scope.launch { pager.animateScrollToPage(index) } },
            contentAlignment = Alignment.Center) {
            Text(format(number),
                modifier = Modifier.graphicsLayer {
                    val distance = abs(index - pager.currentPage - pager.currentPageOffsetFraction).coerceAtMost(1f)
                    scaleX = 1f - 0.31f * distance
                    scaleY = scaleX
                },
                style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "'tnum'"),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) colors.primary else colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)

@Composable
internal fun rainbowAccent(): Color =
    if (isSystemInDarkTheme()) Color(0xFFF0BFD9) else Color(0xFF693C5B)

@Composable
internal fun rainbowButtonColors() = ButtonDefaults.buttonColors(
    containerColor = rainbowAccent(),
    contentColor = if (isSystemInDarkTheme()) Color(0xFF371F31) else Color.White
)

@Composable
internal fun PrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
                          colors: ButtonColors = ButtonDefaults.buttonColors()) {
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(18.dp), colors = colors) {
        Text(label)
    }
}

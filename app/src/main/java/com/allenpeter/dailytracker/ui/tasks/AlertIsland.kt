package com.allenpeter.dailytracker.ui.tasks

import androidx.compose.ui.graphics.toArgb
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.ReminderTimes
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.ui.rememberHaptics
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * HIDDEN: nothing. PEEK: the small pill (a few seconds after opening the app).
 * OPEN: the full panel. SETTLE: the panel has just shrunk back into the pill, which then tucks
 * itself away into the camera a moment later — never a sudden disappearance.
 */
enum class IslandMode { HIDDEN, PEEK, OPEN, SETTLE }

/** The island peeks only once per app start, not every time Home is shown. */
internal var peekedThisLaunch = false

/**
 * The island's state, shared so it can be drawn above a sheet (the assistant) that covers Home:
 * otherwise it would sit under the sheet's dimmed backdrop and look faded.
 */
object IslandHost {
    var mode by androidx.compose.runtime.mutableStateOf(IslandMode.HIDDEN)
    var alerts by androidx.compose.runtime.mutableStateOf(emptyList<TaskAlert>())
    var today by androidx.compose.runtime.mutableStateOf(LocalDate.now())
    /** Home (which owns the alerts) is on screen. */
    var homeShowing by androidx.compose.runtime.mutableStateOf(false)
    /** How many sheets above Home are drawing the island for it. */
    var sheets by androidx.compose.runtime.mutableStateOf(0)
    var onToggle: (TaskEntity) -> Unit = {}
    var onOpen: (TaskEntity) -> Unit = {}
}

/** `var island by IslandModeRef` — reads and writes the shared island mode. */
object IslandModeRef {
    operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): IslandMode = IslandHost.mode
    operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: IslandMode) {
        IslandHost.mode = value
    }
}

/**
 * Put this inside a bottom sheet (or dialog) that opens over Home: the island is then drawn in the
 * sheet's own window, bright and on top, instead of behind its backdrop.
 */
@Composable
fun IslandOverSheet() {
    if (!IslandHost.homeShowing) return
    androidx.compose.runtime.DisposableEffect(Unit) {
        IslandHost.sheets++
        onDispose { IslandHost.sheets-- }
    }
    val host = androidx.compose.ui.platform.LocalView.current
    val mode = IslandHost.mode
    androidx.compose.ui.window.Popup(
        popupPositionProvider = TopCentre,
        onDismissRequest = { if (IslandHost.mode == IslandMode.OPEN) IslandHost.mode = IslandMode.SETTLE },
        properties = androidx.compose.ui.window.PopupProperties(
            focusable = false,
            dismissOnClickOutside = mode == IslandMode.OPEN,
            clippingEnabled = false,
        ),
    ) {
        AlertIsland(
            mode = mode,
            alerts = IslandHost.alerts,
            today = IslandHost.today,
            onMode = { IslandHost.mode = it },
            onToggle = { IslandHost.onToggle(it) },
            onOpen = { IslandHost.onOpen(it) },
            overlay = true,
            host = host,
        )
    }
}

/** Places a popup at the very top centre of the window it belongs to. */
private object TopCentre : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: androidx.compose.ui.unit.IntRect,
        windowSize: androidx.compose.ui.unit.IntSize,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        popupContentSize: androidx.compose.ui.unit.IntSize,
    ) = androidx.compose.ui.unit.IntOffset((windowSize.width - popupContentSize.width) / 2, 0)
}

private val IslandBlack = Color(0xFF0B0B0F)
private val IslandText = Color(0xFFF5F5F7)
private val IslandMuted = Color(0xFFA1A1AA)
private val Overdue = Color(0xFFFF6B5E)
/**
 * The island's own colours: they go WITH the theme without copying it — a deep base, the theme's
 * glow plus a companion glow, and a soft accent for the reminder tags. One pairing per theme,
 * picked by the theme colour's hue (violet → pink, blue → cyan, green → gold, orange → raspberry,
 * rose → purple).
 */
internal data class IslandPalette(val baseA: Color, val baseB: Color, val glowA: Color, val glowB: Color, val accent: Color)

private val IslandPalettes = listOf(
    // hue of the theme colour to the palette
    255f to IslandPalette(Color(0xFF140E30), Color(0xFF2A0D3D), Color(0xFF6E44D9), Color(0xFFE0559E), Color(0xFFF7A8D0)), // violet
    228f to IslandPalette(Color(0xFF09122C), Color(0xFF07283A), Color(0xFF2F54EB), Color(0xFF14B8C4), Color(0xFF7FE3EC)), // blue
    158f to IslandPalette(Color(0xFF05211A), Color(0xFF0A262E), Color(0xFF0B8A5F), Color(0xFFE2B33C), Color(0xFFF5D27A)), // green
    18f to IslandPalette(Color(0xFF26110A), Color(0xFF2B0C1B), Color(0xFFD9541A), Color(0xFFE8467C), Color(0xFFFFC98B)), // orange
    338f to IslandPalette(Color(0xFF270A19), Color(0xFF1B0D31), Color(0xFFD92D6B), Color(0xFF8B5CF6), Color(0xFFFFD1A6)), // rose
)

@Composable
internal fun islandPalette(): IslandPalette {
    val primary = MaterialTheme.colorScheme.primary
    return remember(primary) {
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(primary.toArgb(), hsl)
        fun dist(a: Float, b: Float) = kotlin.math.abs(a - b).let { if (it > 180f) 360f - it else it }
        IslandPalettes.minBy { dist(it.first, hsl[0]) }.second
    }
}

/** Reminder tags and labels: the palette's soft accent — matches the theme, but isn't the same colour. */
@Composable
private fun reminderTint(): Color = islandPalette().accent
private val AllClear = Color(0xFF34D399)
/** The pill's background when nothing needs attention: a calm, positive deep green. */
private val AllClearPill = Color(0xFF0E3B2A)

/** Bell in the header with a count badge; it gives a little ring when something needs attention. */
@Composable
fun BellButton(count: Int, overdue: Boolean, ringKey: Int, onClick: () -> Unit) {
    val haptic = rememberHaptics()
    val swing = remember { Animatable(0f) }
    val active = count > 0
    // While something is overdue or a reminder is waiting, the bell keeps ringing gently every few
    // seconds; a new one ([ringKey] changes) gets a longer, stronger ring first.
    LaunchedEffect(active, ringKey) {
        if (!active) {
            swing.snapTo(0f)
            return@LaunchedEffect
        }
        var strong = ringKey > 0
        while (true) {
            val angles = if (strong) listOf(22f, -20f, 18f, -16f, 14f, -12f, 9f, -6f, 3f, 0f) else listOf(16f, -14f, 10f, -7f, 3f, 0f)
            for (a in angles) swing.animateTo(a, tween(85))
            strong = false
            kotlinx.coroutines.delay(if (overdue) 2_500 else 4_000)
        }
    }
    Box {
        Surface(
            onClick = {
                haptic.click()
                onClick()
            },
            shape = CircleShape,
            color = Tracker.colors.card,
            border = BorderStroke(1.dp, Tracker.colors.line),
            modifier = Modifier
                .size(44.dp)
                .semantics {
                    contentDescription = if (count == 0) "Notifications, nothing due" else "Notifications, $count need attention"
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (count > 0) Icons.Rounded.Notifications else Icons.Rounded.NotificationsNone,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp).rotate(swing.value),
                )
            }
        }
        if (count > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .heightIn(min = 18.dp)
                    .widthIn(min = 18.dp)
                    .clip(CircleShape)
                    .background(if (overdue) Overdue else reminderTint())
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (count > 9) "9+" else "$count",
                    // White on coral (overdue); the palette's deep colour on its light accent, so it stays readable.
                    color = if (overdue) Color.White else islandPalette().baseA,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/**
 * A Dynamic Island–style panel at the top of Home: a small black pill that peeks with a summary
 * ("2 overdue · 1 reminder"), and grows into a list when tapped (or when the bell is tapped).
 */
@Composable
fun AlertIsland(
    mode: IslandMode,
    alerts: List<TaskAlert>,
    today: LocalDate,
    onMode: (IslandMode) -> Unit,
    onToggle: (TaskEntity) -> Unit,
    onOpen: (TaskEntity) -> Unit,
    /** Drawn in a popup above a sheet: no full-screen backdrop of its own. */
    overlay: Boolean = false,
    /** The view whose window owns the status bar right now (the sheet's, when over a sheet). */
    host: android.view.View? = null,
) {
    val haptic = rememberHaptics()
    // Like the phone's own island (e.g. the charging pill): while it's showing, the status bar
    // icons step aside so the island owns the top of the screen; they come back when it closes.
    val view = host ?: androidx.compose.ui.platform.LocalView.current
    val showing = mode != IslandMode.HIDDEN
    androidx.compose.runtime.DisposableEffect(showing, view) {
        val window = view.hostWindow()
        val bars = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        if (showing && bars != null) {
            bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
        onDispose {
            if (showing) bars?.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
    }
    Box(if (overlay) Modifier else Modifier.fillMaxSize()) {
        // The screen dims smoothly while the panel is open; tapping anywhere outside shrinks the
        // panel back into the pill (like an app window flying back to its icon).
        val scrim by androidx.compose.animation.core.animateFloatAsState(
            if (mode == IslandMode.OPEN) 0.32f else 0f,
            tween(if (mode == IslandMode.OPEN) 260 else 380),
            label = "scrim",
        )
        if (!overlay && scrim > 0.001f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = scrim))
                    .then(
                        if (mode == IslandMode.OPEN) {
                            Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                haptic.tick()
                                onMode(IslandMode.SETTLE)
                            }
                        } else {
                            Modifier
                        },
                    ),
            )
        }
        // Where the front camera is: most phones have a punch-hole in the middle of the top edge.
        // The island wraps around it (like iPhone's), so nothing we show is ever hidden behind it.
        val density = androidx.compose.ui.platform.LocalDensity.current
        var hole by remember { androidx.compose.runtime.mutableStateOf<CameraHole?>(null) }
        androidx.compose.runtime.LaunchedEffect(view) { hole = cameraHole(view, density) }
        val centredHole = hole?.takeIf { it.centred }
        val islandTop = centredHole?.let { (it.centerY - 18.dp).coerceAtLeast(4.dp) } ?: 8.dp
        // Nudge the compact pill so its middle sits exactly over the camera.
        val screenWidth = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
        val holeShift = centredHole?.let { it.centerX - screenWidth / 2 } ?: 0.dp
        // One black island that morphs: a small pill near the top, which grows smoothly into the
        // panel when tapped and shrinks back — the way iPhone and OnePlus islands behave.
        val open = mode == IslandMode.OPEN
        var pillShiftTarget by remember { androidx.compose.runtime.mutableStateOf(0.dp) }
        val pillShift by androidx.compose.animation.core.animateDpAsState(pillShiftTarget, tween(160), label = "pillShift")
        val radius by androidx.compose.animation.core.animateDpAsState(
            if (open) 36.dp else 20.dp,
            spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
            label = "islandRadius",
        )
        AnimatedVisibility(
            visible = showing,
            enter = scaleIn(spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.35f, transformOrigin = TransformOrigin(0.5f, 0.5f)) + fadeIn(tween(120)),
            // Tucks back into the camera: narrows and fades at the top centre.
            exit = scaleOut(tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing), targetScale = 0.2f, transformOrigin = TransformOrigin(0.5f, 0.3f)) +
                fadeOut(tween(260, delayMillis = 60)),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = islandTop, start = 10.dp, end = 10.dp),
        ) {
            // The pill's two halves fit their content (bell + count / "Overdue •"), so they differ in
            // width: the pill is nudged by half the difference to keep the camera gap over the camera.
            // All clear: the pill turns a calm green; anything to do: back to black.
            val pillColor by androidx.compose.animation.animateColorAsState(
                if (!open && alerts.isEmpty()) AllClearPill else IslandBlack,
                tween(400),
                label = "pillColor",
            )
            Box(Modifier.offset(x = if (open) 0.dp else holeShift + pillShift).clip(RoundedCornerShape(radius)).background(pillColor)) {
                AnimatedContent(
                    targetState = open,
                    transitionSpec = {
                        if (targetState) {
                            // Opening: the black pill stretches down and out, then the list fades in.
                            (fadeIn(tween(220, delayMillis = 140)) + scaleIn(tween(320, delayMillis = 80), initialScale = 0.92f, transformOrigin = TransformOrigin(0.5f, 0f)))
                                .togetherWith(fadeOut(tween(90)))
                                .using(androidx.compose.animation.SizeTransform(clip = true) { _, _ -> spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow) })
                        } else {
                            // Closing: the list fades and shrinks upward while the black shape
                            // collapses smoothly back into the pill.
                            (fadeIn(tween(180, delayMillis = 260)))
                                .togetherWith(fadeOut(tween(140)) + scaleOut(tween(260), targetScale = 0.85f, transformOrigin = TransformOrigin(0.5f, 0f)))
                                .using(androidx.compose.animation.SizeTransform(clip = true) { _, _ -> spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessLow) })
                        }
                    },
                    contentAlignment = Alignment.TopCenter,
                    label = "island",
                ) { isOpen ->
                    if (isOpen) {
                        Expanded(
                            alerts = alerts,
                            today = today,
                            // Keep the panel's text below the camera; the camera sits inside the black top.
                            topClear = centredHole?.let { (it.bottom - islandTop - 10.dp).coerceAtLeast(0.dp) } ?: 0.dp,
                            onClose = {
                                haptic.tick()
                                onMode(IslandMode.SETTLE)
                            },
                            onToggle = {
                                haptic.success()
                                onToggle(it)
                            },
                            onOpen = onOpen,
                        )
                    } else {
                        Pill(
                            alerts,
                            gap = centredHole?.let { it.width + 16.dp } ?: 24.dp,
                            onShift = { pillShiftTarget = it },
                        ) {
                            haptic.click()
                            onMode(IslandMode.OPEN)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The compact pill, centred on the camera like a real island: the bell and count on the left, the
 * label on the right, and the middle kept clear so a punch-hole camera never covers any text.
 */
@Composable
private fun Pill(
    alerts: List<TaskAlert>,
    gap: androidx.compose.ui.unit.Dp,
    onShift: (androidx.compose.ui.unit.Dp) -> Unit,
    onClick: () -> Unit,
) {
    // Each half is as wide as what it shows; the pill then moves by half the difference so the
    // camera stays centred in the gap.
    val density = androidx.compose.ui.platform.LocalDensity.current
    var leftPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var rightPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(leftPx, rightPx) {
        if (leftPx > 0 && rightPx > 0) onShift(with(density) { ((rightPx - leftPx) / 2f).toDp() })
    }
    val overdue = alerts.count { it.overdue }
    val reminders = alerts.size - overdue
    val allClear = alerts.isEmpty()
    val accent = when {
        overdue > 0 -> Overdue
        allClear -> AllClear
        else -> reminderTint()
    }
    val pulse = rememberInfiniteTransition(label = "pulse")
    val dot by pulse.animateFloat(0.7f, 1.3f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "dot")
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .height(36.dp)
            .clip(shape)
            .clickable(onClickLabel = "Show overdue tasks and reminders", onClick = onClick)
            .semantics {
                contentDescription = listOfNotNull(
                    overdue.takeIf { it > 0 }?.let { "$it overdue" },
                    reminders.takeIf { it > 0 }?.let { "$it reminders" },
                ).joinToString(", ").ifEmpty { "All clear, nothing needs attention" }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: bell + how many.
        Row(
            Modifier
                .onSizeChanged { leftPx = it.width }
                .padding(start = 6.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(24.dp).clip(CircleShape).background(accent.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (allClear) Icons.Rounded.Check else Icons.Rounded.Notifications,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(if (allClear) 16.dp else 14.dp),
                )
            }
            // Nothing to count when all is clear — just the green tick.
            if (!allClear) {
                Spacer(Modifier.width(6.dp))
                Text(if (alerts.size > 99) "99+" else "${alerts.size}", color = IslandText, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), maxLines = 1)
            }
        }
        // Middle: clear, for the camera.
        Spacer(Modifier.width(gap))
        // Right: what they are.
        Row(
            Modifier
                .onSizeChanged { rightPx = it.width }
                .padding(start = 10.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                when {
                    overdue > 0 -> "Overdue"
                    alerts.size == 1 -> "Reminder"
                    alerts.isNotEmpty() -> "Reminders"
                    else -> "All clear"
                },
                color = IslandText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
            )
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(7.dp).scale(dot).clip(CircleShape).background(accent))
        }
    }
}

/** The front camera's punch-hole at the top of the screen, in dp from the top-left corner. */
private data class CameraHole(
    val centerX: androidx.compose.ui.unit.Dp,
    val centerY: androidx.compose.ui.unit.Dp,
    val width: androidx.compose.ui.unit.Dp,
    val bottom: androidx.compose.ui.unit.Dp,
    /** Roughly in the middle of the screen (where the island sits). */
    val centred: Boolean,
)

private fun cameraHole(view: android.view.View, density: androidx.compose.ui.unit.Density): CameraHole? {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) return null
    val cutout = view.rootWindowInsets?.displayCutout ?: return null
    val r = cutout.boundingRects.filter { it.top <= 4 && it.height() > 0 }.minByOrNull { it.top } ?: return null
    val screen = view.rootView.width.takeIf { it > 0 } ?: return null
    return with(density) {
        CameraHole(
            centerX = r.exactCenterX().toDp(),
            centerY = r.exactCenterY().toDp(),
            width = r.width().toDp(),
            bottom = r.bottom.toDp(),
            centred = kotlin.math.abs(r.exactCenterX() - screen / 2f) < screen * 0.12f && r.width() < screen / 3,
        )
    }
}

/**
 * The open island, in the style of a music player's "now playing" card: a deep tinted surface
 * lit by slowly drifting ambient light in the app's colour and the alert colour.
 */
@Composable
private fun Expanded(
    alerts: List<TaskAlert>,
    today: LocalDate,
    topClear: androidx.compose.ui.unit.Dp = 0.dp,
    onClose: () -> Unit,
    onToggle: (TaskEntity) -> Unit,
    onOpen: (TaskEntity) -> Unit,
) {
    val context = LocalContext.current
    val is24 = remember { android.text.format.DateFormat.is24HourFormat(context) }
    val overdue = alerts.count { it.overdue }
    val reminders = alerts.size - overdue
    val accent = when {
        overdue > 0 -> Overdue
        reminders > 0 -> reminderTint()
        else -> AllClear
    }
    val tone = MaterialTheme.colorScheme.primary
    val base = lerp(tone, Color.Black, 0.62f)
    val baseDeep = lerp(tone, Color.Black, 0.82f)
    val drift = rememberInfiniteTransition(label = "ambient")
    // One slow full turn: two glows circle the panel so the colour keeps moving.
    val t by drift.animateFloat(0f, 1f, infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    val pal = islandPalette()
    val shape = RoundedCornerShape(32.dp)

    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                // The island's palette: a deep base, the theme's glow and a companion glow slowly
                // circling, so it matches the app without being the same colour, and keeps moving.
                drawRect(Brush.linearGradient(listOf(pal.baseA, pal.baseB), start = Offset.Zero, end = Offset(size.width, size.height)))
                val a = t * 2f * Math.PI.toFloat()
                val cx = size.width / 2f
                val cy = size.height / 2f
                val r1 = size.width * 0.8f
                val c1 = Offset(cx + kotlin.math.cos(a) * size.width * 0.35f, cy + kotlin.math.sin(a) * size.height * 0.35f)
                drawCircle(Brush.radialGradient(listOf(pal.glowA.copy(alpha = 0.50f), Color.Transparent), center = c1, radius = r1), r1, c1)
                val r2 = size.width * 0.65f
                val c2 = Offset(cx - kotlin.math.cos(a) * size.width * 0.4f, cy - kotlin.math.sin(a) * size.height * 0.4f)
                drawCircle(Brush.radialGradient(listOf(pal.glowB.copy(alpha = 0.38f), Color.Transparent), center = c2, radius = r2), r2, c2)
                // Something overdue: a faint warm glow in one corner, so it still reads as urgent.
                if (overdue > 0) {
                    val r3 = size.width * 0.5f
                    val c3 = Offset(size.width, 0f)
                    drawCircle(Brush.radialGradient(listOf(Overdue.copy(alpha = 0.18f), Color.Transparent), center = c3, radius = r3), r3, c3)
                }
            }
            .padding(start = 18.dp, end = 14.dp, bottom = 16.dp, top = 14.dp + topClear),
    ) {
        // Header: bell, a clear title, today's date, close.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(accent.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (alerts.isEmpty()) Icons.Rounded.CheckCircle else Icons.Rounded.Notifications,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (alerts.isEmpty()) "All Caught Up" else "Needs Your Attention",
                    color = IslandText,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(
                    Dates.headerDate(today),
                    color = IslandMuted,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable(onClickLabel = "Close", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = IslandText, modifier = Modifier.size(18.dp))
            }
        }

        // Summary chips: "2 Overdue", "1 Reminder".
        if (alerts.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (overdue > 0) StatChip(Icons.Rounded.ErrorOutline, "$overdue Overdue", Overdue)
                if (reminders > 0) StatChip(Icons.Rounded.Alarm, if (reminders == 1) "1 Reminder" else "$reminders Reminders", reminderTint())
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
            Spacer(Modifier.height(6.dp))
            Column(Modifier.heightIn(max = 330.dp).verticalScroll(rememberScrollState())) {
                val overdueList = alerts.filter { it.overdue }
                val reminderList = alerts.filter { !it.overdue }
                if (overdueList.isNotEmpty()) {
                    SectionLabel("Overdue", Overdue)
                    overdueList.forEach { a -> AlertRow(a, today, is24, onToggle, onOpen) }
                }
                if (reminderList.isNotEmpty()) {
                    SectionLabel("Reminders", reminderTint())
                    reminderList.forEach { a -> AlertRow(a, today, is24, onToggle, onOpen) }
                }
            }
        } else {
            Spacer(Modifier.height(10.dp))
            Text("Nothing overdue and no reminders left. Enjoy your day!", color = IslandMuted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun StatChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.18f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = color, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun SectionLabel(text: String, color: Color) {
    Text(
        text.uppercase(),
        color = color,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
        modifier = Modifier.padding(start = 2.dp, top = 8.dp, bottom = 4.dp),
    )
}

/** One task: tick circle · title with when · a small coloured time/day tag on the right. */
@Composable
private fun AlertRow(a: TaskAlert, today: LocalDate, is24: Boolean, onToggle: (TaskEntity) -> Unit, onOpen: (TaskEntity) -> Unit) {
    val t = a.task
    val color = if (a.overdue) Overdue else reminderTint()
    val zone = ZoneId.systemDefault()
    val (detail, tag) = if (a.overdue) {
        val d = t.epochDay?.let { LocalDate.ofEpochDay(it) }
        val days = d?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today) } ?: 0
        ("Was due " + (d?.let { Dates.relativeDayLabel(it, today) } ?: "earlier")) to (if (days <= 1) "1 day" else "$days days")
    } else {
        val at = t.remindAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
        val time = at?.toLocalTime()?.let { ReminderTimes.timeLabel(it, is24) } ?: "Today"
        val day = at?.toLocalDate()
        val past = t.remindAt != null && t.remindAt < System.currentTimeMillis()
        val when_ = if (day == null || day == today) (if (past) "Rang today" else "Today") else Dates.relativeDayLabel(day, today)
        when_ to time
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClickLabel = "Open task") { onOpen(t) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).clickable(onClickLabel = "Mark done") { onToggle(t) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.RadioButtonUnchecked, contentDescription = "Mark done", tint = IslandText.copy(alpha = 0.85f), modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(
                t.text.replaceFirstChar { it.uppercase() },
                color = IslandText,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(detail, color = IslandMuted, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            tag,
            color = color,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(color.copy(alpha = 0.16f))
                .padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

/** The window a view is drawn in: a dialog's or bottom sheet's own window, else the Activity's. */
private fun android.view.View.hostWindow(): android.view.Window? {
    var p: android.view.ViewParent? = parent
    while (p != null) {
        if (p is androidx.compose.ui.window.DialogWindowProvider) return p.window
        p = p.parent
    }
    return context.findActivity()?.window
}

/** The Activity behind a Compose view's context. */
private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

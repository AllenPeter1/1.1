package com.allenpeter.dailytracker.ui.tour

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.ui.components.PrimaryButton
import com.allenpeter.dailytracker.ui.theme.Tracker
import kotlin.math.roundToInt

/** The buttons and cards the tour points at. */
object TourIds {
    const val HOME = "tab_home"
    const val CALENDAR = "tab_calendar"
    const val DAYBOOK = "tab_daybook"
    const val PLUS = "plus"
    const val ASK = "ask_ai"
    const val BALANCE = "daybook_balance"
    const val GRID = "calendar_grid"
}

/**
 * One step. [target] null = a card in the middle of the screen. [tap] = the user must press the
 * lit-up button to go on (everything else is blocked); otherwise they read and press Next.
 */
data class TourStep(val target: String?, val title: String, val text: String, val tap: Boolean)

private val STEPS = listOf(
    TourStep(null, "Quick tour — 1 minute", "Let's try Daysum together. Tap the glowing buttons as we go — you can skip any time.", tap = false),
    TourStep(TourIds.DAYBOOK, "Your money", "Tap Daybook. All your income and expenses live here.", tap = true),
    TourStep(TourIds.BALANCE, "Your net amount", "Money in minus money out. It shows what you kept for the week, month or all time.", tap = false),
    TourStep(TourIds.CALENDAR, "Your calendar", "Tap Calendar to see your days.", tap = true),
    TourStep(TourIds.GRID, "Busy days", "Dots mark days with tasks or spending. Tap any day to see what you planned and spent.", tap = false),
    TourStep(TourIds.HOME, "Home", "Tap Home. Today's tasks and reminders are here.", tap = true),
    TourStep(TourIds.ASK, "Ask AI", "Type or speak, like “lunch 25” or “remind me to call Mom at 6”. Daysum adds it for you.", tap = false),
    TourStep(TourIds.PLUS, "Add your first one", "Tap + to add a task, an expense or income.", tap = true),
)

@Stable
class TourState internal constructor(private val prefs: android.content.SharedPreferences) {
    /** -1 = not running. */
    var step by mutableIntStateOf(-1)
        private set
    internal val bounds = mutableStateMapOf<String, Rect>()

    /** True for the + chooser opened from the tour's last step, so it can explain the choices. */
    var explainChooser by mutableStateOf(false)

    val active: Boolean get() = step >= 0
    val current: TourStep? get() = STEPS.getOrNull(step)
    val count: Int get() = STEPS.size

    fun start() {
        step = 0
    }

    fun next() {
        step = if (step + 1 < STEPS.size) step + 1 else -1
        if (step == -1) markDone()
    }

    fun stop() {
        step = -1
        markDone()
    }

    /** Called by the real buttons: moves on when the user pressed the one the tour asked for. */
    fun tapped(id: String) {
        val s = current ?: return
        if (s.tap && s.target == id) {
            if (id == TourIds.PLUS) explainChooser = true
            next()
        }
    }

    private fun markDone() {
        prefs.edit().putBoolean(KEY_DONE, true).putBoolean(KEY_PENDING, false).apply()
    }

    /** Start once after the first-run setup. */
    fun startIfPending() {
        if (prefs.getBoolean(KEY_PENDING, false) && !prefs.getBoolean(KEY_DONE, false)) start()
    }

    companion object {
        private const val PREFS = "tour"
        private const val KEY_DONE = "done"
        private const val KEY_PENDING = "pending"

        fun create(context: Context) = TourState(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE))

        /** First-run setup finished: show the tour when the app opens. */
        fun markPending(context: Context) {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_PENDING, true).apply()
        }
    }
}

val LocalTour = staticCompositionLocalOf<TourState?> { null }

/** Lets the tour find this element on screen. */
fun Modifier.tourTarget(id: String): Modifier = composed {
    val tour = LocalTour.current
    if (tour == null) {
        this
    } else {
        DisposableEffect(id) { onDispose { tour.bounds.remove(id) } }
        this.onGloballyPositioned { tour.bounds[id] = it.boundsInWindow() }
    }
}

/** Dims the screen, lights up one element and blocks every other touch — like a game tutorial. */
@Composable
fun TourOverlay(tour: TourState) {
    val step = tour.current ?: return
    BackHandler { tour.stop() }
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val target = step.target?.let { tour.bounds[it] }
    val pad = with(density) { 8.dp.toPx() }
    val hole = target?.let { Rect(it.left - origin.x - pad, it.top - origin.y - pad, it.right - origin.x + pad, it.bottom - origin.y + pad) }
    val pulse = rememberInfiniteTransition(label = "tourPulse")
    val p by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1200), RepeatMode.Restart), label = "p")
    val brand = MaterialTheme.colorScheme.primary

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInWindow() },
    ) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()

        // The dim layer with a see-through hole (drawing only — touches are handled below).
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(Color(0xCC0B1020))
            if (hole != null) {
                val r = CornerRadius(minOf(hole.height, hole.width) / 2f, minOf(hole.height, hole.width) / 2f).let {
                    if (hole.height > 140f) CornerRadius(28.dp.toPx()) else it
                }
                drawRoundRect(Color.Transparent, hole.topLeft, hole.size, r, blendMode = BlendMode.Clear)
                // A ring that grows and fades, pointing at the button.
                val grow = 14.dp.toPx() * p
                drawRoundRect(
                    color = brand.copy(alpha = 0.9f * (1f - p)),
                    topLeft = Offset(hole.left - grow, hole.top - grow),
                    size = Size(hole.width + grow * 2, hole.height + grow * 2),
                    cornerRadius = CornerRadius(r.x + grow, r.y + grow),
                    style = Stroke(3.dp.toPx()),
                )
                drawRoundRect(Color.White, hole.topLeft, hole.size, r, style = Stroke(2.dp.toPx()))
            }
        }

        // Touch blockers: everything except the hole (and the hole too, unless this step wants a tap).
        if (hole == null || !step.tap) {
            Blocker(0f, 0f, wPx, hPx)
        } else {
            Blocker(0f, 0f, wPx, hole.top)
            Blocker(0f, hole.bottom, wPx, hPx - hole.bottom)
            Blocker(0f, hole.top, hole.left, hole.height)
            Blocker(hole.right, hole.top, wPx - hole.right, hole.height)
        }

        // The message card: under the target if it's in the top half, above it otherwise.
        val cardModifier = when {
            hole == null -> Modifier.align(Alignment.Center)
            hole.center.y < hPx / 2 -> Modifier.offset { IntOffset(0, (hole.bottom + 16.dp.toPx()).roundToInt()) }
            else -> Modifier.align(Alignment.BottomCenter).offset { IntOffset(0, -(hPx - hole.top + 16.dp.toPx()).roundToInt()) }
        }
        AnimatedContent(
            targetState = tour.step,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
            modifier = cardModifier.padding(horizontal = 20.dp),
            label = "tourCard",
        ) { index ->
            val s = STEPS.getOrNull(index) ?: return@AnimatedContent
            TourCard(s, index, tour, waitingForTarget = s.target != null && tour.bounds[s.target] == null)
        }
    }
}

@Composable
private fun Blocker(x: Float, y: Float, w: Float, h: Float) {
    if (w <= 0f || h <= 0f) return
    val d = LocalDensity.current
    Box(
        Modifier
            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(with(d) { w.toDp() }, with(d) { h.toDp() })
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
    )
}

@Composable
private fun TourCard(s: TourStep, index: Int, tour: TourState, waitingForTarget: Boolean) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(18.dp, shape)
            .clip(shape)
            .background(Tracker.colors.card)
            .padding(18.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (index == 0) "Daysum tour" else "Step $index of ${tour.count - 1}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = tour::stop) { Text("Skip tour") }
        }
        Text(s.title, style = MaterialTheme.typography.titleLarge)
        Text(s.text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            index == 0 -> {
                Spacer(Modifier.height(4.dp))
                PrimaryButton(text = "Start the tour", onClick = tour::next)
            }
            !s.tap || waitingForTarget -> {
                Spacer(Modifier.height(4.dp))
                PrimaryButton(text = "Next", onClick = tour::next)
            }
            else -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Tap the glowing button",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

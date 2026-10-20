package com.allenpeter.dailytracker.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.LocalGroceryStore
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.domain.Category
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.ui.pressScale
import com.allenpeter.dailytracker.ui.theme.Tracker

fun Long.toColor(): Color = Color(this.toInt())

fun categoryIcon(key: String): ImageVector = when (key) {
    "restaurant" -> Icons.Rounded.Restaurant
    "grocery" -> Icons.Rounded.LocalGroceryStore
    "transport" -> Icons.Rounded.DirectionsBus
    "home" -> Icons.Rounded.Home
    "bolt" -> Icons.Rounded.Bolt
    "shopping" -> Icons.Rounded.ShoppingBag
    "health" -> Icons.Rounded.LocalHospital
    "movie" -> Icons.Rounded.Movie
    "subscription" -> Icons.Rounded.Subscriptions
    "school" -> Icons.Rounded.School
    "travel" -> Icons.Rounded.Flight
    "transfer" -> Icons.Rounded.SwapHoriz
    "salary" -> Icons.Rounded.Work
    "freelance" -> Icons.Rounded.Laptop
    "business" -> Icons.Rounded.Business
    "investment" -> Icons.AutoMirrored.Rounded.TrendingUp
    "gift" -> Icons.Rounded.CardGiftcard
    "refund" -> Icons.Rounded.Replay
    "bank" -> Icons.Rounded.AccountBalance
    "card" -> Icons.Rounded.CreditCard
    else -> Icons.Rounded.Category
}

/**
 * Category colour in the tones of the app's theme colour: each category is its own shade of the
 * theme hue — lighter, darker, a little warmer or cooler — so the Blue theme gives blues and
 * purples, Orange gives oranges, reds and golds, and so on, while categories stay apart.
 * "Other" and "Card bill" stay neutral grey. Lightened in dark mode so it reads on dark cards.
 */
@Composable
fun categoryColor(category: Category): Color {
    val primary = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val themed = themedTone(category, primary)
    return if (Tracker.colors.isDark) lerpToWhite(themed, 0.35f) else themed
}

/**
 * The deeper "ink" of a category's colour, for icons and text so they stay readable:
 * darker on light cards, lighter on dark cards. Fills (pie slices, bars) use [categoryColor].
 */
@Composable
fun categoryInk(category: Category): Color {
    val primary = androidx.compose.material3.MaterialTheme.colorScheme.primary
    return themedTone(category, primary, ink = if (Tracker.colors.isDark) Ink.Light else Ink.Dark)
}

internal enum class Ink { None, Dark, Light }

/** Hue offset from the theme colour (degrees, kept within ±45 so the theme's feel holds) and lightness. */
private data class Tone(val hueOffset: Float, val lightness: Float)

/** Soft, never neon. */
private const val SATURATION = 0.68f

private val Tones = mapOf(
    // Spending — common ones at least ~20° or clearly different lightness apart
    "Loan" to Tone(0f, 0.45f),
    "Food & Dining" to Tone(-40f, 0.52f),
    "Groceries" to Tone(40f, 0.42f),
    "Transport" to Tone(22f, 0.60f),
    "Shopping" to Tone(-22f, 0.60f),
    "Entertainment" to Tone(-45f, 0.34f),
    "Rent & Housing" to Tone(12f, 0.30f),
    "Utilities" to Tone(45f, 0.62f),
    "Health" to Tone(-12f, 0.66f),
    "Subscriptions" to Tone(30f, 0.34f),
    "Education" to Tone(-30f, 0.66f),
    "Travel" to Tone(8f, 0.62f),
    // Income
    "Salary" to Tone(-25f, 0.40f),
    "Freelance" to Tone(25f, 0.55f),
    "Business" to Tone(-45f, 0.48f),
    "Investment" to Tone(45f, 0.45f),
    "Gift" to Tone(-10f, 0.62f),
    "Refund" to Tone(15f, 0.66f),
)

private val Neutral = setOf("Other", com.allenpeter.dailytracker.domain.Categories.CARD_BILL, com.allenpeter.dailytracker.domain.Categories.TRANSFER)

internal fun themedTone(category: Category, primary: Color, ink: Ink = Ink.None): Color {
    val hsl = FloatArray(3)
    if (category.name in Neutral) {
        androidx.core.graphics.ColorUtils.colorToHSL(category.colorArgb.toInt(), hsl)
    } else {
        androidx.core.graphics.ColorUtils.colorToHSL(primary.toArgb(), hsl)
        // A category the app doesn't know (from an old backup): a stable tone from its name.
        val tone = Tones[category.name] ?: run {
            val h = (category.name.hashCode() and 0x7fffffff)
            Tone(((h % 91) - 45).toFloat(), 0.38f + (h / 91 % 28) / 100f)
        }
        hsl[0] = ((hsl[0] + tone.hueOffset) % 360f + 360f) % 360f
        hsl[1] = SATURATION
        hsl[2] = tone.lightness
    }
    when (ink) {
        Ink.Dark -> hsl[2] = minOf(hsl[2], 0.38f)
        Ink.Light -> hsl[2] = maxOf(hsl[2], 0.74f)
        Ink.None -> Unit
    }
    return Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
}

private fun lerpToWhite(c: Color, t: Float) = Color(
    red = c.red + (1f - c.red) * t,
    green = c.green + (1f - c.green) * t,
    blue = c.blue + (1f - c.blue) * t,
    alpha = c.alpha,
)

/** Rounded square with the category glyph on a soft tint of its colour. */
@Composable
fun CategoryAvatar(category: Category, modifier: Modifier = Modifier, size: Dp = 42.dp) {
    val color = categoryColor(category)
    val ink = categoryInk(category)
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(color.copy(alpha = if (Tracker.colors.isDark) 0.22f else 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(categoryIcon(category.iconKey), contentDescription = null, tint = ink, modifier = Modifier.size(size * 0.52f))
    }
}

/** White card with a hairline border — the basic building block of every screen. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    color: Color = Tracker.colors.card,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(color)
            .border(1.dp, Tracker.colors.line, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

/** Section heading with an optional action on the right ("See all"). */
@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold),
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** Pill-shaped segmented control (Today / Upcoming / Done). */
@Composable
fun SegmentedTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    selectedColor: Color = Tracker.colors.card,
    selectedContent: Color = MaterialTheme.colorScheme.onSurface,
) {
    val haptic = com.allenpeter.dailytracker.ui.rememberHaptics()
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Tracker.colors.card2)
            .padding(4.dp)
            .selectableGroup(),
    ) {
        options.forEachIndexed { i, label ->
            val selected = i == selectedIndex
            val bg by animateColorAsState(if (selected) selectedColor else Color.Transparent, tween(180), label = "seg")
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bg)
                    .selectable(selected = selected, role = Role.Tab) {
                        if (!selected) haptic.tick()
                        onSelect(i)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) selectedContent else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Circular progress ring with content in the middle. */
@Composable
fun ProgressRing(
    fraction: Float,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    stroke: Dp = 7.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    track: Color = Tracker.colors.card2,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(600), label = "ring")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = stroke.toPx()
            val d = this.size.minDimension - w
            val topLeft = Offset(w / 2, w / 2)
            drawArc(track, 0f, 360f, false, topLeft, Size(d, d), style = Stroke(w))
            if (animated > 0f) {
                drawArc(color, -90f, 360f * animated, false, topLeft, Size(d, d), style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        content()
    }
}

/** Thin rounded bar, e.g. category share or budget used. */
@Composable
fun ProgressBar(fraction: Float, color: Color, modifier: Modifier = Modifier, track: Color = Tracker.colors.card2, height: Dp = 8.dp) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(600), label = "bar")
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(track)) {
        if (animated > 0f) {
            Box(Modifier.fillMaxWidth(animated).height(height).clip(CircleShape).background(color))
        }
    }
}

/** Labelled, clearly bordered field that opens a picker (Date, Paid with, Repeat). */
@Composable
fun PickerField(
    label: String,
    value: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Tracker.colors.card)
                .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                .clickable(onClickLabel = "Change $label", onClick = onClick)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(value, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Small rounded label ("Today", "Overdue", "Monthly"). */
@Composable
fun Chip(text: String, color: Color, background: Color, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(12.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
    }
}

/** "+AED 1,250.00" in green or "−AED 40.00" in red. */
@Composable
fun signedAmount(type: TxType, cents: Long, currency: String): Pair<String, Color> {
    val c = Tracker.colors
    return if (type == TxType.INCOME) "+" + Money.format(cents, currency) to c.income
    else "−" + Money.format(cents, currency) to c.expense
}

/** Net amount with sign and colour (green when ≥ 0). */
@Composable
fun netAmount(cents: Long, currency: String): Pair<String, Color> {
    val c = Tracker.colors
    return if (cents >= 0) "+" + Money.format(cents, currency) to c.income
    else "−" + Money.format(-cents, currency) to c.expense
}

/** Friendly empty state with an optional call to action. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(76.dp).clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction, shape = RoundedCornerShape(14.dp)) { Text(actionLabel) }
        }
    }
}

/** Big full-width primary button ("Save expense", "Get started"). */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    container: Color = MaterialTheme.colorScheme.primary,
    content: Color = MaterialTheme.colorScheme.onPrimary,
) {
    val press = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = press,
        modifier = modifier.pressScale(press).fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** Round icon button with a hairline border, used in screen headers. */
@Composable
fun HeaderIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Tracker.colors.card,
        border = BorderStroke(1.dp, Tracker.colors.line),
        modifier = modifier.size(44.dp).semantics { this.contentDescription = description },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

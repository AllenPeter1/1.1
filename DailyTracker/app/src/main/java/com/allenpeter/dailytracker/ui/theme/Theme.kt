package com.allenpeter.dailytracker.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.allenpeter.dailytracker.data.ThemeMode

// Lavender palette from Daily Tracker V1 (--accent #7c6bcb → --accent-2 #5a4a9e).
private val LightColors = lightColorScheme(
    primary = Color(0xFF6A59BD),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE6E0FA),
    onPrimaryContainer = Color(0xFF221A4D),
    secondary = Color(0xFF5C5478),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEEECF5),
    onSecondaryContainer = Color(0xFF211B3A),
    tertiary = Color(0xFF0F7A63),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD4F3EA),
    onTertiaryContainer = Color(0xFF00382C),
    error = Color(0xFFDC3545),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE4E7),
    onErrorContainer = Color(0xFF5E0B14),
    background = Color(0xFFF8F7FC),
    onBackground = Color(0xFF211B3A),
    surface = Color(0xFFF8F7FC),
    onSurface = Color(0xFF211B3A),
    surfaceVariant = Color(0xFFEEECF5),
    onSurfaceVariant = Color(0xFF5C5478),
    outline = Color(0xFF8E87AB),
    outlineVariant = Color(0xFFE3E0EE),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF7F6FA),
    surfaceContainerHigh = Color(0xFFF2F0F8),
    surfaceContainerHighest = Color(0xFFEEECF5),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFB9AEF2),
    onPrimary = Color(0xFF2B1F66),
    primaryContainer = Color(0xFF473A8C),
    onPrimaryContainer = Color(0xFFE6E0FA),
    secondary = Color(0xFFC9C2E0),
    onSecondary = Color(0xFF2F2948),
    secondaryContainer = Color(0xFF3A3354),
    onSecondaryContainer = Color(0xFFE6E0F5),
    tertiary = Color(0xFF6FD9BE),
    onTertiary = Color(0xFF00382C),
    tertiaryContainer = Color(0xFF00513F),
    onTertiaryContainer = Color(0xFFD4F3EA),
    error = Color(0xFFFF8A95),
    onError = Color(0xFF5E0B14),
    errorContainer = Color(0xFF7A1A25),
    onErrorContainer = Color(0xFFFCE4E7),
    background = Color(0xFF14111F),
    onBackground = Color(0xFFE8E4F5),
    surface = Color(0xFF14111F),
    onSurface = Color(0xFFE8E4F5),
    surfaceVariant = Color(0xFF2A2540),
    onSurfaceVariant = Color(0xFFC3BCDB),
    outline = Color(0xFF8E87AB),
    outlineVariant = Color(0xFF3A3354),
    surfaceContainerLowest = Color(0xFF0F0C18),
    surfaceContainerLow = Color(0xFF1C1829),
    surfaceContainer = Color(0xFF201C2E),
    surfaceContainerHigh = Color(0xFF2A2539),
    surfaceContainerHighest = Color(0xFF342F45),
)

/** Colours Material doesn't have a slot for: income/expense and the signature gradient. */
@Immutable
data class TrackerColors(
    val income: Color,
    val incomeContainer: Color,
    val expense: Color,
    val expenseContainer: Color,
    val success: Color,
    val gradientStart: Color,
    val gradientEnd: Color,
) {
    val gradient: Brush get() = Brush.linearGradient(listOf(gradientStart, gradientEnd))
}

private val LightTracker = TrackerColors(
    income = Color(0xFF16A34A),
    incomeContainer = Color(0x1F16A34A),
    expense = Color(0xFFE11D48),
    expenseContainer = Color(0x1FE11D48),
    success = Color(0xFF28A745),
    gradientStart = Color(0xFF7C6BCB),
    gradientEnd = Color(0xFF5A4A9E),
)

private val DarkTracker = TrackerColors(
    income = Color(0xFF4ADE80),
    incomeContainer = Color(0x2E4ADE80),
    expense = Color(0xFFFB7185),
    expenseContainer = Color(0x2EFB7185),
    success = Color(0xFF4ADE80),
    gradientStart = Color(0xFF7C6BCB),
    gradientEnd = Color(0xFF5A4A9E),
)

private val LocalTrackerColors = staticCompositionLocalOf { LightTracker }

object Tracker {
    val colors: TrackerColors
        @Composable @ReadOnlyComposable get() = LocalTrackerColors.current
}

private val Base = Typography()
private fun TextStyle.serif() = copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal)
private fun TextStyle.mono() = copy(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")

/** Serif headings (like the V1 Georgia titles); tabular figures for numbers. */
private val AppTypography = Base.copy(
    displayMedium = Base.displayMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
    displaySmall = Base.displaySmall.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
    headlineMedium = Base.headlineMedium.serif(),
    headlineSmall = Base.headlineSmall.serif(),
    titleLarge = Base.titleLarge.serif(),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
    titleSmall = Base.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
    bodyLarge = Base.bodyLarge.copy(fontFeatureSettings = "tnum"),
    labelSmall = Base.labelSmall.copy(letterSpacing = 0.6.sp),
)

/** Monospace number style used for clocks and amounts, as in V1. */
object NumberStyles {
    val clockLarge: TextStyle = Base.headlineMedium.mono().copy(fontWeight = FontWeight.Bold)
    val clockSmall: TextStyle = Base.titleMedium.mono().copy(fontWeight = FontWeight.Bold)
    val amountLarge: TextStyle = Base.headlineSmall.mono().copy(fontWeight = FontWeight.Bold)
    val amount: TextStyle = Base.titleMedium.mono().copy(fontWeight = FontWeight.Bold)
    val amountSmall: TextStyle = Base.bodyMedium.mono().copy(fontWeight = FontWeight.SemiBold)
    val label: TextStyle = Base.labelSmall.mono().copy(letterSpacing = 0.8.sp)
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun DailyTrackerTheme(themeMode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalTrackerColors provides if (dark) DarkTracker else LightTracker) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

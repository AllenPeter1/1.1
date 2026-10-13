package com.allenpeter.dailytracker.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.allenpeter.dailytracker.R
import com.allenpeter.dailytracker.data.Accent
import com.allenpeter.dailytracker.data.ThemeMode

/** Plus Jakarta Sans, bundled in res/font (SIL Open Font License, see docs/font-license-OFL.txt). */
val Jakarta = FontFamily(
    Font(R.font.jakarta_regular, FontWeight.Normal),
    Font(R.font.jakarta_medium, FontWeight.Medium),
    Font(R.font.jakarta_semibold, FontWeight.SemiBold),
    Font(R.font.jakarta_bold, FontWeight.Bold),
    Font(R.font.jakarta_extrabold, FontWeight.ExtraBold),
)

/** Light and dark tints for each accent choice. [soft] is the pale background behind accent content. */
private data class AccentTones(val light: Color, val lightSoft: Color, val lightDeep: Color, val dark: Color, val darkSoft: Color)

private fun tones(accent: Accent): AccentTones = when (accent) {
    Accent.BLUE -> AccentTones(Color(0xFF2F54EB), Color(0xFFE8EDFF), Color(0xFF1D39C4), Color(0xFF8EA2FF), Color(0xFF232C52))
    Accent.GREEN -> AccentTones(Color(0xFF0B8A5F), Color(0xFFE3F6EE), Color(0xFF05603A), Color(0xFF5FD4A4), Color(0xFF173D30))
    Accent.ORANGE -> AccentTones(Color(0xFFD9541A), Color(0xFFFFEDE3), Color(0xFF9C3A0F), Color(0xFFFFA372), Color(0xFF4A2A1B))
    Accent.ROSE -> AccentTones(Color(0xFFD92D6B), Color(0xFFFDE7EF), Color(0xFF9E1A4C), Color(0xFFFF8DB5), Color(0xFF4A1F31))
    Accent.VIOLET -> AccentTones(Color(0xFF6E44D9), Color(0xFFEFE9FE), Color(0xFF4C2AA5), Color(0xFFB9A2FF), Color(0xFF30264F))
}

/** Swatch shown in Settings. */
fun accentSwatch(accent: Accent): Color = tones(accent).light

/** The same colours as the app, as plain ARGB ints, for the home-screen widget. */
data class WidgetColors(
    val background: Int,
    val text: Int,
    val muted: Int,
    val row: Int,
    val ring: Int,
    val accent: Int,
    val onAccent: Int,
    val button: Int,
    val buttonText: Int,
    val overdue: Int,
)

fun widgetColors(accent: Accent, dark: Boolean): WidgetColors {
    val t = tones(accent)
    return if (dark) {
        WidgetColors(
            background = 0xFF151B2E.toInt(), text = 0xFFF2F4F7.toInt(), muted = 0xFFC0C6D4.toInt(),
            row = 0xFF1D2438.toInt(), ring = 0xFFA3ACBD.toInt(), accent = t.dark.toArgb(), onAccent = 0xFF0B1020.toInt(),
            button = t.darkSoft.toArgb(), buttonText = t.dark.toArgb(), overdue = 0xFFFF8A80.toInt(),
        )
    } else {
        WidgetColors(
            background = 0xFFFFFFFF.toInt(), text = 0xFF101828.toInt(), muted = 0xFF475467.toInt(),
            row = 0xFFF4F6FA.toInt(), ring = 0xFF5D6679.toInt(), accent = t.light.toArgb(), onAccent = 0xFFFFFFFF.toInt(),
            button = t.lightSoft.toArgb(), buttonText = t.lightDeep.toArgb(), overdue = 0xFFC8251A.toInt(),
        )
    }
}

/** Design tokens that Material has no slot for. */
@Immutable
data class TrackerColors(
    val card: Color,
    val card2: Color,
    val line: Color,
    val faint: Color,
    val income: Color,
    val incomeSoft: Color,
    val expense: Color,
    val expenseSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    /** Hero card (accent background) and its text. */
    val hero: Color,
    val onHero: Color,
    val onHeroMuted: Color,
    val isDark: Boolean,
)

private val LocalTrackerColors = staticCompositionLocalOf {
    TrackerColors(
        Color.White, Color(0xFFEEF1F6), Color(0xFFE4E7EC), Color(0xFF5D6679), Color(0xFF0B7F57), Color(0xFFE3F6EE),
        Color(0xFFC8251A), Color(0xFFFDECEA), Color(0xFFB54708), Color(0xFFFFF4E5), Color(0xFF2F54EB), Color.White,
        Color(0xCCFFFFFF), false,
    )
}

object Tracker {
    val colors: TrackerColors
        @Composable @ReadOnlyComposable get() = LocalTrackerColors.current
}

private fun lightScheme(t: AccentTones) = lightColorScheme(
    primary = t.light,
    onPrimary = Color.White,
    primaryContainer = t.lightSoft,
    onPrimaryContainer = t.lightDeep,
    secondary = Color(0xFF475467),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEEF1F6),
    onSecondaryContainer = Color(0xFF101828),
    tertiary = Color(0xFF0B7F57),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE3F6EE),
    onTertiaryContainer = Color(0xFF05603A),
    error = Color(0xFFC8251A),
    onError = Color.White,
    errorContainer = Color(0xFFFDECEA),
    onErrorContainer = Color(0xFF7A140D),
    background = Color(0xFFF4F6FA),
    onBackground = Color(0xFF101828),
    surface = Color(0xFFF4F6FA),
    onSurface = Color(0xFF101828),
    surfaceVariant = Color(0xFFEEF1F6),
    onSurfaceVariant = Color(0xFF475467),
    outline = Color(0xFF98A2B3),
    outlineVariant = Color(0xFFE4E7EC),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFEEF1F6),
    inverseSurface = Color(0xFF1D2438),
    inverseOnSurface = Color(0xFFF2F4F7),
    inversePrimary = t.dark,
)

private fun darkScheme(t: AccentTones) = darkColorScheme(
    primary = t.dark,
    onPrimary = Color(0xFF0B1020),
    primaryContainer = t.darkSoft,
    onPrimaryContainer = Color(0xFFF2F4F7),
    secondary = Color(0xFFC0C6D4),
    onSecondary = Color(0xFF0B1020),
    secondaryContainer = Color(0xFF1D2438),
    onSecondaryContainer = Color(0xFFF2F4F7),
    tertiary = Color(0xFF3DD39B),
    onTertiary = Color(0xFF0B1020),
    tertiaryContainer = Color(0xFF173D30),
    onTertiaryContainer = Color(0xFFE3F6EE),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3B0A06),
    errorContainer = Color(0xFF4A1B17),
    onErrorContainer = Color(0xFFFDECEA),
    background = Color(0xFF0B1020),
    onBackground = Color(0xFFF2F4F7),
    surface = Color(0xFF0B1020),
    onSurface = Color(0xFFF2F4F7),
    surfaceVariant = Color(0xFF1D2438),
    onSurfaceVariant = Color(0xFFC0C6D4),
    outline = Color(0xFF6B7489),
    outlineVariant = Color(0xFF283049),
    surfaceContainerLowest = Color(0xFF0B1020),
    surfaceContainerLow = Color(0xFF151B2E),
    surfaceContainer = Color(0xFF151B2E),
    surfaceContainerHigh = Color(0xFF151B2E),
    surfaceContainerHighest = Color(0xFF1D2438),
    inverseSurface = Color(0xFFF2F4F7),
    inverseOnSurface = Color(0xFF101828),
    inversePrimary = t.light,
)

private fun lightTracker(t: AccentTones) = TrackerColors(
    card = Color.White,
    card2 = Color(0xFFEEF1F6),
    line = Color(0xFFE4E7EC),
    faint = Color(0xFF5D6679),
    income = Color(0xFF0B7F57),
    incomeSoft = Color(0xFFE3F6EE),
    expense = Color(0xFFC8251A),
    expenseSoft = Color(0xFFFDECEA),
    warning = Color(0xFFB54708),
    warningSoft = Color(0xFFFFF4E5),
    hero = t.light,
    onHero = Color.White,
    onHeroMuted = Color(0xD9FFFFFF),
    isDark = false,
)

private fun darkTracker(t: AccentTones) = TrackerColors(
    card = Color(0xFF151B2E),
    card2 = Color(0xFF1D2438),
    line = Color(0xFF283049),
    faint = Color(0xFFA3ACBD),
    income = Color(0xFF3DD39B),
    incomeSoft = Color(0xFF173D30),
    expense = Color(0xFFFF8A80),
    expenseSoft = Color(0xFF4A1B17),
    warning = Color(0xFFFDB022),
    warningSoft = Color(0xFF4A3410),
    hero = t.darkSoft,
    onHero = Color(0xFFF2F4F7),
    onHeroMuted = Color(0xFFC0C6D4),
    isDark = true,
)

private val Base = Typography()
private fun TextStyle.j(weight: FontWeight, size: Int? = null, spacing: Float? = null) = copy(
    fontFamily = Jakarta,
    fontWeight = weight,
    fontSize = size?.sp ?: fontSize,
    letterSpacing = spacing?.sp ?: letterSpacing,
)

private val AppTypography = Typography(
    displayLarge = Base.displayLarge.j(FontWeight.ExtraBold),
    displayMedium = Base.displayMedium.j(FontWeight.ExtraBold, spacing = -1f).copy(fontFeatureSettings = "tnum"),
    displaySmall = Base.displaySmall.j(FontWeight.ExtraBold, spacing = -0.5f).copy(fontFeatureSettings = "tnum"),
    headlineLarge = Base.headlineLarge.j(FontWeight.ExtraBold, spacing = -0.5f),
    headlineMedium = Base.headlineMedium.j(FontWeight.ExtraBold, 28, -0.5f),
    headlineSmall = Base.headlineSmall.j(FontWeight.ExtraBold, 22, -0.3f),
    titleLarge = Base.titleLarge.j(FontWeight.ExtraBold, 20),
    titleMedium = Base.titleMedium.j(FontWeight.Bold, 16, 0f),
    titleSmall = Base.titleSmall.j(FontWeight.Bold, 14, 0f),
    bodyLarge = Base.bodyLarge.j(FontWeight.Medium, 16, 0f),
    bodyMedium = Base.bodyMedium.j(FontWeight.Medium, 14, 0f),
    bodySmall = Base.bodySmall.j(FontWeight.Medium, 13, 0f),
    labelLarge = Base.labelLarge.j(FontWeight.Bold, 14, 0f),
    labelMedium = Base.labelMedium.j(FontWeight.Bold, 12, 0f),
    labelSmall = Base.labelSmall.j(FontWeight.SemiBold, 11, 0.2f),
)

/** Amount styles with tabular figures, so columns of numbers line up. */
object NumberStyles {
    val hero: TextStyle = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, letterSpacing = (-1).sp, fontFeatureSettings = "tnum")
    val entry: TextStyle = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.ExtraBold, fontSize = 44.sp, letterSpacing = (-1).sp, fontFeatureSettings = "tnum")
    val amount: TextStyle = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, fontFeatureSettings = "tnum")
    val amountLarge: TextStyle = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, fontFeatureSettings = "tnum")
    val small: TextStyle = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 13.sp, fontFeatureSettings = "tnum")
    val key: TextStyle = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 22.sp, fontFeatureSettings = "tnum")
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun DailyTrackerTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    accent: Accent = Accent.BLUE,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val t = tones(accent)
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
    CompositionLocalProvider(LocalTrackerColors provides if (dark) darkTracker(t) else lightTracker(t)) {
        val scheme = if (dark) darkScheme(t) else lightScheme(t)
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes) {
            // Default text/icon colour for everything not inside a Material surface. Without this,
            // headings fall back to black, which is unreadable in dark mode.
            CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
        }
    }
}

package com.kirayabook.app.ui.theme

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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kirayabook.app.R

/** Meaning colours from the spec, the same everywhere (spec: Visual design). */
@Immutable
data class KirayaColors(
    val received: Color,
    val dueSoon: Color,
    val overdue: Color,
    val vacant: Color,
    val marigold: Color,
    val teal: Color,
    val advance: Color,
)

private val LightK = KirayaColors(
    received = Color(0xFF16A34A), dueSoon = Color(0xFFD97706), overdue = Color(0xFFDC2626),
    vacant = Color(0xFF94A3B8), marigold = Color(0xFFF59E0B), teal = Color(0xFF0F766E), advance = Color(0xFF2563EB),
)
private val DarkK = KirayaColors(
    received = Color(0xFF4ADE80), dueSoon = Color(0xFFFBBF24), overdue = Color(0xFFF87171),
    vacant = Color(0xFF64748B), marigold = Color(0xFFFBBF24), teal = Color(0xFF2DD4BF), advance = Color(0xFF93C5FD),
)

val LocalKirayaColors = staticCompositionLocalOf { LightK }

private val LightScheme = lightColorScheme(
    primary = Color(0xFF0F766E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCF0EB),
    onPrimaryContainer = Color(0xFF00302B),
    secondary = Color(0xFFF59E0B),
    onSecondary = Color(0xFF1F1300),
    secondaryContainer = Color(0xFFFFE8B8),
    onSecondaryContainer = Color(0xFF3A2700),
    tertiary = Color(0xFF2563EB),
    background = Color(0xFFFAFAF7),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFF1F0EA),
    onSurfaceVariant = Color(0xFF4B5563),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFDFDFB),
    surfaceContainerHigh = Color(0xFFF4F3EE),
    surfaceContainerHighest = Color(0xFFECEBE5),
    outline = Color(0xFF8A8F98),
    outlineVariant = Color(0xFFE2E1DA),
    error = Color(0xFFDC2626),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF2DD4BF),
    onPrimary = Color(0xFF00302B),
    primaryContainer = Color(0xFF0B5A54),
    onPrimaryContainer = Color(0xFFCCF0EB),
    secondary = Color(0xFFFBBF24),
    onSecondary = Color(0xFF3A2700),
    secondaryContainer = Color(0xFF5C4100),
    onSecondaryContainer = Color(0xFFFFE8B8),
    tertiary = Color(0xFF93C5FD),
    background = Color(0xFF121614),
    onBackground = Color(0xFFECEFEE),
    surface = Color(0xFF1B201E),
    onSurface = Color(0xFFECEFEE),
    surfaceVariant = Color(0xFF29302D),
    onSurfaceVariant = Color(0xFFBFC7C4),
    surfaceContainer = Color(0xFF1B201E),
    surfaceContainerLow = Color(0xFF171C1A),
    surfaceContainerHigh = Color(0xFF242A28),
    surfaceContainerHighest = Color(0xFF2E3532),
    outline = Color(0xFF8A9592),
    outlineVariant = Color(0xFF353D3A),
    error = Color(0xFFF87171),
)

val Mukta = FontFamily(
    Font(R.font.mukta_regular, FontWeight.Normal),
    Font(R.font.mukta_medium, FontWeight.Medium),
    Font(R.font.mukta_semibold, FontWeight.SemiBold),
    Font(R.font.mukta_bold, FontWeight.Bold),
)

// Devanagari needs more line height than Latin.
private val lineStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
private fun style(size: Int, weight: FontWeight, line: Int = (size * 1.45f).toInt()) =
    TextStyle(fontFamily = Mukta, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, lineHeightStyle = lineStyle)

// Sizes from the spec: home amount 36sp bold, titles 22sp, body 16sp, captions 14sp.
private val KType = Typography(
    displayLarge = style(44, FontWeight.Bold),
    displayMedium = style(36, FontWeight.Bold),
    displaySmall = style(30, FontWeight.SemiBold),
    headlineLarge = style(28, FontWeight.Bold),
    headlineMedium = style(24, FontWeight.SemiBold),
    headlineSmall = style(22, FontWeight.SemiBold),
    titleLarge = style(22, FontWeight.SemiBold),
    titleMedium = style(18, FontWeight.SemiBold),
    titleSmall = style(16, FontWeight.Medium),
    bodyLarge = style(17, FontWeight.Normal),
    bodyMedium = style(16, FontWeight.Normal),
    bodySmall = style(14, FontWeight.Normal),
    labelLarge = style(16, FontWeight.SemiBold),
    labelMedium = style(14, FontWeight.Medium),
    labelSmall = style(12, FontWeight.Medium),
)

private val KShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun KirayaTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalKirayaColors provides if (dark) DarkK else LightK) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = KType,
            shapes = KShapes,
            content = content,
        )
    }
}

object K {
    val colors: KirayaColors
        @Composable get() = LocalKirayaColors.current
}

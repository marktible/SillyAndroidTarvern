package com.sillyandroid.tavern.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import com.sillyandroid.tavern.data.AppearanceSettings
import com.sillyandroid.tavern.data.ThemeMode

val LocalAppearance = staticCompositionLocalOf { AppearanceSettings() }

val AccentChoices = listOf(
    0xFFE8B86B, // amber (tavern)
    0xFFE57373, // rose
    0xFFBA68C8, // orchid
    0xFF7986CB, // indigo
    0xFF4FC3F7, // sky
    0xFF4DB6AC, // teal
    0xFF81C784, // sage
    0xFFFF8A65, // coral
)

private fun onColor(c: Color) = if (c.luminance() > 0.45f) Color(0xFF1B1720) else Color.White

private fun darkScheme(accent: Color, amoled: Boolean): ColorScheme {
    val bg = if (amoled) Color.Black else Color(0xFF121016)
    val surface = if (amoled) Color.Black else Color(0xFF16131B)
    return darkColorScheme(
        primary = accent,
        onPrimary = onColor(accent),
        primaryContainer = accent.copy(alpha = 0.22f).compositeOver(surface),
        onPrimaryContainer = accent.copy(alpha = 0.95f).compositeOver(Color.White),
        secondary = accent.copy(alpha = 0.8f).compositeOver(Color(0xFFB7AFC4)),
        onSecondary = Color(0xFF1B1720),
        secondaryContainer = Color(0xFF2E2838),
        onSecondaryContainer = Color(0xFFE9E2F2),
        tertiary = Color(0xFF9AD0C2),
        background = bg,
        onBackground = Color(0xFFE9E4EF),
        surface = surface,
        onSurface = Color(0xFFE9E4EF),
        surfaceVariant = if (amoled) Color(0xFF151318) else Color(0xFF26222E),
        onSurfaceVariant = Color(0xFFB9B2C4),
        surfaceContainerLowest = if (amoled) Color.Black else Color(0xFF0E0C12),
        surfaceContainerLow = if (amoled) Color(0xFF0A090C) else Color(0xFF1A1720),
        surfaceContainer = if (amoled) Color(0xFF111014) else Color(0xFF1E1A25),
        surfaceContainerHigh = if (amoled) Color(0xFF18161C) else Color(0xFF25212D),
        surfaceContainerHighest = if (amoled) Color(0xFF201D25) else Color(0xFF2D2836),
        outline = Color(0xFF5E5768),
        outlineVariant = Color(0xFF39333F),
        error = Color(0xFFFF8A80),
    )
}

private fun lightScheme(accent: Color): ColorScheme {
    // Darken accent for contrast on light surfaces
    val primary = Color(
        red = accent.red * 0.62f, green = accent.green * 0.62f, blue = accent.blue * 0.62f, alpha = 1f,
    )
    return lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = accent.copy(alpha = 0.25f).compositeOver(Color.White),
        onPrimaryContainer = Color(0xFF241A08),
        secondaryContainer = Color(0xFFEDE6F3),
        background = Color(0xFFFBF8FC),
        surface = Color(0xFFFBF8FC),
        surfaceVariant = Color(0xFFEDE8F0),
        surfaceContainerLow = Color(0xFFF5F1F7),
        surfaceContainer = Color(0xFFF0EBF3),
        surfaceContainerHigh = Color(0xFFEAE5EE),
        surfaceContainerHighest = Color(0xFFE4DFE9),
    )
}

private val AppTypography = Typography().let { t ->
    t.copy(
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = t.headlineSmall.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold),
        headlineMedium = t.headlineMedium.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold),
        bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    )
}

@Composable
fun TavernTheme(appearance: AppearanceSettings, content: @Composable () -> Unit) {
    val dark = when (appearance.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val accent = Color(appearance.accent)
    val ctx = LocalContext.current
    val scheme = when {
        appearance.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx).let { if (appearance.themeMode == ThemeMode.AMOLED) it.copy(background = Color.Black, surface = Color.Black) else it }
            else dynamicLightColorScheme(ctx)
        dark -> darkScheme(accent, appearance.themeMode == ThemeMode.AMOLED)
        else -> lightScheme(accent)
    }
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalAppearance provides appearance,
        LocalDensity provides Density(density.density, density.fontScale * appearance.fontScale),
    ) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
    }
}

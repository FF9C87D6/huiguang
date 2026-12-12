package com.huiguang.mindmap.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

val LocalChePalette = staticCompositionLocalOf { GlassTokens.palette(dark = true) }
val LocalCheDark = staticCompositionLocalOf { true }

@Composable
fun CheTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    // Reading the selected theme here keeps one source of truth: every page that
    // reads LocalChePalette (canvas, glass, nav, AI) follows a theme change at once.
    val palette = GlassTokens.palette(darkTheme, AppearancePrefs.selectedColorTheme())
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            background = palette.background,
            surface = palette.fallback,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            background = palette.background,
            surface = palette.fallback,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
        )
    }
    CompositionLocalProvider(
        LocalChePalette provides palette,
        LocalCheDark provides darkTheme,
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

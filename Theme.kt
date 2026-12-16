package com.titan.tunnel.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.titan.tunnel.data.ThemeMode

/** Palette de marque : trois fonds sombres + accents. Le mode clair est commun. */
data class TitanPalette(
    val id: String,
    val label: String,
    val accent: Color,
    val accentLight: Color,
    val accentAlt: Color,
    val bg: Color,
    val surface: Color,
    val surfaceHigh: Color
)

object TitanPalettes {
    val OceanCyan = TitanPalette(
        "ocean", "Ocean Cyan",
        accent = Color(0xFF22D3EE), accentLight = Color(0xFF0891B2), accentAlt = Color(0xFF3B82F6),
        bg = Color(0xFF0B1220), surface = Color(0xFF121B2E), surfaceHigh = Color(0xFF1A2640)
    )
    val EmeraldPulse = TitanPalette(
        "emerald", "Emerald Pulse",
        accent = Color(0xFF10B981), accentLight = Color(0xFF059669), accentAlt = Color(0xFF22D3EE),
        bg = Color(0xFF07151A), surface = Color(0xFF0F2229), surfaceHigh = Color(0xFF16313B)
    )
    val SunsetAmber = TitanPalette(
        "sunset", "Sunset Amber",
        accent = Color(0xFFF59E0B), accentLight = Color(0xFFD97706), accentAlt = Color(0xFFFB7185),
        bg = Color(0xFF140F1F), surface = Color(0xFF1E1730), surfaceHigh = Color(0xFF2A2142)
    )
    val CobaltPro = TitanPalette(
        "cobalt", "Cobalt Pro",
        accent = Color(0xFF3B82F6), accentLight = Color(0xFF2563EB), accentAlt = Color(0xFFA78BFA),
        bg = Color(0xFF0A0F24), surface = Color(0xFF111A3A), surfaceHigh = Color(0xFF1A2550)
    )

    val all = listOf(OceanCyan, EmeraldPulse, SunsetAmber, CobaltPro)
    fun byId(id: String) = all.firstOrNull { it.id == id } ?: OceanCyan
}

@Immutable
data class TitanColors(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val outline: Color,
    val text: Color,
    val textMuted: Color,
    val accent: Color,
    val accentAlt: Color,
    val success: Color,
    val warning: Color,
    val danger: Color
)

private fun TitanPalette.toColors(dark: Boolean) = if (dark) {
    TitanColors(
        true, bg, surface, surfaceHigh, Color(0xFF2A3858), Color(0xFFE8EEF9), Color(0xFF8A98B5),
        accent, accentAlt, Color(0xFF10B981), Color(0xFFF59E0B), Color(0xFFFB7185)
    )
} else {
    TitanColors(
        false, Color(0xFFF4F7FB), Color(0xFFFFFFFF), Color(0xFFE9EEF6), Color(0xFFD3DBE8),
        Color(0xFF0F172A), Color(0xFF5B6B87), accentLight, accentAlt,
        Color(0xFF059669), Color(0xFFD97706), Color(0xFFE11D48)
    )
}

val LocalTitanColors = staticCompositionLocalOf { TitanPalettes.OceanCyan.toColors(true) }

@Composable
fun TitanTheme(paletteId: String, mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val palette = TitanPalettes.byId(paletteId)
    val c = remember(palette, dark) { palette.toColors(dark) }

    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = c.bg, secondary = c.accentAlt, background = c.bg,
            surface = c.surface, surfaceVariant = c.surfaceHigh, onSurface = c.text,
            onBackground = c.text, onSurfaceVariant = c.textMuted, outline = c.outline, error = c.danger
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = Color.White, secondary = c.accentAlt, background = c.bg,
            surface = c.surface, surfaceVariant = c.surfaceHigh, onSurface = c.text,
            onBackground = c.text, onSurfaceVariant = c.textMuted, outline = c.outline, error = c.danger
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as android.app.Activity).window
            window.statusBarColor = c.bg.toArgb()
            window.navigationBarColor = c.bg.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    CompositionLocalProvider(LocalTitanColors provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.data.model.AppThemeMode
import com.example.data.model.BrandPalette
import com.example.data.model.UiSizingSettings

val LocalUiSizing = staticCompositionLocalOf { UiSizingSettings() }

@Composable
fun MbaInvoiceProTheme(
    sizing: UiSizingSettings = UiSizingSettings(),
    content: @Composable () -> Unit
) {
    val isDark = when (sizing.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val palette = sizing.brandPalette
    val primary = Color(palette.primaryHex)
    val accent = Color(palette.accentHex)

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color(0xFF06160D),
            primaryContainer = primary.copy(alpha = 0.28f),
            onPrimaryContainer = Color(0xFFD1FAE5),
            secondary = Color(0xFF6EE7B7),
            onSecondary = Color(0xFF062117),
            secondaryContainer = Color(0xFF1A2C22),
            onSecondaryContainer = Color(0xFFD1FAE5),
            background = Color(palette.darkBgHex),
            onBackground = Color(0xFFF1F5F2),
            surface = Color(0xFF141D18),
            onSurface = Color(0xFFF1F5F2),
            surfaceVariant = Color(0xFF1D2922),
            onSurfaceVariant = Color(0xFFB5C4BA),
            outline = Color(0xFF33473B),
            error = Color(0xFFF87171)
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primary.copy(alpha = 0.14f),
            onPrimaryContainer = Color(0xFF062E18),
            secondary = accent,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE7F7EE),
            onSecondaryContainer = Color(0xFF0A361E),
            background = Color(0xFFF5F8F6),
            onBackground = Color(0xFF0B0F0D),
            surface = Color.White,
            onSurface = Color(0xFF0B0F0D),
            surfaceVariant = Color(0xFFEEF3EF),
            onSurfaceVariant = Color(0xFF28332C),
            outline = Color(0xFFC8D5CD),
            error = Color(0xFFDC2626)
        )
    }

    val typography = buildAppTypography(
        fontStyle = sizing.fontStyle,
        scale = sizing.textSizeScale,
        boldDefault = sizing.boldTextDefault
    )

    CompositionLocalProvider(LocalUiSizing provides sizing) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}

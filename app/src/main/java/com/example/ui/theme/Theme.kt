package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LocalIsDarkLiquidTheme = staticCompositionLocalOf { true }

private val FluentDarkColorScheme = darkColorScheme(
    primary = FluentAzurePrimary,
    onPrimary = FluentAzureOnPrimary,
    primaryContainer = FluentAzureContainer,
    onPrimaryContainer = FluentAzureOnContainer,
    secondary = FluentCyanSecondary,
    onSecondary = Color(0xFF002438),
    secondaryContainer = FluentDarkSurfaceElevated,
    onSecondaryContainer = FluentDarkOnSurface,
    tertiary = FluentVioletTertiary,
    onTertiary = Color(0xFF0E1638),
    background = FluentDarkBackground,
    onBackground = FluentDarkOnSurface,
    surface = FluentDarkSurface,
    onSurface = FluentDarkOnSurface,
    surfaceVariant = FluentDarkSurfaceVariant,
    onSurfaceVariant = FluentDarkOnSurfaceMuted,
    surfaceContainerLowest = FluentDarkBackground,
    surfaceContainerLow = Color(0xCC0E1524),
    surfaceContainer = Color(0xB8141E30),
    surfaceContainerHigh = Color(0xCC1B273D),
    surfaceContainerHighest = Color(0xD924344F),
    outline = FluentDarkOutline,
    outlineVariant = FluentDarkOutlineSubtle,
    error = StatusErrorColor,
    onError = Color(0xFF3E000A),
    errorContainer = Color(0xFF42121A),
    onErrorContainer = Color(0xFFFFD9DE),
)

private val FluentLightColorScheme = lightColorScheme(
    primary = FluentLightPrimary,
    onPrimary = FluentLightOnPrimary,
    primaryContainer = FluentLightPrimaryContainer,
    onPrimaryContainer = FluentLightOnPrimaryContainer,
    secondary = Color(0xFF0A84FF),
    onSecondary = Color.White,
    secondaryContainer = Color(0xDDE3EFFC),
    onSecondaryContainer = FluentLightOnSurface,
    tertiary = Color(0xFF5E5CE6),
    onTertiary = Color.White,
    background = FluentLightBackground,
    onBackground = FluentLightOnSurface,
    surface = FluentLightSurface,
    onSurface = FluentLightOnSurface,
    surfaceVariant = FluentLightSurfaceVariant,
    onSurfaceVariant = FluentLightOnSurfaceMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xCCF7FAFF),
    surfaceContainer = Color(0xB8FFFFFF),
    surfaceContainerHigh = Color(0xCCEDF4FC),
    surfaceContainerHighest = Color(0xDDE1ECF8),
    outline = FluentLightOutline,
    outlineVariant = Color(0x66FFFFFF),
    error = Color(0xFFD70015),
    onError = Color.White,
    errorContainer = Color(0xFFFDE7E9),
    onErrorContainer = Color(0xFF5C0B05),
)

// Apple Liquid Glass smooth continuous-feel geometry
val FluentShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun WinDroidTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) FluentDarkColorScheme else FluentLightColorScheme
    CompositionLocalProvider(LocalIsDarkLiquidTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = WinDroidTypography,
            shapes = FluentShapes,
            content = content,
        )
    }
}

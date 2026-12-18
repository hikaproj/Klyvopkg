package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val PixelDarkColorScheme = darkColorScheme(
    primary = PixelDarkPrimary,
    onPrimary = PixelDarkOnPrimary,
    primaryContainer = PixelDarkPrimaryContainer,
    onPrimaryContainer = PixelDarkOnPrimaryContainer,
    secondary = PixelDarkSecondary,
    onSecondary = PixelDarkOnSecondary,
    secondaryContainer = PixelDarkSecondaryContainer,
    onSecondaryContainer = PixelDarkOnSecondaryContainer,
    tertiary = PixelDarkTertiary,
    onTertiary = PixelDarkOnTertiary,
    tertiaryContainer = PixelDarkTertiaryContainer,
    onTertiaryContainer = PixelDarkOnTertiaryContainer,
    background = PixelDarkBackground,
    onBackground = PixelDarkOnSurface,
    surface = PixelDarkSurface,
    onSurface = PixelDarkOnSurface,
    surfaceVariant = PixelDarkSurfaceContainer,
    onSurfaceVariant = PixelDarkOnSurfaceVariant,
    surfaceContainerLowest = PixelDarkSurfaceContainerLowest,
    surfaceContainerLow = PixelDarkSurfaceContainerLow,
    surfaceContainer = PixelDarkSurfaceContainer,
    surfaceContainerHigh = PixelDarkSurfaceContainerHigh,
    outline = PixelDarkOutline,
    outlineVariant = PixelDarkOutlineVariant
)

private val PixelLightColorScheme = lightColorScheme(
    primary = PixelBluePrimary,
    onPrimary = PixelBlueOnPrimary,
    primaryContainer = PixelBluePrimaryContainer,
    onPrimaryContainer = PixelBlueOnPrimaryContainer,
    secondary = PixelTealSecondary,
    onSecondary = PixelTealOnSecondary,
    secondaryContainer = PixelTealSecondaryContainer,
    onSecondaryContainer = PixelTealOnSecondaryContainer,
    tertiary = PixelVioletTertiary,
    onTertiary = PixelVioletOnTertiary,
    tertiaryContainer = PixelVioletTertiaryContainer,
    onTertiaryContainer = PixelVioletOnTertiaryContainer,
    background = PixelLightBackground,
    onBackground = PixelLightOnSurface,
    surface = PixelLightSurface,
    onSurface = PixelLightOnSurface,
    surfaceVariant = PixelLightSurfaceContainer,
    onSurfaceVariant = PixelLightOnSurfaceVariant,
    surfaceContainerLowest = PixelLightSurfaceContainerLowest,
    surfaceContainerLow = PixelLightSurfaceContainerLow,
    surfaceContainer = PixelLightSurfaceContainer,
    surfaceContainerHigh = PixelLightSurfaceContainerHigh,
    outline = PixelLightOutline,
    outlineVariant = PixelLightOutlineVariant
)

val KlyvoShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(34.dp)
)

@Composable
fun KlyvopkgTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> PixelDarkColorScheme
        else -> PixelLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = KlyvoTypography,
        shapes = KlyvoShapes,
        content = content
    )
}

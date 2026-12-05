package com.example.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemeMode(val id: String, val labelFr: String) {
    SYSTEM("system", "Système"),
    LIGHT("light", "Clair"),
    DARK("dark", "Sombre");

    companion object {
        fun fromId(id: String?): ThemeMode =
            entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

val KestrelShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun KestrelTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    accentTheme: AccentTheme = AccentTheme.CYAN,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val targetPrimary = if (useDark) accentTheme.darkPrimary else accentTheme.lightPrimary
    val targetPrimaryContainer = if (useDark) accentTheme.darkPrimaryContainer else accentTheme.lightPrimaryContainer
    val animatedPrimary by animateColorAsState(targetPrimary, tween(220), label = "primary")
    val animatedPrimaryContainer by animateColorAsState(targetPrimaryContainer, tween(220), label = "primaryContainer")

    val colorScheme = if (useDark) {
        darkColorScheme(
            primary = animatedPrimary,
            onPrimary = accentTheme.darkOnPrimary,
            primaryContainer = animatedPrimaryContainer,
            onPrimaryContainer = Ink100,
            secondary = ShieldGreenDark,
            onSecondary = Midnight950,
            secondaryContainer = ShieldGreenContainerDark,
            onSecondaryContainer = Ink100,
            tertiary = WarningAmberDark,
            onTertiary = Midnight950,
            tertiaryContainer = WarningAmberContainerDark,
            onTertiaryContainer = Ink100,
            background = Midnight900,
            onBackground = Ink100,
            surface = Midnight900,
            onSurface = Ink100,
            surfaceVariant = Midnight800,
            onSurfaceVariant = Ink400,
            surfaceContainerLowest = Midnight950,
            surfaceContainerLow = Midnight850,
            surfaceContainer = Midnight800,
            surfaceContainerHigh = Midnight700,
            surfaceContainerHighest = Midnight600,
            outline = Midnight600,
            outlineVariant = Midnight700,
            surfaceTint = Color.Transparent,
            error = DangerRedDark,
            onError = Midnight950
        )
    } else {
        lightColorScheme(
            primary = animatedPrimary,
            onPrimary = accentTheme.lightOnPrimary,
            primaryContainer = animatedPrimaryContainer,
            onPrimaryContainer = Ink900,
            secondary = ShieldGreenLight,
            onSecondary = Color(0xFFF8FBFF),
            secondaryContainer = ShieldGreenContainerLight,
            onSecondaryContainer = Ink900,
            tertiary = WarningAmberLight,
            onTertiary = Color(0xFFF8FBFF),
            tertiaryContainer = WarningAmberContainerLight,
            onTertiaryContainer = Ink900,
            background = IceBlue100,
            onBackground = Ink900,
            surface = IceBlue100,
            onSurface = Ink900,
            surfaceVariant = IceBlue150,
            onSurfaceVariant = Ink600,
            surfaceContainerLowest = IceBlue50,
            surfaceContainerLow = IceBlue50,
            surfaceContainer = IceBlue150,
            surfaceContainerHigh = IceBlue200,
            surfaceContainerHighest = IceBlue300,
            outline = Ink400,
            outlineVariant = IceBlue200,
            surfaceTint = Color.Transparent,
            error = DangerRedLight,
            onError = Color(0xFFF8FBFF)
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = KestrelTypography,
        shapes = KestrelShapes,
        content = content
    )
}

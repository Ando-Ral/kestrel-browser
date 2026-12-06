package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import java.util.Calendar

enum class ThemeMode(val id: String, val labelFr: String) {
    SYSTEM("system", "Système"),
    LIGHT("light", "Clair"),
    DARK("dark", "Sombre"),
    AMOLED("amoled", "OLED Noir pur"),
    SEPIA("sepia", "Sépia"),
    AUTO_SCHEDULE("auto_schedule", "Nuit auto (20h–7h)");

    companion object {
        fun fromId(id: String?): ThemeMode =
            entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

enum class CornerStyle(
    val id: String,
    val labelFr: String,
    val extraSmallDp: Int,
    val smallDp: Int,
    val mediumDp: Int,
    val largeDp: Int,
    val omniboxDp: Int
) {
    PILL("pill", "Doux Pilule", 14, 18, 22, 28, 28),
    STANDARD("standard", "Moderne", 10, 14, 18, 24, 24),
    SHARP("sharp", "Pro Carré", 4, 6, 10, 12, 12);

    companion object {
        fun fromId(id: String?): CornerStyle =
            entries.firstOrNull { it.id == id } ?: STANDARD
    }
}

fun shapesForCornerStyle(style: CornerStyle): Shapes = Shapes(
    extraSmall = RoundedCornerShape(style.extraSmallDp.dp),
    small = RoundedCornerShape(style.smallDp.dp),
    medium = RoundedCornerShape(style.mediumDp.dp),
    large = RoundedCornerShape(style.largeDp.dp),
    extraLarge = RoundedCornerShape((style.largeDp + 4).dp)
)

@Composable
fun isThemeDarkActive(themeMode: ThemeMode): Boolean {
    val systemDark = isSystemInDarkTheme()
    return when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.AMOLED -> true
        ThemeMode.SEPIA -> false
        ThemeMode.AUTO_SCHEDULE -> {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            hour >= 20 || hour < 7
        }
    }
}

fun buildStealthPrivateColorScheme(): ColorScheme = darkColorScheme(
    primary = StealthPrimary,
    onPrimary = Stealth950,
    primaryContainer = StealthPrimaryContainer,
    onPrimaryContainer = Ink100,
    secondary = Color(0xFFC4B5FD),
    onSecondary = Stealth950,
    secondaryContainer = Color(0xFF281F44),
    onSecondaryContainer = Ink100,
    tertiary = WarningAmberDark,
    onTertiary = Stealth950,
    tertiaryContainer = WarningAmberContainerDark,
    onTertiaryContainer = Ink100,
    background = Stealth900,
    onBackground = Ink100,
    surface = Stealth900,
    onSurface = Ink100,
    surfaceVariant = Stealth800,
    onSurfaceVariant = Color(0xFFB5A9D6),
    surfaceContainerLowest = Stealth950,
    surfaceContainerLow = Stealth850,
    surfaceContainer = Stealth800,
    surfaceContainerHigh = Stealth700,
    surfaceContainerHighest = Color(0xFF3E3168),
    outline = Stealth700,
    outlineVariant = Stealth800,
    surfaceTint = Color.Transparent,
    error = DangerRedDark,
    onError = Stealth950
)

fun deriveAccentColorFromSeed(seedArgb: Int, useDark: Boolean): Pair<Color, Color> {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(seedArgb, hsl)
    hsl[1] = hsl[1].coerceIn(0.42f, 0.85f)
    hsl[2] = if (useDark) 0.66f else 0.42f
    val primary = Color(ColorUtils.HSLToColor(hsl))
    hsl[2] = if (useDark) 0.24f else 0.88f
    val container = Color(ColorUtils.HSLToColor(hsl))
    return primary to container
}

@Composable
fun KestrelTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    accentTheme: AccentTheme = AccentTheme.CYAN,
    dynamicColorEnabled: Boolean = false,
    cornerStyle: CornerStyle = CornerStyle.STANDARD,
    wallpaperSeedArgb: Int = 0,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val useDark = isThemeDarkActive(themeMode)
    val isAmoled = themeMode == ThemeMode.AMOLED
    val isSepia = themeMode == ThemeMode.SEPIA

    val seedPair = if (wallpaperSeedArgb != 0) {
        deriveAccentColorFromSeed(wallpaperSeedArgb, useDark)
    } else null

    val targetPrimary = seedPair?.first ?: if (useDark) accentTheme.darkPrimary else accentTheme.lightPrimary
    val targetPrimaryContainer = seedPair?.second ?: if (useDark) accentTheme.darkPrimaryContainer else accentTheme.lightPrimaryContainer
    val animatedPrimary by animateColorAsState(targetPrimary, tween(220), label = "primary")
    val animatedPrimaryContainer by animateColorAsState(targetPrimaryContainer, tween(220), label = "primaryContainer")
    val onPrimaryResolved = if (animatedPrimary.luminance() > 0.45f) Color(0xFF0D1726) else Color(0xFFF8FBFF)

    val colorScheme = when {
        dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isSepia -> {
            val baseDynamic = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (isAmoled) {
                baseDynamic.copy(
                    background = Amoled000,
                    surface = Amoled000,
                    surfaceContainerLowest = Amoled000,
                    surfaceContainerLow = Amoled050,
                    surfaceContainer = Amoled100,
                    surfaceContainerHigh = Amoled150,
                    surfaceContainerHighest = Amoled200,
                    surfaceVariant = Amoled150,
                    outlineVariant = Amoled200,
                    surfaceTint = Color.Transparent
                )
            } else {
                baseDynamic.copy(surfaceTint = Color.Transparent)
            }
        }
        isAmoled -> darkColorScheme(
            primary = animatedPrimary,
            onPrimary = onPrimaryResolved,
            primaryContainer = animatedPrimaryContainer,
            onPrimaryContainer = Ink100,
            secondary = ShieldGreenDark,
            onSecondary = Amoled000,
            secondaryContainer = ShieldGreenContainerDark,
            onSecondaryContainer = Ink100,
            tertiary = WarningAmberDark,
            onTertiary = Amoled000,
            tertiaryContainer = WarningAmberContainerDark,
            onTertiaryContainer = Ink100,
            background = Amoled000,
            onBackground = Ink100,
            surface = Amoled000,
            onSurface = Ink100,
            surfaceVariant = Amoled150,
            onSurfaceVariant = Ink400,
            surfaceContainerLowest = Amoled000,
            surfaceContainerLow = Amoled050,
            surfaceContainer = Amoled100,
            surfaceContainerHigh = Amoled150,
            surfaceContainerHighest = Amoled200,
            outline = Amoled300,
            outlineVariant = Amoled200,
            surfaceTint = Color.Transparent,
            error = DangerRedDark,
            onError = Amoled000
        )
        isSepia -> lightColorScheme(
            primary = Color(0xFF8C4A1F),
            onPrimary = Color(0xFFFDF8EE),
            primaryContainer = Color(0xFFEAD7BE),
            onPrimaryContainer = SepiaInk900,
            secondary = Color(0xFF3E6B48),
            onSecondary = Color(0xFFFDF8EE),
            secondaryContainer = Color(0xFFD8E8D9),
            onSecondaryContainer = SepiaInk900,
            tertiary = Color(0xFFB45309),
            onTertiary = Color(0xFFFDF8EE),
            tertiaryContainer = Color(0xFFFDE6C4),
            onTertiaryContainer = SepiaInk900,
            background = Sepia100,
            onBackground = SepiaInk900,
            surface = Sepia100,
            onSurface = SepiaInk900,
            surfaceVariant = Sepia150,
            onSurfaceVariant = SepiaInk600,
            surfaceContainerLowest = Sepia50,
            surfaceContainerLow = Sepia50,
            surfaceContainer = Sepia150,
            surfaceContainerHigh = Sepia200,
            surfaceContainerHighest = Sepia300,
            outline = SepiaInk600,
            outlineVariant = Sepia200,
            surfaceTint = Color.Transparent,
            error = DangerRedLight,
            onError = Color(0xFFFDF8EE)
        )
        useDark -> darkColorScheme(
            primary = animatedPrimary,
            onPrimary = onPrimaryResolved,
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
        else -> lightColorScheme(
            primary = animatedPrimary,
            onPrimary = onPrimaryResolved,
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
        shapes = shapesForCornerStyle(cornerStyle),
        content = content
    )
}

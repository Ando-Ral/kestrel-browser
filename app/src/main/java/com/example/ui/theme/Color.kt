package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Soft Comfortable Midnight Slate-Blue Dark Foundations (lifted, not pitch-dark)
val Midnight950 = Color(0xFF131B29)
val Midnight900 = Color(0xFF182234)
val Midnight850 = Color(0xFF1F2B40)
val Midnight800 = Color(0xFF26344D)
val Midnight700 = Color(0xFF2F405E)
val Midnight600 = Color(0xFF394D70)

// Pure OLED AMOLED Foundations (#000000 battery-saving dark)
val Amoled000 = Color(0xFF000000)
val Amoled050 = Color(0xFF07090D)
val Amoled100 = Color(0xFF0D1117)
val Amoled150 = Color(0xFF151B24)
val Amoled200 = Color(0xFF1E2633)
val Amoled300 = Color(0xFF2B3648)

// Warm Paper Sepia Eye-Care Foundations
val Sepia50 = Color(0xFFFBF6EC)
val Sepia100 = Color(0xFFF4ECDC)
val Sepia150 = Color(0xFFECE1CC)
val Sepia200 = Color(0xFFE0D1B6)
val Sepia300 = Color(0xFFCBB898)
val SepiaInk900 = Color(0xFF3A2A1C)
val SepiaInk600 = Color(0xFF6B5744)

// Stealth Obsidian-Violet Private Browsing Foundations
val Stealth950 = Color(0xFF0E0B18)
val Stealth900 = Color(0xFF151024)
val Stealth850 = Color(0xFF1D1633)
val Stealth800 = Color(0xFF251D40)
val Stealth700 = Color(0xFF332856)
val StealthPrimary = Color(0xFFA78BFA)
val StealthPrimaryContainer = Color(0xFF2E2252)

// Soft Ice-Blue White Light Foundations ("bleu un peu blanc", zero harsh glare)
val IceBlue50 = Color(0xFFF6F9FE)   // Soft alabaster-blue cards
val IceBlue100 = Color(0xFFEDF3FB)  // Main airy ice-blue-white background
val IceBlue150 = Color(0xFFE4ECF8)  // Subtle container fill
val IceBlue200 = Color(0xFFD9E5F5)  // Elevated surface & hairline border
val IceBlue300 = Color(0xFFCADAEF)  // Strong subtle dividers

// Crisp Cool Ink Hierarchy
val Ink900 = Color(0xFF0F1E36)
val Ink600 = Color(0xFF4B5E7A)
val Ink400 = Color(0xFF8C9EB8)
val Ink100 = Color(0xFFEDF3FC)

// Clean Semantic Status
val ShieldGreenLight = Color(0xFF059669)
val ShieldGreenContainerLight = Color(0xFFDCF5EC)
val ShieldGreenDark = Color(0xFF34D399)
val ShieldGreenContainerDark = Color(0xFF16362F)

val WarningAmberLight = Color(0xFFD97706)
val WarningAmberContainerLight = Color(0xFFFEF3C7)
val WarningAmberDark = Color(0xFFFBBF24)
val WarningAmberContainerDark = Color(0xFF382D18)

val DangerRedLight = Color(0xFFDC2626)
val DangerRedDark = Color(0xFFFB7185)

// Crisp, Luminous Accent Palettes over soft Ice-Blue White & Midnight-Blue surfaces
enum class AccentTheme(
    val id: String,
    val labelFr: String,
    val lightPrimary: Color,
    val lightPrimaryContainer: Color,
    val darkPrimary: Color,
    val darkPrimaryContainer: Color,
    val lightOnPrimary: Color = Color(0xFFF8FBFF),
    val darkOnPrimary: Color = Color(0xFF0D1726)
) {
    CYAN(
        id = "cyan",
        labelFr = "Bleu Azur",
        lightPrimary = Color(0xFF0284C7),
        lightPrimaryContainer = Color(0xFFD8EEFC),
        darkPrimary = Color(0xFF38BDF8),
        darkPrimaryContainer = Color(0xFF1B3A54)
    ),
    COBALT(
        id = "cobalt",
        labelFr = "Cobalt",
        lightPrimary = Color(0xFF2563EB),
        lightPrimaryContainer = Color(0xFFDCE7FE),
        darkPrimary = Color(0xFF60A5FA),
        darkPrimaryContainer = Color(0xFF1E355E)
    ),
    AURORA(
        id = "aurora",
        labelFr = "Violet",
        lightPrimary = Color(0xFF7C3AED),
        lightPrimaryContainer = Color(0xFFE9E0FD),
        darkPrimary = Color(0xFFA78BFA),
        darkPrimaryContainer = Color(0xFF2C2654)
    ),
    EMERALD(
        id = "emerald",
        labelFr = "Émeraude",
        lightPrimary = Color(0xFF059669),
        lightPrimaryContainer = Color(0xFFD7F3E8),
        darkPrimary = Color(0xFF34D399),
        darkPrimaryContainer = Color(0xFF183A35)
    ),
    CORAL(
        id = "coral",
        labelFr = "Corail",
        lightPrimary = Color(0xFFE11D48),
        lightPrimaryContainer = Color(0xFFFCE0E7),
        darkPrimary = Color(0xFFFB7185),
        darkPrimaryContainer = Color(0xFF422134)
    ),
    AMBER(
        id = "amber",
        labelFr = "Mandarine",
        lightPrimary = Color(0xFFEA580C),
        lightPrimaryContainer = Color(0xFFFDE6D7),
        darkPrimary = Color(0xFFFB923C),
        darkPrimaryContainer = Color(0xFF402C20)
    ),
    GRAPHITE(
        id = "graphite",
        labelFr = "Monochrome",
        lightPrimary = Color(0xFF1E293B),
        lightPrimaryContainer = Color(0xFFE1E8F2),
        darkPrimary = Color(0xFFEDF3FC),
        darkPrimaryContainer = Color(0xFF2D3C56),
        lightOnPrimary = Color(0xFFF8FBFF),
        darkOnPrimary = Color(0xFF131B29)
    );

    companion object {
        fun fromId(id: String?): AccentTheme =
            entries.firstOrNull { it.id == id } ?: CYAN
    }
}

package com.example.ui.theme

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.example.R

// Studio Obsidian Dark Palette
val StudioBackgroundDark = Color(0xFF090E1A)
val StudioSurfaceDark = Color(0xFF111827)
val StudioSurfaceVariantDark = Color(0xFF1A2334)
val StudioSurfaceElevatedDark = Color(0xFF222E44)
val StudioBorderDark = Color(0xFF2B3952)

val CyanPrimary = Color(0xFF22D3EE)
val CyanOnPrimary = Color(0xFF042F3A)
val CyanContainer = Color(0xFF0E4A5C)
val CyanOnContainer = Color(0xFFA5F3FC)

val EmeraldSecondary = Color(0xFF34D399)
val EmeraldOnSecondary = Color(0xFF033122)
val EmeraldContainer = Color(0xFF0B4B36)
val EmeraldOnContainer = Color(0xFFA7F3D0)

val AmberTertiary = Color(0xFFFBBF24)
val AmberOnTertiary = Color(0xFF3B2600)
val AmberContainer = Color(0xFF573B06)
val AmberOnContainer = Color(0xFFFDE68A)

val ErrorRed = Color(0xFFF87171)
val OnErrorRed = Color(0xFF450A0A)
val ErrorContainerDark = Color(0xFF5C1919)
val OnErrorContainerDark = Color(0xFFFECACA)

val TextPrimaryDark = Color(0xFFF1F5F9)
val TextSecondaryDark = Color(0xFF94A3B8)

// Crisp Light Studio Alternative
val StudioBackgroundLight = Color(0xFFF4F8FB)
val StudioSurfaceLight = Color(0xFFFFFFFF)
val StudioSurfaceVariantLight = Color(0xFFE6EEF5)
val StudioBorderLight = Color(0xFFCBD8E6)

val CyanPrimaryLight = Color(0xFF0891B2)
val CyanOnPrimaryLight = Color(0xFFFFFFFF)
val CyanContainerLight = Color(0xFFCFFAFE)
val CyanOnContainerLight = Color(0xFF083344)

val EmeraldSecondaryLight = Color(0xFF059669)
val EmeraldOnSecondaryLight = Color(0xFFFFFFFF)
val EmeraldContainerLight = Color(0xFFD1FAE5)
val EmeraldOnContainerLight = Color(0xFF064E3B)

val AmberTertiaryLight = Color(0xFFD97706)
val AmberOnTertiaryLight = Color(0xFFFFFFFF)
val AmberContainerLight = Color(0xFFFEF3C7)
val AmberOnContainerLight = Color(0xFF451A03)

val TextPrimaryLight = Color(0xFF0F172A)
val TextSecondaryLight = Color(0xFF475569)

// Telegram Brand Light-Blue Accent
val TelegramBlue = Color(0xFF2AABEE)
val TelegramBlueDeep = Color(0xFF229ED9)
val TelegramBlueTint = Color(0xFF38BDF8)
val TelegramOnBlue = Color(0xFFFFFFFF)

data class FolderColorOption(
    val hex: String,
    val label: String,
    @StringRes val labelRes: Int,
    val color: Color
)

val StudioFolderColorOptions = listOf(
    FolderColorOption("#0891B2", "Medical Cyan", R.string.folder_color_cyan, CyanPrimaryLight),
    FolderColorOption("#059669", "Emerald Green", R.string.folder_color_emerald, EmeraldSecondaryLight),
    FolderColorOption("#D97706", "Amber", R.string.folder_color_amber, AmberTertiaryLight),
    FolderColorOption("#7C3AED", "Purple", R.string.folder_color_purple, Color(0xFF7C3AED)),
    FolderColorOption("#DC2626", "Red", R.string.folder_color_red, Color(0xFFDC2626)),
    FolderColorOption("#2563EB", "Royal Blue", R.string.folder_color_royal_blue, Color(0xFF2563EB))
)

fun resolveFolderColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: IllegalArgumentException) {
        fallback
    }
}


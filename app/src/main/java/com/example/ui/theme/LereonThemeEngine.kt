package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

enum class ThemeSurfaceMode(val label: String, val subtitle: String) {
    AUTO("Preset", "Uses each preset's natural Light, Dark, or AMOLED surface"),
    DARK("Dark", "Deep slate surfaces tuned for low-glare coding"),
    AMOLED("AMOLED", "True OLED black surfaces for maximum battery & contrast"),
    LIGHT("Light", "Crisp daylight surfaces with dark ink typography");

    companion object {
        fun fromRaw(raw: String?): ThemeSurfaceMode {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AUTO
        }
    }
}

data class ThemePresetSpec(
    val name: String,
    val category: String,
    val primary: Long,
    val secondary: Long,
    val defaultSurfaceMode: ThemeSurfaceMode
)

object LereonThemeEngine {

    val curatedPresets: List<ThemePresetSpec> = listOf(
        // Signature & Metallic
        ThemePresetSpec("Metallic Cobalt (Logo)", "Signature", 0xFF00D8FF, 0xFF7C4DFF, ThemeSurfaceMode.DARK),
        ThemePresetSpec("Brushed Titanium", "Signature", 0xFFCFD8DC, 0xFF00E5FF, ThemeSurfaceMode.DARK),
        ThemePresetSpec("Obsidian Chrome", "Signature", 0xFFE0E7FF, 0xFF2979FF, ThemeSurfaceMode.DARK),
        // Classic IDE & High-Contrast Dark
        ThemePresetSpec("VS Code Dark", "IDE Classic", 0xFF007ACC, 0xFF4EC9B0, ThemeSurfaceMode.DARK),
        ThemePresetSpec("Cyberpunk Dark", "IDE Classic", 0xFF00E5FF, 0xFFFF7043, ThemeSurfaceMode.DARK),
        ThemePresetSpec("AMOLED True Black", "IDE Classic", 0xFF00E5FF, 0xFFFF7043, ThemeSurfaceMode.AMOLED),
        ThemePresetSpec("Dracula", "IDE Classic", 0xFFBD93F9, 0xFFFF79C6, ThemeSurfaceMode.DARK),
        ThemePresetSpec("Monokai Pro", "IDE Classic", 0xFFA6E22E, 0xFFFD971F, ThemeSurfaceMode.DARK),
        ThemePresetSpec("Nordic Frost", "IDE Classic", 0xFF88C0D0, 0xFF81A1C1, ThemeSurfaceMode.DARK),
        // Light & Pastel
        ThemePresetSpec("Clean Pearl White (Light)", "Light & Pastel", 0xFF2962FF, 0xFFFF4081, ThemeSurfaceMode.LIGHT),
        ThemePresetSpec("Sakura Blossom (Pink & White)", "Light & Pastel", 0xFFD81B60, 0xFF7C4DFF, ThemeSurfaceMode.LIGHT),
        ThemePresetSpec("Strawberry Milk (Pastel Pink)", "Light & Pastel", 0xFFE91E63, 0xFF8E24AA, ThemeSurfaceMode.LIGHT),
        ThemePresetSpec("Sky Blue & Cloud White", "Light & Pastel", 0xFF0288D1, 0xFF00BFA5, ThemeSurfaceMode.LIGHT),
        ThemePresetSpec("Rose Gold & Champagne", "Light & Pastel", 0xFFC2185B, 0xFFEF6C00, ThemeSurfaceMode.LIGHT),
        ThemePresetSpec("Lavender Blossom", "Light & Pastel", 0xFF7B1FA2, 0xFF00ACC1, ThemeSurfaceMode.LIGHT),
        ThemePresetSpec("Mint & Cotton Candy", "Light & Pastel", 0xFF00897B, 0xFFD81B60, ThemeSurfaceMode.LIGHT),
        ThemePresetSpec("Peach & Sunset Coral", "Light & Pastel", 0xFFE64A19, 0xFFF9A825, ThemeSurfaceMode.LIGHT)
    )

    val customColorSwatches: List<Long> = listOf(
        0xFF00D8FF, 0xFF2979FF, 0xFF7C4DFF, 0xFF00E676,
        0xFFFF4081, 0xFFFF7043, 0xFFFFCA28, 0xFF26A69A,
        0xFFEC407A, 0xFFAB47BC, 0xFF42A5F5, 0xFFA6E22E
    )

    fun resolveEffectiveSurfaceMode(
        themePreset: String,
        requestedMode: ThemeSurfaceMode
    ): ThemeSurfaceMode {
        if (requestedMode != ThemeSurfaceMode.AUTO) return requestedMode
        val preset = curatedPresets.firstOrNull { it.name.equals(themePreset, ignoreCase = true) }
        if (preset != null) return preset.defaultSurfaceMode
        return when {
            themePreset.contains("AMOLED", ignoreCase = true) -> ThemeSurfaceMode.AMOLED
            themePreset.contains("(Light)", ignoreCase = true) ||
                themePreset.contains("Pearl White", ignoreCase = true) ||
                themePreset.contains("Cloud White", ignoreCase = true) -> ThemeSurfaceMode.LIGHT
            else -> ThemeSurfaceMode.DARK
        }
    }

    fun buildWorkspaceColorScheme(
        primaryColor: Long,
        secondaryColor: Long,
        themePreset: String,
        surfaceModeRaw: String
    ): ColorScheme {
        val effectiveMode = resolveEffectiveSurfaceMode(themePreset, ThemeSurfaceMode.fromRaw(surfaceModeRaw))
        val isMetallic = themePreset.contains("Metallic", ignoreCase = true) ||
            themePreset.contains("Titanium", ignoreCase = true) ||
            themePreset.contains("Chrome", ignoreCase = true)
        val rawPrimary = Color(primaryColor)
        val rawSecondary = Color(secondaryColor)

        return if (effectiveMode == ThemeSurfaceMode.LIGHT) {
            val safePrimary = ensureReadableLightAccent(
                if (primaryColor == 0xFFE0E0E0L || primaryColor == 0xFFFFFFFFL) Color(0xFF1E40AF) else rawPrimary
            )
            val safeSecondary = ensureReadableLightAccent(
                if (secondaryColor == 0xFFFFFFFFL || secondaryColor == 0xFFFFF0F5L || secondaryColor == 0xFFF3E5F5L) {
                    Color(0xFF7C3AED)
                } else {
                    rawSecondary
                }
            )
            lightColorScheme(
                primary = safePrimary,
                onPrimary = contrastOn(safePrimary),
                primaryContainer = safePrimary.copy(alpha = 0.14f),
                onPrimaryContainer = Color(0xFF0F172A),
                secondary = safeSecondary,
                onSecondary = contrastOn(safeSecondary),
                secondaryContainer = safeSecondary.copy(alpha = 0.14f),
                onSecondaryContainer = Color(0xFF1E1B4B),
                tertiary = safeSecondary,
                background = Color(0xFFF6F8FC),
                onBackground = Color(0xFF111827),
                surface = Color(0xFFFFFFFF),
                onSurface = Color(0xFF111827),
                surfaceVariant = Color(0xFFEAEFF7),
                onSurfaceVariant = Color(0xFF475569),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFF8FAFC),
                surfaceContainer = Color(0xFFF1F5F9),
                surfaceContainerHigh = Color(0xFFE8EEF7),
                surfaceContainerHighest = Color(0xFFDDE5F0),
                outline = Color(0xFF94A3B8),
                outlineVariant = Color(0xFFCBD5E1),
                error = Color(0xFFDC2626),
                onError = Color.White
            )
        } else {
            val isAmoled = effectiveMode == ThemeSurfaceMode.AMOLED
            val bg = when {
                isAmoled -> Color(0xFF000000)
                isMetallic -> Color(0xFF050A16)
                else -> Color(0xFF0F0F16)
            }
            val surf = when {
                isAmoled -> Color(0xFF07080D)
                isMetallic -> Color(0xFF0B152C)
                else -> Color(0xFF14141E)
            }
            val surfVar = when {
                isAmoled -> Color(0xFF12141E)
                isMetallic -> Color(0xFF12203E)
                else -> Color(0xFF1E1E2C)
            }
            val surfHigh = when {
                isAmoled -> Color(0xFF191C28)
                isMetallic -> Color(0xFF1A2B4F)
                else -> Color(0xFF252536)
            }
            darkColorScheme(
                primary = rawPrimary,
                onPrimary = contrastOn(rawPrimary),
                primaryContainer = rawPrimary.copy(alpha = 0.22f),
                onPrimaryContainer = Color(0xFFF8FAFC),
                secondary = rawSecondary,
                onSecondary = contrastOn(rawSecondary),
                secondaryContainer = rawSecondary.copy(alpha = 0.22f),
                onSecondaryContainer = Color(0xFFF8FAFC),
                tertiary = rawSecondary,
                background = bg,
                onBackground = Color(0xFFF2F6FF),
                surface = surf,
                onSurface = Color(0xFFF2F6FF),
                surfaceVariant = surfVar,
                onSurfaceVariant = if (isMetallic) Color(0xFFC2D0EA) else Color(0xFFD0D0E0),
                surfaceContainerLowest = bg,
                surfaceContainerLow = surf,
                surfaceContainer = surfVar,
                surfaceContainerHigh = surfHigh,
                surfaceContainerHighest = surfHigh,
                outline = Color(0xFF64748B),
                outlineVariant = if (isMetallic) Color(0xFF253A63) else Color(0xFF2C2C3E),
                error = Color(0xFFFF6B6B),
                onError = Color(0xFF2B0000)
            )
        }
    }

    fun parseHexColorOrNull(raw: String): Long? {
        val clean = raw.trim().removePrefix("#").uppercase()
        if (clean.length != 6 && clean.length != 8) return null
        val parsed = clean.toLongOrNull(16) ?: return null
        return if (clean.length == 6) (0xFF000000L or parsed) else parsed
    }

    fun formatHexRgb(colorLong: Long): String {
        val rgb = colorLong and 0xFFFFFFL
        return "#%06X".format(rgb)
    }

    private fun contrastOn(bg: Color): Color {
        val lum = 0.299f * bg.red + 0.587f * bg.green + 0.114f * bg.blue
        return if (lum > 0.58f) Color(0xFF061020) else Color.White
    }

    private fun ensureReadableLightAccent(color: Color): Color {
        val lum = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
        return if (lum > 0.72f) {
            Color(
                red = (color.red * 0.58f).coerceIn(0f, 1f),
                green = (color.green * 0.58f).coerceIn(0f, 1f),
                blue = (color.blue * 0.58f).coerceIn(0f, 1f),
                alpha = 1f
            )
        } else {
            color
        }
    }
}

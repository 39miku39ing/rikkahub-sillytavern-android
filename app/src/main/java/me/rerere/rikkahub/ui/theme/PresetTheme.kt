package me.rerere.rikkahub.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.GlassStylePreference
import me.rerere.rikkahub.ui.theme.presets.AutumnThemePreset
import me.rerere.rikkahub.ui.theme.presets.BlackThemePreset
import me.rerere.rikkahub.ui.theme.presets.ClaudeThemePreset
import me.rerere.rikkahub.ui.theme.presets.LiquidGlassThemePreset
import me.rerere.rikkahub.ui.theme.presets.MinimalThemePreset
import me.rerere.rikkahub.ui.theme.presets.OceanThemePreset
import me.rerere.rikkahub.ui.theme.presets.SakuraThemePreset
import me.rerere.rikkahub.ui.theme.presets.SpringThemePreset

data class PresetTheme(
    val id: String,
    val name: @Composable () -> Unit,
    val standardLight: ColorScheme,
    val standardDark: ColorScheme,
) {
    fun getColorScheme(dark: Boolean): ColorScheme {
        return if (dark) standardDark else standardLight
    }
}

// Read compatibility only: this ID is never persisted by a new selection.
internal const val CLASSIC_GLASS_THEME_ID = "liquid_glass_classic"

internal fun Settings.migrateGlassPreset(): Settings = if (themeId == CLASSIC_GLASS_THEME_ID) {
    copy(themeId = LIQUID_GLASS_THEME_ID, displaySetting = displaySetting.copy(glassStyle = GlassStylePreference.CLASSIC))
} else this

internal fun Settings.resolvedMaterialMode(): DisplayMaterialMode = when (displaySetting.materialMode) {
    DisplayMaterialMode.FOLLOW_THEME -> if (themeId == LIQUID_GLASS_THEME_ID) DisplayMaterialMode.GLASS else DisplayMaterialMode.FLAT
    else -> displaySetting.materialMode
}

internal val Settings.dynamicPalette: Boolean
    get() = if (resolvedMaterialMode().isGlass) displaySetting.liquidGlassFollowWallpaper else dynamicColor

internal fun Settings.withDynamicPalette(enabled: Boolean) = if (resolvedMaterialMode().isGlass) {
    copy(displaySetting = displaySetting.copy(liquidGlassFollowWallpaper = enabled))
} else copy(dynamicColor = enabled)

internal fun Settings.selectPreset(id: String): Settings {
    if (id != CLASSIC_GLASS_THEME_ID && PresetThemes.none { it.id == id } && customThemes.none { it.id == id }) return this
    return copy(themeId = id).migrateGlassPreset()
}

internal fun Settings.removePalette(id: String): Settings {
    val remaining = copy(customThemes = customThemes.filterNot { it.id == id })
    if (themeId != id) return remaining
    return remaining.selectPreset(if (resolvedMaterialMode().isGlass) LIQUID_GLASS_THEME_ID else "sakura")
}

val PresetThemes by lazy {
    listOf(
        SakuraThemePreset,
        OceanThemePreset,
        SpringThemePreset,
        AutumnThemePreset,
        BlackThemePreset,
        MinimalThemePreset,
        ClaudeThemePreset,
        LiquidGlassThemePreset,
    )
}

fun findPresetTheme(id: String): PresetTheme {
    return PresetThemes.find { it.id == id } ?: SakuraThemePreset
}

fun findThemeById(id: String, customThemes: List<CustomTheme>): PresetTheme? {
    PresetThemes.find { it.id == id }?.let { return it }
    val custom = customThemes.find { it.id == id } ?: return null
    return PresetTheme(
        id = custom.id,
        name = { androidx.compose.material3.Text(custom.name) },
        standardLight = custom.generateColorScheme(dark = false),
        standardDark = custom.generateColorScheme(dark = true),
    )
}

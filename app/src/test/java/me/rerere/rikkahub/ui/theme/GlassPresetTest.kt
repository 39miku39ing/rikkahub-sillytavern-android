package me.rerere.rikkahub.ui.theme

import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.GlassStylePreference
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.st.script.StSlashExecutor
import me.rerere.rikkahub.data.st.script.StSlashHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class GlassPresetTest {
    @Test fun slashParserRoutesQueriesAndSelectionsToThePaletteReducer() {
        var settings = Settings(dynamicColor = true, displaySetting = DisplaySetting(
            glassStyle = GlassStylePreference.CLASSIC, materialMode = DisplayMaterialMode.FLAT))
        val original = settings
        val type = StSlashHost::class.java
        val host = java.lang.reflect.Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            when (method.name) {
                "expandMacros" -> args[0]
                "executeExtendedCommand" -> {
                    assertEquals("theme", args[0])
                    settings = settings.selectPreset((args[2] as String).trim())
                    settings.themeId
                }
                else -> null
            }
        } as StSlashHost
        assertEquals("sakura", StSlashExecutor.execute("/theme sakura", host))
        assertEquals("sakura", StSlashExecutor.execute("/theme", host))
        assertEquals(original.copy(themeId = "sakura"), settings)
        assertEquals(LIQUID_GLASS_THEME_ID, StSlashExecutor.execute("/theme liquid_glass", host))
        assertEquals(original, settings)
    }

    @Test fun legacyClassicMigratesOnceWithoutDuplicatingThePalette() {
        val legacy = Settings(themeId = CLASSIC_GLASS_THEME_ID, displaySetting = DisplaySetting(
            glassFrost = 0.13f, glassBend = 0.35f, glassPrism = false,
            liquidGlassFollowWallpaper = true, settingBackgroundImagePath = "custom.jpg",
        ))
        val migrated = legacy.migrateGlassPreset()
        assertEquals(legacy.copy(themeId = LIQUID_GLASS_THEME_ID,
            displaySetting = legacy.displaySetting.copy(glassStyle = GlassStylePreference.CLASSIC)), migrated)
        assertSame(migrated, migrated.migrateGlassPreset())
        assertEquals(migrated, legacy.copy(themeId = "sakura").selectPreset(CLASSIC_GLASS_THEME_ID))
        assertEquals(1, PresetThemes.count { it.id == LIQUID_GLASS_THEME_ID })
        assertEquals(0, PresetThemes.count { it.id == CLASSIC_GLASS_THEME_ID })
    }

    @Test fun paletteAndSlashSelectionPreserveMaterialStyleAndBothDynamicSwitches() {
        val custom = CustomTheme(id = "mine")
        val flags = listOf(true, false)
        for (style in GlassStylePreference.entries) for (mode in DisplayMaterialMode.entries) {
            for (dynamic in flags) for (wallpaper in flags) {
                val original = Settings(customThemes = listOf(custom), dynamicColor = dynamic,
                    displaySetting = DisplaySetting(materialMode = mode, glassStyle = style,
                        liquidGlassFollowWallpaper = wallpaper))
                for (id in PresetThemes.map { it.id } + custom.id) {
                    val selected = original.selectPreset(id)
                    assertEquals(original.copy(themeId = id), selected)
                    val glass = mode == DisplayMaterialMode.GLASS ||
                        (mode == DisplayMaterialMode.FOLLOW_THEME && id == LIQUID_GLASS_THEME_ID)
                    assertEquals(glass, selected.resolvedMaterialMode().isGlass)
                    assertEquals(if (glass) wallpaper else dynamic, selected.dynamicPalette)
                    assertEquals(!selected.dynamicPalette, selected.withDynamicPalette(!selected.dynamicPalette).dynamicPalette)
                    assertSame(selected, selected.selectPreset("unknown"))
                    val fallback = if (id != custom.id) id else if (glass) LIQUID_GLASS_THEME_ID else "sakura"
                    assertEquals(selected.copy(customThemes = emptyList(), themeId = fallback), selected.removePalette(custom.id))
                }
            }
        }
    }
}

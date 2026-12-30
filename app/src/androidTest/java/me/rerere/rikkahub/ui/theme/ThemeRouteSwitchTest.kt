package me.rerere.rikkahub.ui.theme

import android.content.ContextWrapper
import android.content.res.Configuration
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.theme.presets.LiquidGlassThemePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

class ThemeRouteSwitchTest {
    @get:Rule val compose = createComposeRule()

    private class MemoryPreferences : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private data class Palette(val dark: Boolean, val background: Color, val content: Color)

    @Test fun manualModeSurvivesRouteChangesAndOnlyAutomaticChatFollowsBackground() {
        val scope = MainScope()
        val store = SettingsStore(MemoryPreferences(), scope)
        val dependencies = koinApplication { modules(module { single { store } }) }
        val mode = mutableStateOf(ColorMode.LIGHT)
        val chat = mutableStateOf(true)
        val systemDark = mutableStateOf(true)
        var observed: Palette? = null
        var chatBackdrop: Color? = null
        val observedBackground = AtomicReference<Long?>()

        fun setBackground(argb: Long?) {
            val display = DisplaySetting(materialMode = DisplayMaterialMode.GLASS, chatBackgroundColor = argb)
            runBlocking { store.update(Settings(themeId = LIQUID_GLASS_THEME_ID, displaySetting = display)) }
        }

        fun checkTheme(expectedDark: Boolean) {
            val expected = LiquidGlassThemePreset.getColorScheme(dark = expectedDark)
            val background = store.settingsFlow.value.displaySetting.chatBackgroundColor
            compose.waitUntil(timeoutMillis = 5_000) { observedBackground.get() == background }
            compose.runOnIdle {
                assertEquals(Palette(expectedDark, expected.background, expected.onBackground), observed)
                if (chat.value && mode.value != ColorMode.SYSTEM) {
                    val backdrop = checkNotNull(chatBackdrop)
                    assertTrue(expected.onBackground.contrastOn(backdrop) >= 4.5f)
                    assertTrue(expected.onSurface.contrastOn(backdrop) >= 4.5f)
                }
            }
        }

        try {
            setBackground(0xFF000000L)
            compose.setContent {
                val base = LocalContext.current
                // AMOLED is read separately from SettingsStore. Keep that read in a test namespace.
                val context = remember(base) {
                    object : ContextWrapper(base) {
                        override fun getSharedPreferences(name: String, mode: Int) =
                            super.getSharedPreferences("ThemeRouteSwitchTest.$name", mode)
                    }
                }
                val configuration = Configuration(LocalConfiguration.current).apply {
                    val night = if (systemDark.value) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
                }
                KoinIsolatedContext(dependencies) {
                    CompositionLocalProvider(LocalConfiguration provides configuration, LocalContext provides context) {
                        RikkahubTheme(colorMode = mode.value, isChatRoute = chat.value) {
                            val palette = Palette(LocalDarkMode.current, MaterialTheme.colorScheme.background, LocalContentColor.current)
                            val background = LocalDisplaySettings.current.chatBackgroundColor
                            val backdrop = LocalChatBackground.current
                            SideEffect {
                                observed = palette
                                chatBackdrop = backdrop
                                observedBackground.set(background)
                            }
                        }
                    }
                }
            }

            checkTheme(false)
            compose.runOnIdle { mode.value = ColorMode.DARK }
            checkTheme(true)
            compose.runOnIdle { mode.value = ColorMode.LIGHT }
            checkTheme(false)
            compose.runOnIdle { chat.value = false }
            checkTheme(false)
            setBackground(0xFFFFFFFFL)
            compose.runOnIdle {
                systemDark.value = false
                mode.value = ColorMode.DARK
            }
            checkTheme(true)
            compose.runOnIdle { chat.value = true }
            checkTheme(true)

            compose.runOnIdle { mode.value = ColorMode.SYSTEM }
            checkTheme(false)
            setBackground(0xFF000000L)
            checkTheme(true)
            compose.runOnIdle { chat.value = false }
            checkTheme(false)
            compose.runOnIdle { systemDark.value = true }
            checkTheme(true)
            setBackground(0xFFFFFFFFL)
            checkTheme(true)
            compose.runOnIdle { chat.value = true }
            checkTheme(false)
            setBackground(null)
            checkTheme(true)
        } finally {
            dependencies.close()
            scope.cancel()
        }
    }
}

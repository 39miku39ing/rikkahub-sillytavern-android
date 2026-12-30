package me.rerere.rikkahub.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeColorModeTest {
    @Test fun manualChatRejectsOppositeBackgroundWithoutChangingMode() {
        for (mode in listOf(ColorMode.DARK, ColorMode.LIGHT)) {
            val dark = mode == ColorMode.DARK
            val base = if (dark) Color.Black else Color.White
            val text = if (dark) Color.White else Color.Black
            assertEquals(dark, resolveDarkTheme(mode, !dark, true, text))
            assertEquals(base, resolveChatBackground(mode, text, base, text, text))
            assertEquals(base, resolveChatBackground(mode, Color.Transparent, base, text, text))
            val tinted = resolveChatBackground(mode, text.copy(alpha = 0.1f), base, text, text)
            assertTrue(tinted != base && tinted.alpha == 1f)
            assertTrue(text.contrastOn(tinted) >= 4.5f)
            assertEquals(text, resolveChatBackground(ColorMode.SYSTEM, text, base, text, text))
        }
    }

    @Test fun customTextMustRemainReadableOnBothChatAndBubbleSurfaces() {
        val gray = Color(0xFF666666)
        val backdrop = Color(0xFFCCCCCC)
        assertEquals(backdrop, resolveChatBackground(ColorMode.LIGHT, backdrop, Color.White, Color.Black, Color.Black))
        assertEquals(Color.White, resolveChatBackground(ColorMode.LIGHT, backdrop, Color.White, Color.Black, gray))
        assertEquals(Color.White, resolveChatBackground(ColorMode.LIGHT, backdrop, Color.White, gray, Color.Black))
    }

    @Test fun transparentChatColorDoesNotOverrideSystemOrManualMode() {
        for (systemDark in listOf(false, true)) {
            val transparent = Color.Transparent
            assertTrue(resolveDarkTheme(ColorMode.SYSTEM, systemDark, true, transparent) == systemDark)
            assertTrue(resolveDarkTheme(ColorMode.DARK, systemDark, false, transparent))
            assertFalse(resolveDarkTheme(ColorMode.LIGHT, systemDark, false, transparent))
        }
    }

    @Test fun manualModeWinsOverSystemAndBackground() {
        for (isChatRoute in listOf(false, true)) {
            assertFalse(resolveDarkTheme(ColorMode.LIGHT, true, isChatRoute, Color.Black))
            assertTrue(resolveDarkTheme(ColorMode.DARK, false, isChatRoute, Color.White))
        }
    }

    @Test fun settingsFollowSystemRegardlessOfChatBackground() {
        assertFalse(resolveDarkTheme(ColorMode.SYSTEM, systemDark = false, isChatRoute = false, chatBg = Color.Black))
        assertTrue(resolveDarkTheme(ColorMode.SYSTEM, systemDark = true, isChatRoute = false, chatBg = Color.White))
    }

    @Test fun automaticChatAdaptsToBackgroundAndFallsBackToSystem() {
        assertTrue(resolveDarkTheme(ColorMode.SYSTEM, systemDark = false, isChatRoute = true, chatBg = Color.Black))
        assertFalse(resolveDarkTheme(ColorMode.SYSTEM, systemDark = true, isChatRoute = true, chatBg = Color.White))
        assertTrue(resolveDarkTheme(ColorMode.SYSTEM, systemDark = true, isChatRoute = true, chatBg = null))
        assertFalse(resolveDarkTheme(ColorMode.SYSTEM, systemDark = false, isChatRoute = true, chatBg = null))
    }
}

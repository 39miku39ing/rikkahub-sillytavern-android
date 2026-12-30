package me.rerere.rikkahub.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkTextTest {
    @Test fun contrastUsesVisibleColorAndRelativeLuminance() {
        assertEquals(21f, Color.Black.contrastOn(Color.White), 0.001f)
        assertEquals(1f, Color.Transparent.contrastOn(Color.Black), 0.001f)
        assertEquals(5.252f, Color.Red.contrastOn(Color.Black), 0.001f)
        assertEquals(Color.Red, Color.Red.readableText(Color.Black))
        assertEquals(Color.White, Color.White.copy(alpha = 0.1f).readableText(Color.Black))
    }

    @Test fun fallbackMeetsNormalTextContrastEvenOnMidtones() {
        for (channel in 0..255) {
            val background = Color(channel, channel, channel)
            val foreground = background.readableText(background)
            assertTrue("Gray $channel", foreground.contrastOn(background) >= 4.5f)
        }
    }

    @Test fun darkTextBecomesWhiteOnlyInDarkMode() {
        assertEquals(Color.White, Color.Black.readableText(true))
        assertEquals(Color.White, Color(0xFF252832).readableText(true))
        assertEquals(Color.Black, Color.Black.readableText(false))
        assertEquals(Color.Yellow, Color.Yellow.readableText(true))
    }

    @Test fun whiteTextBecomesDarkInLightMode() {
        assertEquals(Color(0xFF1C1C1E), Color.White.readableText(false))
        assertEquals(Color.White, Color.White.readableText(true))
    }
}

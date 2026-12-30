package me.rerere.rikkahub.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.darkColorScheme
import me.rerere.rikkahub.data.datastore.BackupReminderConfig
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.ui.components.ui.BackupReminderCard
import me.rerere.rikkahub.ui.pages.chat.DrawerUserInfo
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GlassPageCardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun drawerUsesWhiteTextEvenWithInheritedBlack() {
        var edits = 0
        val settings = Settings(backupReminderConfig = BackupReminderConfig(enabled = true))
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color.Black, onSurface = Color.Black)) {
                CompositionLocalProvider(LocalDarkMode provides true, LocalContentColor provides Color.Black) {
                    Column(Modifier.background(Color.Black)) {
                        DrawerUserInfo("Drawer QA") { edits++ }
                        BackupReminderCard(settings) {}
                    }
                }
            }
        }
        val texts = compose.onAllNodes(hasTextExactly("Drawer QA") or SemanticsMatcher.keyIsDefined(
            androidx.compose.ui.semantics.SemanticsProperties.Text), useUnmergedTree = true)
        texts.assertCountEquals(4)
        repeat(4) { index ->
            val pixels = texts[index].captureToImage().toPixelMap()
            assertTrue("Missing white glyphs at $index", (0 until pixels.height).any { y ->
                (0 until pixels.width).any { x -> pixels[x,y].let { it.red > .9f && it.green > .9f && it.blue > .9f } }
            })
        }
        compose.onNodeWithText("Drawer QA").performClick()
        compose.runOnIdle { assertEquals(1, edits) }
    }

    @Test fun modeSwitchChangesFillAndPreservesTap() {
        val mode = mutableStateOf(DisplayMaterialMode.FLAT)
        var taps = 0
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalMaterialMode provides mode.value) {
                    Box(Modifier.background(Color.Blue)) {
                        GlassPageCard(modifier = Modifier.size(180.dp, 96.dp).testTag("panel"),
                            colors = CardDefaults.cardColors(containerColor = Color.Red), onClick = { taps++ }) {
                            Text("panel content")
                        }
                    }
                }
            }
        }
        val panel = compose.onNodeWithTag("panel")
        fun sample(): Color {
            val pixels = panel.captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height * 3 / 4]
        }
        val flat = sample()
        assertTrue(flat.red > .95f && flat.blue < .05f)
        compose.runOnIdle { mode.value = DisplayMaterialMode.GLASS }
        assertNotEquals(flat, sample())
        // Finish pixel comparisons before starting the hardware ripple (not driven by mainClock).
        compose.runOnIdle { mode.value = DisplayMaterialMode.TRANSLUCENT }
        assertEquals(flat, sample())
        panel.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, taps); mode.value = DisplayMaterialMode.GLASS }
        panel.performClick()
        compose.runOnIdle { assertEquals(2, taps) }
    }

    @Test fun sheetAttachesOnlyWhileVisible() {
        val host = LiquidGlassSheetHostState()
        val visible = mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalMaterialMode provides DisplayMaterialMode.GLASS, LocalLiquidGlassSheetHost provides host) {
                if (visible.value) LiquidGlassModalBottomSheet(onDismissRequest = { visible.value = false }) { Text("detail") }
            }
        }
        compose.runOnIdle { assertEquals(1, host.entries.size); visible.value = false }
        compose.runOnIdle { assertTrue(host.entries.isEmpty()) }
    }
}

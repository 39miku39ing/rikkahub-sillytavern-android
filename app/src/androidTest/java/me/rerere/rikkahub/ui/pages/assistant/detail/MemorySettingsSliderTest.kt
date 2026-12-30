package me.rerere.rikkahub.ui.pages.assistant.detail

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import me.rerere.rikkahub.data.model.Assistant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MemorySettingsSliderTest {
    @get:Rule val compose = createComposeRule()

    private val initial = Assistant(
        enableMemory = true,
        enableMemoryRag = true,
        ragSimilarityThreshold = 0.5f,
        ragLimit = 10,
    )

    @Test
    fun thresholdPreviewsDuringDragAndCommitsOnRelease() {
        verifyDrag("memoryThreshold", "0.50", "1.00", initial.copy(ragSimilarityThreshold = 1f))
    }

    @Test
    fun limitPreviewsDuringDragAndCommitsOnRelease() {
        verifyDrag("memoryLimit", "10", "20", initial.copy(ragLimit = 20))
    }

    private fun verifyDrag(tag: String, start: String, end: String, expected: Assistant) {
        val updates = mutableListOf<Assistant>()
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                MaterialTheme {
                    MemorySettingsTab(initial) { updates.add(it) }
                }
            }
        }

        val slider = compose.onNodeWithTag("${tag}Slider", useUnmergedTree = true).performScrollTo()
        val label = compose.onNodeWithTag("${tag}Value", useUnmergedTree = true)
        label.assertTextEquals(start)
        slider.performTouchInput {
            down(center)
            moveTo(Offset(width * 0.65f, center.y))
            moveTo(Offset(width * 0.8f, center.y))
        }
        val preview = label.fetchSemanticsNode().config[SemanticsProperties.Text].single().text.toFloat()
        assertTrue("Preview: $preview", preview > start.toFloat() && preview < end.toFloat())
        compose.runOnIdle { assertTrue(updates.isEmpty()) }

        slider.performTouchInput { moveTo(Offset(width * 1.1f, center.y)) }
        label.assertTextEquals(end)
        compose.runOnIdle { assertTrue(updates.isEmpty()) }

        slider.performTouchInput { up() }
        compose.runOnIdle { assertEquals(listOf(expected), updates) }
    }
}

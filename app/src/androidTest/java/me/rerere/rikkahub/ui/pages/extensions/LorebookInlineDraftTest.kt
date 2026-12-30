package me.rerere.rikkahub.ui.pages.extensions

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LorebookInlineDraftTest {
    @get:Rule val compose = createComposeRule()

    @Test fun inlineBodyDraftSurvivesScroll() = draft(false)
    @Test fun inlineBodyDraftSurvivesRecreation() = draft(true)

    private fun draft(recreate: Boolean) {
        val entries = List(128) { PromptInjection.RegexInjection(name = "Entry $it", content = "Body $it") }
        val book = Lorebook(entries = entries)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            MaterialTheme {
                LorebookEditSheet(book, onDismiss = {}, onConfirm = {}, onEdit = {})
            }
        }
        val list = compose.onNodeWithTag("lorebook-detail")
        val first = "entry:${entries.first().id}"
        list.performScrollToKey(first)
        compose.waitForIdle()
        compose.onNodeWithText("Body 0").performSemanticsAction(SemanticsActions.OnClick)
        val editor = hasSetTextAction() and hasText("Body 0")
        compose.waitUntil(4000) { compose.onAllNodes(editor).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(editor).performTextReplacement("UNSAVED_DRAFT")
        compose.onNodeWithText("UNSAVED_DRAFT").assertExists()
        if (recreate) {
            restoration.emulateSavedInstanceStateRestore()
        } else {
            compose.onNodeWithText("Body 1").performSemanticsAction(SemanticsActions.OnClick)
            val second = hasSetTextAction() and hasText("Body 1")
            compose.waitUntil(4000) { compose.onAllNodes(second).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(second).performTextReplacement("SECOND_DRAFT")
            compose.onNodeWithText("SECOND_DRAFT").assertExists()
            list.performScrollToKey("entry:${entries.last().id}")
            compose.onNodeWithText("Entry 127").assertExists()
        }
        list.performScrollToKey(first)
        compose.onNodeWithText("Entry 0").assertExists()
        if (compose.onAllNodesWithText("Body 0").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Body 0").performSemanticsAction(SemanticsActions.OnClick)
            compose.waitUntil(4000) {
                compose.onAllNodes(editor or (hasSetTextAction() and hasText("UNSAVED_DRAFT"))).fetchSemanticsNodes().isNotEmpty()
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("UNSAVED_DRAFT").assertExists()
    }

    @Test fun enablingEntryPreservesUnsavedBody() {
        val entry = PromptInjection.RegexInjection(name = "Fixture", content = "ORIGINAL_BODY", enabled = false)
        val book = mutableStateOf(Lorebook(entries = listOf(entry)))
        compose.setContent {
            MaterialTheme {
                LorebookEditSheet(book.value, onDismiss = {}, onConfirm = {}, onEdit = { book.value = it })
            }
        }
        compose.onNodeWithTag("lorebook-detail").performScrollToKey("entry:${entry.id}")
        compose.waitForIdle()
        compose.onNodeWithText("ORIGINAL_BODY").performSemanticsAction(SemanticsActions.OnClick)
        val field = hasSetTextAction() and hasText("ORIGINAL_BODY")
        compose.waitUntil(4000) { compose.onAllNodes(field).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(field).performTextReplacement("UNSAVED_EDIT")
        compose.onNodeWithText("UNSAVED_EDIT").assertExists()
        compose.onNode(isToggleable() and hasAnySibling(hasText("Fixture"))).performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle {
            assertTrue(book.value.entries.single().enabled)
            assertEquals("ORIGINAL_BODY", book.value.entries.single().content)
        }
        if (compose.onAllNodesWithText("ORIGINAL_BODY").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("ORIGINAL_BODY").performSemanticsAction(SemanticsActions.OnClick)
        }
        compose.waitUntil(4000) {
            compose.onAllNodes(hasSetTextAction() and (hasText("ORIGINAL_BODY") or hasText("UNSAVED_EDIT"))).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("UNSAVED_EDIT").assertExists()
    }

    @Test fun renamingEntryPreservesUnsavedBody() {
        val entry = PromptInjection.RegexInjection(name = "OldName", content = "ORIGINAL_BODY", enabled = true)
        val book = mutableStateOf(Lorebook(entries = listOf(entry)))
        compose.setContent {
            MaterialTheme {
                LorebookEditSheet(book.value, onDismiss = {}, onConfirm = {}, onEdit = { book.value = it })
            }
        }
        compose.onNodeWithTag("lorebook-detail").performScrollToKey("entry:${entry.id}")
        compose.waitForIdle()
        compose.onNodeWithText("ORIGINAL_BODY").performSemanticsAction(SemanticsActions.OnClick)
        val bodyField = hasSetTextAction() and hasText("ORIGINAL_BODY")
        compose.waitUntil(4000) { compose.onAllNodes(bodyField).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(bodyField).performTextReplacement("UNSAVED_EDIT")
        compose.onNodeWithText("UNSAVED_EDIT").assertExists()

        // 触发内联改名并点确认
        compose.onNodeWithText("OldName").performSemanticsAction(SemanticsActions.OnClick)
        val nameField = hasSetTextAction() and hasText("OldName")
        compose.waitUntil(4000) { compose.onAllNodes(nameField).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(nameField).performTextReplacement("NewName")
        compose.onAllNodes(hasClickAction() and hasAnySibling(hasSetTextAction() and hasText("NewName")) and !isToggleable())
            .onFirst()
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle {
            assertEquals("NewName", book.value.entries.single().name)
            assertEquals("ORIGINAL_BODY", book.value.entries.single().content)
        }
        compose.onNodeWithText("UNSAVED_EDIT").assertExists()
    }
}

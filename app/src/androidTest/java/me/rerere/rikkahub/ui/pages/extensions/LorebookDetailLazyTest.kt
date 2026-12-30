package me.rerere.rikkahub.ui.pages.extensions

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection
import org.junit.Rule
import org.junit.Test

class LorebookDetailLazyTest {
    @get:Rule val compose = createComposeRule()

    @Test fun ungroupedEntriesAreLazy() = checkLargeBook("")

    @Test fun expandedGroupEntriesAreLazy() = checkLargeBook("Characters")

    private fun checkLargeBook(group: String) {
        val entries = List(1_024) { index ->
            PromptInjection.RegexInjection(name = "Entry $index", group = group, content = "x".repeat(4096))
        }
        compose.setContent {
            var book by remember { mutableStateOf(Lorebook(entries = entries)) }
            MaterialTheme {
                LorebookEditSheet(book, onDismiss = {}, onConfirm = {}, onEdit = { book = it })
            }
        }
        val list = compose.onNodeWithTag("lorebook-detail")
        list.performScrollToKey("group:$group")
        if (group.isNotEmpty()) {
            compose.onNodeWithText("Entry 0").assertDoesNotExist()
            compose.onNodeWithText(group).performClick()
        }
        val first = "entry:${entries.first().id}"
        list.performScrollToKey(first)
        compose.onNodeWithText("Entry 1023").assertDoesNotExist()
        compose.onNodeWithText("Entry 0").performClick()
        compose.onNodeWithText("Entry 0").assert(hasSetTextAction())
        list.performScrollToKey("entry:${entries.last().id}")
        compose.onNodeWithText("Entry 1023").assertIsDisplayed()
        compose.onNodeWithText("Entry 0").assertDoesNotExist()
        list.performScrollToKey(first)
        compose.onNodeWithText("Entry 0").assert(hasSetTextAction())
    }
}

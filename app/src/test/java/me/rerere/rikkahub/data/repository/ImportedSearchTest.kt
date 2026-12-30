package me.rerere.rikkahub.data.repository

import kotlinx.serialization.json.Json
import me.rerere.rikkahub.data.sync.ForeignBackupCompat
import me.rerere.rikkahub.ui.pages.chat.chatSearchSnippet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class ImportedSearchTest {
    private var incomplete = false
    private val valid = """{"role":"user","parts":[{"type":"text","text":"命中"}]}"""
    private val invalid = """{"role":"unknown-foreign-role","parts":[]}"""
    private fun read(array: String, selected: Int) = readStoredNode(
        Uuid.random().toString(), selected, emptySet(), { incomplete = true },
    ) { dropped -> ForeignBackupCompat.decodeMessages(array, Json, dropped) }

    @Test fun droppedBranchBeforeSelectionKeepsOriginalMessage() {
        val other = valid.replace("命中", "其他")
        val node = read("[$invalid,$valid,$other]", 1)!!
        assertTrue(incomplete)
        assertEquals("命中", node.currentMessage.toText())
    }

    @Test fun droppedSelectedBranchDoesNotIndexPastEnd() {
        val node = read("[$valid,$invalid]", 1)!!
        assertEquals(0, node.selectIndex)
        assertEquals("命中", node.currentMessage.toText())
        assertTrue(incomplete)
    }

    @Test fun emptyAndUnreadableNodesReportIncomplete() {
        for (array in listOf("[]", "[$invalid]", "[")) {
            incomplete = false
            assertNull(read(array, 0))
            assertTrue(incomplete)
        }
    }

    @Test fun invalidIndexAloneKeepsAllBranches() {
        for (selected in listOf(-1, 2)) {
            val node = read("[$valid,$valid]", selected)!!
            assertEquals(2, node.messages.size)
            assertEquals("命中", node.currentMessage.toText())
            assertFalse(incomplete)
        }
    }

    @Test fun longTextIsBoundedAfterFindingTheMatch() {
        val body = "甲".repeat(1_000_000) + "乙".repeat(1_000_000)
        assertEquals("..." + "乙".repeat(300), chatSearchSnippet(body, "乙"))
        assertEquals("甲".repeat(300), chatSearchSnippet(body, ""))
        assertEquals("a".repeat(299), chatSearchSnippet("a".repeat(299) + "😀", "a"))
    }
}

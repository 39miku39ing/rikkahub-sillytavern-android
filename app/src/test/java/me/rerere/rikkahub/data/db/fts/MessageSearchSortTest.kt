package me.rerere.rikkahub.data.db.fts

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class MessageSearchSortTest {
    private fun hit(id: String, time: Long, rank: Double = -1.0) = MessageSearchResult(
        nodeId = "node-$id",
        messageId = id,
        conversationId = "original",
        title = "",
        updateAt = Instant.ofEpochMilli(time),
        snippet = id,
        rank = rank,
    )

    @Test fun laterTokenCanDisplaceAFullFirstPageInEverySortOrder() = runBlocking {
        val fullPage = (1L..50L).map { hit("m$it", it) }
        val newest = hit("newest", 100)
        val oldest = hit("oldest", 0)
        val relevant = hit("relevant", 0, -2.0)
        for (sort in MessageSearchSort.entries) {
            val results = searchWithTokenFallback("甲 乙", sort) { token ->
                when (token) {
                    "甲" -> fullPage
                    "乙" -> listOf(oldest, newest, relevant)
                    else -> emptyList()
                }
            }
            val expected = when (sort) {
                MessageSearchSort.NEWEST_FIRST -> listOf(newest) + fullPage.reversed().take(49)
                MessageSearchSort.OLDEST_FIRST -> listOf(relevant, oldest) + fullPage.take(48)
                MessageSearchSort.RELEVANCE -> listOf(relevant, newest) + fullPage.reversed().take(48)
            }
            assertEquals(sort.name, expected.map { it.messageId }, results.map { it.messageId })
        }
    }

    @Test fun sameMessageInAForkSurvivesAndBestSnippetWinsRegardlessOfTokenOrder() = runBlocking {
        val original = hit("shared", 1)
        val fork = original.copy(conversationId = "fork", nodeId = "fork-node")
        val better = original.copy(rank = -3.0, snippet = "[乙]")
        for (phrase in listOf("甲 乙", "乙 甲")) {
            val results = searchWithTokenFallback(phrase) { token ->
                when (token) {
                    "甲" -> listOf(original, fork)
                    "乙" -> listOf(better, fork)
                    else -> emptyList()
                }
            }
            assertEquals(listOf(better, fork), results)
        }
    }

    @Test fun exactPhraseStillSkipsTokenFallback() = runBlocking {
        val exact = hit("match", 20)
        val results = searchWithTokenFallback("甲 乙") { query ->
            assertEquals("甲 乙", query)
            listOf(exact, exact)
        }
        assertEquals(listOf(exact), results)
    }
}

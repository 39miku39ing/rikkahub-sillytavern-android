package me.rerere.rikkahub.data.db.fts

import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.utils.replaceLoneSurrogates
import java.time.Instant
import kotlin.uuid.Uuid

data class MessageSearchResult(
    val nodeId: String,
    val messageId: String,
    val conversationId: String,
    val title: String,
    val updateAt: Instant,
    val snippet: String,
    val rank: Double = 0.0,
)

private const val RESULT_LIMIT = 50

// 每词取前 N 条再合并，SQL 与合并时的排序（包括同分时的顺序）必须一致。FTS5 的 rank 越小越相关。
enum class MessageSearchSort(order: String, comparator: Comparator<MessageSearchResult>) {
    RELEVANCE("rank, updated DESC", compareBy<MessageSearchResult> { it.rank }.thenByDescending { it.updateAt }),
    NEWEST_FIRST("updated DESC, rank", compareByDescending<MessageSearchResult> { it.updateAt }.thenBy { it.rank }),
    OLDEST_FIRST("updated ASC, rank", compareBy<MessageSearchResult> { it.updateAt }.thenBy { it.rank });

    val orderBy = "$order, conversation_id, message_id"
    internal val ordering = comparator.thenBy { it.conversationId }.thenBy { it.messageId }
}

internal suspend fun searchWithTokenFallback(
    keyword: String,
    sort: MessageSearchSort = MessageSearchSort.RELEVANCE,
    query: (String) -> List<MessageSearchResult>,
): List<MessageSearchResult> {
    if (keyword.isBlank()) return emptyList()
    var failure: Exception? = null
    var succeeded = false
    suspend fun attempt(text: String): List<MessageSearchResult> {
        currentCoroutineContext().ensureActive()
        return try {
            query(text).also { succeeded = true }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (failure == null) failure = e
            emptyList()
        }
    }
    // 分叉会话会沿用原消息 ID；同一条消息命中多个词时保留排序最靠前的片段。
    val matches = mutableMapOf<Pair<String, String>, MessageSearchResult>()
    suspend fun collect(text: String) {
        for (hit in attempt(text)) {
            val key = hit.conversationId to hit.messageId
            val previous = matches[key]
            if (previous == null || sort.ordering.compare(hit, previous) < 0) matches[key] = hit
        }
    }
    collect(keyword)
    if (matches.isEmpty()) {
        val tokens = Regex("""\s+""").splitToSequence(keyword)
            .filter { it != keyword && it.any(Char::isLetterOrDigit) }
            .distinct().take(50)
        for (token in tokens) collect(token)
    }
    if (!succeeded) throw checkNotNull(failure)
    return matches.values.sortedWith(sort.ordering).take(RESULT_LIMIT)
}

class MessageFtsManager(private val database: AppDatabase) {

    private val db get() = database.openHelper.writableDatabase

    suspend fun indexConversation(conversation: Conversation) = withContext(Dispatchers.IO) {
        val conversationId = conversation.id.toString()
        val database = db
        database.beginTransactionNonExclusive()
        try {
            database.execSQL("DELETE FROM message_fts WHERE conversation_id = ?", arrayOf(conversationId))
            conversation.messageNodes.forEach { node ->
                ensureActive()
                insertNode(database, conversation, node)
            }
            ensureActive()
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    /** Use the caller's Room transaction and connection; never dispatch a nested FTS write. */
    internal fun replaceNodeInTransaction(db: SupportSQLiteDatabase, conversation: Conversation, node: MessageNode) {
        check(db.inTransaction())
        db.execSQL(
            "DELETE FROM message_fts WHERE conversation_id = ? AND node_id = ?",
            arrayOf(conversation.id.toString(), node.id.toString()),
        )
        insertNode(db, conversation, node)
    }

    private fun insertNode(db: SupportSQLiteDatabase, conversation: Conversation, node: MessageNode) {
        node.messages.forEach { message ->
            val text = message.extractFtsText()
            if (text.isNotBlank()) {
                db.execSQL(
                    "INSERT INTO message_fts(text, node_id, message_id, conversation_id, title, update_at) VALUES (?, ?, ?, ?, ?, ?)",
                    arrayOf(
                        text, node.id.toString(), message.id.toString(), conversation.id.toString(),
                        conversation.title, conversation.updateAt.toEpochMilli().toString(),
                    ),
                )
            }
        }
    }

    suspend fun updateTitle(conversationId: String, title: String) = withContext(Dispatchers.IO) {
        db.execSQL("UPDATE message_fts SET title = ? WHERE conversation_id = ?", arrayOf(title, conversationId))
    }

    suspend fun deleteConversation(conversationId: String) = withContext(Dispatchers.IO) {
        db.execSQL("DELETE FROM message_fts WHERE conversation_id = ?", arrayOf(conversationId))
    }

    suspend fun deleteOrphans() = withContext(Dispatchers.IO) {
        db.execSQL("DELETE FROM message_fts WHERE conversation_id NOT IN (SELECT id FROM conversationentity)")
    }

    suspend fun search(
        keyword: String,
        sort: MessageSearchSort = MessageSearchSort.RELEVANCE,
        // 只搜这些助手的对话，null 表示不限
        assistantIds: Collection<String>? = null,
    ): List<MessageSearchResult> = withContext(Dispatchers.IO) {
        searchWithTokenFallback(keyword, sort) { queryOnce(it, sort, assistantIds) }
    }

    private fun queryOnce(
        keyword: String,
        sort: MessageSearchSort,
        assistantIds: Collection<String>?,
    ): List<MessageSearchResult> {
        val results = mutableListOf<MessageSearchResult>()
        if (assistantIds != null && assistantIds.isEmpty()) return results
        val assistantFilter = if (assistantIds != null) {
            """
            AND EXISTS (
                SELECT 1 FROM conversationentity AS conversation
                WHERE conversation.id = message_fts.conversation_id
                  AND conversation.assistant_id IN (${assistantIds.joinToString { "?" }})
            )
            """.trimIndent()
        } else {
            ""
        }
        // 外部备份可能自带旧索引。在进入 CursorWindow 前限制展示字段，避免单行过大。
        val cursor = db.query(
            """
            SELECT substr(node_id, 1, 37), substr(message_id, 1, 37), substr(conversation_id, 1, 37),
                   substr(title, 1, 512), CAST(update_at AS INTEGER) AS updated,
                   substr(simple_snippet(message_fts, 0, '[', ']', '...', 30), 1, 10000) AS snippet, rank
            FROM message_fts
            WHERE text MATCH jieba_query(?)
            $assistantFilter
            ORDER BY ${sort.orderBy}
            LIMIT $RESULT_LIMIT
            """.trimIndent(),
            arrayOf(keyword, *assistantIds.orEmpty().toTypedArray())
        )
        cursor.use {
            while (it.moveToNext()) {
                val nodeId = it.getString(0) ?: continue
                val messageId = it.getString(1) ?: continue
                if (Uuid.parseOrNull(messageId) == null) continue
                val conversationId = it.getString(2) ?: continue
                if (Uuid.parseOrNull(nodeId) == null || Uuid.parseOrNull(conversationId) == null) continue
                results.add(
                    MessageSearchResult(
                        nodeId = nodeId,
                        messageId = messageId,
                        conversationId = conversationId,
                        title = it.getString(3).orEmpty(),
                        updateAt = Instant.ofEpochMilli(it.getLong(4)),
                        snippet = it.getString(5).orEmpty(),
                        rank = it.getDouble(6),
                    )
                )
            }
        }
        return results
    }
}

private fun UIMessage.extractFtsText(): String =
    parts.filterIsInstance<UIMessagePart.Text>()
        .joinToString("\n") { it.text }
        .take(10_000)
        .replaceLoneSurrogates()

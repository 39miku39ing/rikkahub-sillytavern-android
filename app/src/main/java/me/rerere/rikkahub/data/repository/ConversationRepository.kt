package me.rerere.rikkahub.data.repository

import android.database.sqlite.SQLiteBlobTooBigException
import android.util.Log
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.flatMap
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.ai.context.RollingContextSummary
import me.rerere.rikkahub.data.datastore.ConversationSortOrder
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.dao.ConversationDAO
import me.rerere.rikkahub.data.db.dao.DrawerConversationRow
import me.rerere.rikkahub.data.db.dao.FavoriteDAO
import me.rerere.rikkahub.data.db.dao.MessageNodeDAO
import me.rerere.rikkahub.data.db.entity.ConversationEntity
import me.rerere.rikkahub.data.db.entity.MessageNodeEntity
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.db.fts.MessageSearchSort
import me.rerere.rikkahub.data.db.migrations.MigrationJsonColumn
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.ConversationConfig
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.sync.ForeignBackupCompat
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.utils.replaceLoneSurrogates
import me.rerere.rikkahub.utils.splitSqliteMergedSurrogates
import java.time.Instant
import kotlin.uuid.Uuid

private const val TAG = "ConversationRepository"

// One budget per conversation read, including both preview and history pages. Charge before
// allocating the chunk buffer, even when the row later turns out to be corrupt.
internal class NodeRecoveryBudget {
    private var remaining = 32L * 1024 * 1024

    fun recover(
        bytes: Long,
        read: (Int) -> MessageNodeEntity,
        decode: (MessageNodeEntity) -> MessageNode?,
    ): MessageNode? {
        if (bytes !in 1L..16_777_216L || bytes > remaining) return null
        remaining -= bytes
        return decode(read(bytes.toInt()))
    }
}

internal fun Conversation?.requireCompleteChat(): Conversation {
    check(this != null && !messageLoadIncomplete) { "Incomplete chat history" }
    return this
}

internal fun RuntimeException.isCursorWindowFailure(): Boolean =
    this !is CancellationException && (this is SQLiteBlobTooBigException ||
        javaClass.simpleName.contains("CursorWindow") || message.orEmpty().contains("CursorWindow", ignoreCase = true))

internal suspend fun rebuildIndexes(
    ids: List<String>,
    onProgress: suspend (Int, Int) -> Unit,
    rebuild: suspend (String) -> Unit,
): Int {
    var failures = 0
    ids.forEachIndexed { index, id ->
        currentCoroutineContext().ensureActive()
        try {
            rebuild(id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failures++
        }
        currentCoroutineContext().ensureActive()
        onProgress(index + 1, ids.size)
    }
    return failures
}

internal fun conversationEntityToConversation(
    entity: ConversationEntity,
    messageNodes: List<MessageNode>,
    messageLoadIncomplete: Boolean = false,
): Conversation? {
    val id = Uuid.parseOrNull(entity.id) ?: return null
    val assistantId = Uuid.parseOrNull(entity.assistantId) ?: return null
    val folderId = entity.folderId.toFolderUuidOrNull()
    var incomplete = messageLoadIncomplete || (entity.folderId.isNotEmpty() && folderId == null)

    // Keep readable fields, but never write fallback values over the original metadata.
    fun <T> decode(read: () -> T): T? = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        incomplete = true
        null
    }

    val suggestions = decode { JsonInstant.decodeFromString<List<String>>(entity.chatSuggestions) }
    val modes = decode { JsonInstant.decodeFromString<Set<Uuid>>(entity.modeInjectionIds) }
    val lorebooks = decode { JsonInstant.decodeFromString<Set<Uuid>>(entity.lorebookIds) }
    val summary = entity.rollingContextSummary.takeIf(String::isNotEmpty)?.let {
        decode { JsonInstant.decodeFromString<RollingContextSummary>(it) }
    }
    val config = entity.config.takeIf(String::isNotEmpty)?.let {
        decode { JsonInstant.decodeFromString<ConversationConfig>(it) }
    }
    return Conversation(
        id = id,
        assistantId = assistantId,
        title = entity.title,
        messageNodes = messageNodes.mapNotNull { it.withReadableBranch() },
        createAt = Instant.ofEpochMilli(entity.createAt),
        updateAt = Instant.ofEpochMilli(entity.updateAt),
        chatSuggestions = suggestions.orEmpty(),
        isPinned = entity.isPinned,
        customSystemPrompt = entity.customSystemPrompt.ifEmpty { null },
        modeInjectionIds = modes.orEmpty(),
        lorebookIds = lorebooks.orEmpty(),
        workspaceCwd = entity.workspaceCwd.ifEmpty { null },
        folderId = folderId,
        rollingContextSummary = summary,
        config = config,
        messageLoadIncomplete = incomplete || messageNodes.any { it.messages.isEmpty() },
    )
}

class ConversationRepository(
    private val conversationDAO: ConversationDAO,
    private val messageNodeDAO: MessageNodeDAO,
    private val favoriteDAO: FavoriteDAO,
    private val database: AppDatabase,
    private val filesManager: FilesManager,
    private val messageFtsManager: MessageFtsManager,
) {
    companion object {
        private const val PAGE_SIZE = 20
        private const val INITIAL_LOAD_SIZE = 40
    }

    suspend fun hasFileReference(fileUrl: String): Boolean =
        messageNodeDAO.hasFileReference(JsonInstant.encodeToString(fileUrl))

    suspend fun getRecentConversations(assistantId: Uuid, limit: Int = 10): List<Conversation> {
        return conversationDAO.getRecentConversationsOfAssistant(
            assistantId = assistantId.toString(),
            limit = limit
        ).mapNotNull { entity ->
            val nodes = loadMessageNodes(entity.id)
            conversationEntityToConversation(entity, nodes.items, nodes.incomplete)
        }
    }

    /**
     * 轻量版：只取 id/title/update_at，不加载消息节点（Recent Chats 注入只要这两个字段，
     * 完整反序列化 10 个会话的全部消息是纯浪费）。
     */
    suspend fun getRecentConversationTitles(
        assistantId: Uuid,
        limit: Int = 10,
        excludeConversationId: Uuid? = null,
    ): List<LightConversationEntity> {
        return conversationDAO.getRecentConversationTitles(
            assistantId = assistantId.toString(),
            limit = if (excludeConversationId != null) limit + 1 else limit,
        ).filter { Uuid.parseOrNull(it.id)?.let { id -> id != excludeConversationId } == true }.take(limit)
    }

    fun getConversationsOfAssistant(assistantId: Uuid): Flow<List<Conversation>> {
        return conversationDAO
            .getConversationsOfAssistant(assistantId.toString())
            .map { flow ->
                flow.mapNotNull { entity ->
                    // 列表视图不需要完整的 nodes，使用空列表
                    conversationEntityToConversation(entity, emptyList())
                }
            }
    }

    fun getConversationsOfAssistantPaging(assistantId: Uuid): Flow<PagingData<Conversation>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = INITIAL_LOAD_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = { conversationDAO.getConversationsOfAssistantPaging(assistantId.toString()) }
    ).flow.map { pagingData ->
        pagingData.flatMap { entity ->
            listOfNotNull(conversationSummaryToConversation(entity))
        }
    }

    fun getUnfiledConversationsOfAssistantPaging(
        assistantId: Uuid,
        sortOrder: ConversationSortOrder = ConversationSortOrder.UPDATE_TIME,
    ): Flow<PagingData<DrawerConversation>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = INITIAL_LOAD_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = {
            conversationDAO.getUnfiledConversationsOfAssistantPaging(
                assistantId = assistantId.toString(),
                sortByCreateTime = sortOrder == ConversationSortOrder.CREATE_TIME,
            )
        }
    ).flow.map { pagingData ->
        pagingData.flatMap { row -> listOfNotNull(row.toDrawerConversation()) }
    }

    fun getConversationsOfFolderPaging(
        folderId: Uuid,
        sortOrder: ConversationSortOrder = ConversationSortOrder.UPDATE_TIME,
    ): Flow<PagingData<DrawerConversation>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = INITIAL_LOAD_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = {
            conversationDAO.getConversationsOfFolderPaging(
                folderId = folderId.toString(),
                sortByCreateTime = sortOrder == ConversationSortOrder.CREATE_TIME,
            )
        }
    ).flow.map { pagingData ->
        pagingData.flatMap { row -> listOfNotNull(row.toDrawerConversation()) }
    }

    suspend fun getConversationsOfAssistantPage(
        assistantId: Uuid,
        offset: Int,
        limit: Int,
    ): ConversationPageResult {
        val pagingSource = conversationDAO.getConversationsOfAssistantPaging(assistantId.toString())
        return loadConversationPage(pagingSource, offset, limit) { it }
    }
    suspend fun searchConversationsOfAssistantPage(
        assistantId: Uuid,
        titleKeyword: String,
        offset: Int,
        limit: Int,
    ): ConversationPageResult {
        val pagingSource = conversationDAO.searchConversationsOfAssistantPaging(
            assistantId = assistantId.toString(),
            searchText = titleKeyword
        )
        return try {
            when (
                val result = pagingSource.load(
                    PagingSource.LoadParams.Refresh(
                        key = if (offset == 0) null else offset,
                        loadSize = limit,
                        placeholdersEnabled = false
                    )
                )
            ) {
                is PagingSource.LoadResult.Page -> ConversationPageResult(
                    items = result.data.mapNotNull { entity ->
                        conversationSummaryToConversation(entity)
                    },
                    nextOffset = result.nextKey
                )

                is PagingSource.LoadResult.Error -> throw result.throwable
                is PagingSource.LoadResult.Invalid -> ConversationPageResult(emptyList(), null)
            }
        } finally {
            pagingSource.invalidate()
        }
    }

    suspend fun getUnfiledConversationsOfAssistantPage(
        assistantId: Uuid,
        offset: Int,
        limit: Int,
    ): ConversationPageResult = loadConversationPage(
        conversationDAO.getUnfiledConversationsOfAssistantPaging(assistantId.toString(), sortByCreateTime = false),
        offset,
        limit,
    ) { it.summary }

    suspend fun getConversationsOfFolderPage(
        folderId: Uuid,
        offset: Int,
        limit: Int,
    ): ConversationPageResult = loadConversationPage(
        conversationDAO.getConversationsOfFolderPaging(folderId.toString(), sortByCreateTime = false),
        offset,
        limit,
    ) { it.summary }

    private suspend fun <T : Any> loadConversationPage(
        pagingSource: PagingSource<Int, T>,
        offset: Int,
        limit: Int,
        summary: (T) -> LightConversationEntity,
    ): ConversationPageResult {
        return try {
            when (
                val result = pagingSource.load(
                    PagingSource.LoadParams.Refresh(
                        key = if (offset == 0) null else offset,
                        loadSize = limit,
                        placeholdersEnabled = false
                    )
                )
            ) {
                is PagingSource.LoadResult.Page -> ConversationPageResult(
                    items = result.data.mapNotNull { entity ->
                        conversationSummaryToConversation(summary(entity))
                    },
                    nextOffset = result.nextKey
                )

                is PagingSource.LoadResult.Error -> throw result.throwable
                is PagingSource.LoadResult.Invalid -> ConversationPageResult(emptyList(), null)
            }
        } finally {
            pagingSource.invalidate()
        }
    }

    fun searchConversations(titleKeyword: String): Flow<List<Conversation>> {
        return conversationDAO
            .searchConversations(titleKeyword)
            .map { flow ->
                flow.mapNotNull { entity ->
                    conversationEntityToConversation(entity, emptyList())
                }
            }
    }

    fun searchConversationsPaging(titleKeyword: String): Flow<PagingData<Conversation>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = INITIAL_LOAD_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = { conversationDAO.searchConversationsPaging(titleKeyword) }
    ).flow.map { pagingData ->
        pagingData.flatMap { entity ->
            listOfNotNull(conversationSummaryToConversation(entity))
        }
    }

    fun searchConversationsOfAssistant(assistantId: Uuid, titleKeyword: String): Flow<List<Conversation>> {
        return conversationDAO
            .searchConversationsOfAssistant(assistantId.toString(), titleKeyword)
            .map { flow ->
                flow.mapNotNull { entity ->
                    conversationEntityToConversation(entity, emptyList())
                }
            }
    }

    fun searchConversationsOfAssistantPaging(assistantId: Uuid, titleKeyword: String): Flow<PagingData<Conversation>> =
        Pager(
            config = PagingConfig(
                pageSize = PAGE_SIZE,
                initialLoadSize = INITIAL_LOAD_SIZE,
                enablePlaceholders = false
            ),
            pagingSourceFactory = {
                conversationDAO.searchConversationsOfAssistantPaging(
                    assistantId.toString(),
                    titleKeyword
                )
            }
        ).flow.map { pagingData ->
            pagingData.flatMap { entity ->
                listOfNotNull(conversationSummaryToConversation(entity))
            }
        }

    suspend fun getConversationById(uuid: Uuid): Conversation? {
        val entity = conversationDAO.getConversationById(uuid.toString())
        return if (entity != null) {
            val preview = currentCoroutineContext()[RecentChatPreview]?.takeIf { it.id == uuid }
            val nodes = loadMessageNodes(entity.id, preview)
            val result = conversationEntityToConversation(entity, nodes.items, nodes.incomplete)
            // A failed cold open must not look like a new draft or publish a truncated history.
            if (preview != null) result.requireCompleteChat() else result
        } else null
    }

    data class ConversationSaveGuard(
        val assistantId: Uuid,
        val nodeCount: Int,
        val updateAt: Long,
    ) {
        fun editTimestamp(requested: Instant): Long = maxOf(updateAt, requested.toEpochMilli())
    }

    suspend fun getConversationSaveGuard(uuid: Uuid): ConversationSaveGuard? {
        val idStr = uuid.toString()
        val entity = conversationDAO.getConversationById(idStr) ?: return null
        val assistantId = runCatching { Uuid.parse(entity.assistantId) }.getOrNull() ?: return null
        val nodeCount = messageNodeDAO.countNodesOfConversation(idStr)
        return ConversationSaveGuard(assistantId = assistantId, nodeCount = nodeCount, updateAt = entity.updateAt)
    }

    suspend fun existsConversationById(uuid: Uuid): Boolean {
        return conversationDAO.existsById(uuid.toString())
    }

    suspend fun getMessageNodeCount(conversationId: Uuid): Int {
        return messageNodeDAO.countNodesOfConversation(conversationId.toString())
    }

    suspend fun countConversations(): Int {
        return conversationDAO.countAll()
    }

    suspend fun countConversationsByAssistant(): Map<Uuid, Int> {
        return conversationDAO.countByAssistant().mapNotNull { row ->
            runCatching { Uuid.parse(row.assistantId) }.getOrNull()?.let { it to row.count }
        }.toMap()
    }

    suspend fun insertConversation(conversation: Conversation) {
        if (conversation.messageLoadIncomplete) {
            Log.e(TAG, "Refusing to insert incompletely loaded conversation")
            return
        }
        database.withTransaction {
            conversationDAO.insert(
                conversationToConversationEntity(conversation)
            )
            saveMessageNodes(conversation.id.toString(), conversation.messageNodes)
        }
        refreshIndex(conversation)
    }

    suspend fun updateConversation(conversation: Conversation) {
        if (conversation.messageLoadIncomplete) {
            Log.e(TAG, "Refusing to overwrite incompletely loaded conversation")
            return
        }
        database.withTransaction {
            conversationDAO.update(
                conversationToConversationEntity(conversation)
            )
            // 删除旧的节点，插入新的节点
            messageNodeDAO.deleteByConversation(conversation.id.toString())
            saveMessageNodes(conversation.id.toString(), conversation.messageNodes)
        }
        refreshIndex(conversation)
    }

    /**
     * Compare and upsert one node against the last committed state, never a streaming draft.
     * Caller holds the session save mutex. Generation defers indexing; an explicit edit
     * commits its timestamp and replaces just this node's index in the same transaction.
     * Missing existing rows are conflicts; only a genuinely new tail may be inserted.
     */
    internal suspend fun upsertMessageNode(
        base: Conversation,
        node: MessageNode,
        editAt: Instant? = null,
        canCommit: () -> Boolean = { true },
    ): Boolean {
        if (base.messageLoadIncomplete || node.selectIndex !in node.messages.indices ||
            node.messages.any { it.hasBase64Part() } || node.messages.distinctBy { it.id }.size != node.messages.size
        ) return false
        val position = base.messageNodes.indexOfLast { it.id == node.id }
        val inserting = position == -1
        if (editAt != null && inserting) return false
        // For a new answer, its input must still be the same selected tail, including its content.
        val anchorPosition = if (inserting) base.messageNodes.lastIndex else position
        val anchor = base.messageNodes.getOrNull(anchorPosition)
        val id = base.id.toString()
        val key = node.id.toString()
        val encoded = JsonInstant.encodeToString(node.messages).replaceLoneSurrogates()
        if (encoded.encodeToByteArray().size > 16_777_216) return false // loadMessageNodes recovery limit
        val expected = anchor?.let { JsonInstant.encodeToString(it.messages).replaceLoneSurrogates() }
        return database.withTransaction {
            val guard = getConversationSaveGuard(base.id) ?: return@withTransaction false
            if (guard.assistantId != base.assistantId || guard.nodeCount != base.messageNodes.size) {
                return@withTransaction false
            }
            val db = database.openHelper.writableDatabase
            if (inserting && messageNodeDAO.containsId(key)) return@withTransaction false
            if (anchor != null) {
                // Match the logical position even when compression left sparse node_index values.
                val anchorId = anchor.id.toString()
                if (messageNodeDAO.nodeIdAt(id, anchorPosition) != anchorId) return@withTransaction false
                val bytes = messageNodeDAO.differingMessageBytes(id, anchorId, anchor.selectIndex, checkNotNull(expected))
                    ?: return@withTransaction false
                if (bytes != -1) {
                    if (bytes !in 1..16_777_216) return@withTransaction false
                    // Older encoders may omit defaults or order fields differently. Reject unreadable data.
                    val stored = MigrationJsonColumn.NODE_MESSAGES.readJson(db, anchorId, bytes)
                    val decoded = try {
                        JsonInstant.decodeFromString<List<UIMessage>>(stored)
                    } catch (_: IllegalArgumentException) {
                        return@withTransaction false
                    }
                    if (decoded != anchor.messages) return@withTransaction false
                }
            }
            if (!canCommit()) return@withTransaction false
            // API 26 ships SQLite before 3.24. Choose the UPSERT branch under the same
            // write transaction as the checks above; never REPLACE an existing node.
            if (inserting) {
                db.compileStatement(
                    """INSERT INTO message_node(id, conversation_id, node_index, messages, select_index)
                       SELECT ?, ?, COALESCE(MAX(node_index), -1) + 1, ?, ? FROM message_node WHERE conversation_id = ?"""
                ).use { statement ->
                    statement.bindString(1, key)
                    statement.bindString(2, id)
                    statement.bindString(3, encoded)
                    statement.bindLong(4, node.selectIndex.toLong())
                    statement.bindString(5, id)
                    check(statement.executeInsert() != -1L)
                }
            } else {
                db.compileStatement(
                    "UPDATE message_node SET messages = ?, select_index = ? WHERE id = ? AND conversation_id = ?"
                ).use { statement ->
                    statement.bindString(1, encoded)
                    statement.bindLong(2, node.selectIndex.toLong())
                    statement.bindString(3, key)
                    statement.bindString(4, id)
                    check(statement.executeUpdateDelete() == 1)
                }
            }
            if (editAt != null) {
                // The row and node guards above run in this write transaction. A clock rollback
                // is not a conflict; use the same monotonic timestamp for the parent and FTS.
                val timestamp = guard.editTimestamp(editAt)
                db.compileStatement("UPDATE conversationentity SET update_at = ? WHERE id = ?").use {
                    it.bindLong(1, timestamp)
                    it.bindString(2, id)
                    check(it.executeUpdateDelete() == 1) { "Conversation changed during edit" }
                }
                messageFtsManager.replaceNodeInTransaction(db, base.copy(updateAt = Instant.ofEpochMilli(timestamp)), node)
            }
            true
        }
    }

    /** The model ran outside Room. Recheck the entire snapshot and append only its new replies. */
    internal suspend fun appendProactiveMessages(
        base: Conversation,
        replies: List<UIMessage>,
        canCommit: () -> Boolean = { true },
    ): Conversation? {
        if (base.messageLoadIncomplete || replies.isEmpty()) return null
        val ids = replies.mapTo(mutableSetOf()) { it.id }
        if (ids.size != replies.size || replies.any { it.role != MessageRole.ASSISTANT || it.hasBase64Part() } ||
            base.messageNodes.any { node -> node.messages.any { it.id in ids } }
        ) return null
        val additions = replies.map { it.toMessageNode() }
        val encoded = additions.map { JsonInstant.encodeToString(it.messages).replaceLoneSurrogates() }
        val id = base.id.toString()
        return database.withTransaction {
            val stored = getConversationById(base.id) ?: return@withTransaction null
            // Conversation equality includes assistant, summary, all branches and selected indices.
            if (stored.messageLoadIncomplete || stored != base || !canCommit()) return@withTransaction null
            val db = database.openHelper.writableDatabase
            // Compression leaves gaps. Use the actual tail, and never use the DAO's REPLACE on collision.
            db.compileStatement(
                """INSERT INTO message_node(id, conversation_id, node_index, messages, select_index)
                   SELECT ?, ?, COALESCE(MAX(node_index), -1) + 1, ?, 0
                   FROM message_node WHERE conversation_id = ?"""
            ).use { insert ->
                insert.bindString(2, id)
                insert.bindString(4, id)
                additions.forEachIndexed { index, node ->
                    insert.bindString(1, node.id.toString())
                    insert.bindString(3, encoded[index])
                    check(insert.executeInsert() != -1L)
                }
            }
            val now = System.currentTimeMillis()
            db.compileStatement("UPDATE conversationentity SET update_at = ? WHERE id = ?").use {
                it.bindLong(1, now)
                it.bindString(2, id)
                check(it.executeUpdateDelete() == 1)
            }
            stored.copy(messageNodes = stored.messageNodes + additions, updateAt = Instant.ofEpochMilli(now))
        }
    }

    internal suspend fun refreshProactiveIndex(committed: Conversation) = refreshIndex(committed)

    private suspend fun refreshIndex(committed: Conversation) {
        try {
            messageFtsManager.indexConversation(committed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Conversation committed but search indexing failed", e)
        }
    }

    suspend fun deleteConversation(conversation: Conversation) {
        // 获取完整的 Conversation（包含 messageNodes）以正确清理文件
        val fullConversation = if (conversation.messageNodes.isEmpty()) {
            getConversationById(conversation.id) ?: conversation
        } else {
            conversation
        }
        val conversationId = conversation.id.toString()
        messageFtsManager.deleteConversation(conversationId)
        database.withTransaction {
            // 收藏表和会话没有外键，要单独删
            favoriteDAO.deleteNodeFavoritesOfConversation(conversationId)
            // message_node 会通过 CASCADE 自动删除
            conversationDAO.delete(
                conversationToConversationEntity(conversation)
            )
        }
        // A fork can still reference the same local media, including in a non-selected branch.
        val unused = fullConversation.files.distinct().filterNot { hasFileReference(it.toString()) }
        if (unused.isNotEmpty()) filesManager.deleteChatFiles(unused)
    }

    /** 删除这些节点的收藏，节点从会话里移除后调用 */
    suspend fun deleteNodeFavorites(conversationId: Uuid, nodeIds: Collection<Uuid>) {
        nodeIds
            .map { NodeFavoriteAdapter.buildRefKey(conversationId.toString(), it.toString()) }
            .chunked(500)
            .forEach { favoriteDAO.deleteByRefKeys(it) }
    }

    suspend fun searchMessages(
        keyword: String,
        sort: MessageSearchSort = MessageSearchSort.RELEVANCE,
        assistantId: Uuid? = null,
    ) = messageFtsManager.search(keyword, sort, assistantId?.let { listOf(it.toString()) })

    /** 只在 [assistantIds] 这些助手的对话里搜索 */
    suspend fun searchMessagesOfAssistants(keyword: String, assistantIds: Set<Uuid>) =
        messageFtsManager.search(keyword, MessageSearchSort.RELEVANCE, assistantIds.map { it.toString() })

    suspend fun rebuildAllIndexes(
        onProgress: suspend (current: Int, total: Int) -> Unit = { _, _ -> },
    ): Int = withContext(Dispatchers.IO) {
        // indexConversation replaces a single conversation atomically. Keep old rows on failure or cancellation.
        val failures = rebuildIndexes(conversationDAO.getAllIds(), onProgress) { id ->
            val entity = conversationDAO.getConversationById(id) ?: return@rebuildIndexes
            val nodes = loadMessageNodes(id)
            check(!nodes.incomplete)
            val conversation = checkNotNull(conversationEntityToConversation(entity, nodes.items))
            messageFtsManager.indexConversation(conversation)
        }
        messageFtsManager.deleteOrphans()
        failures
    }

    suspend fun deleteConversationOfAssistant(assistantId: Uuid) {
        getConversationsOfAssistant(assistantId).first().forEach { conversation ->
            deleteConversation(conversation)
        }
    }

    fun conversationToConversationEntity(conversation: Conversation): ConversationEntity {
        require(conversation.messageNodes.none { it.messages.any { message -> message.hasBase64Part() } })
        return ConversationEntity(
            id = conversation.id.toString(),
            title = conversation.title,
            nodes = "[]",  // nodes 现在存储在单独的表中
            createAt = conversation.createAt.toEpochMilli(),
            updateAt = conversation.updateAt.toEpochMilli(),
            assistantId = conversation.assistantId.toString(),
            chatSuggestions = JsonInstant.encodeToString(conversation.chatSuggestions).replaceLoneSurrogates(),
            isPinned = conversation.isPinned,
            customSystemPrompt = conversation.customSystemPrompt ?: "",
            modeInjectionIds = JsonInstant.encodeToString(conversation.modeInjectionIds),
            lorebookIds = JsonInstant.encodeToString(conversation.lorebookIds),
            workspaceCwd = conversation.workspaceCwd ?: "",
            folderId = conversation.folderId?.toString() ?: "",
            rollingContextSummary = conversation.rollingContextSummary
                ?.let { JsonInstant.encodeToString(it) } ?: "",
            config = conversation.config?.let { JsonInstant.encodeToString(it).replaceLoneSurrogates() } ?: "",
        )
    }

    fun getPinnedConversations(): Flow<List<Conversation>> {
        return conversationDAO
            .getPinnedConversations()
            .map { flow ->
                flow.mapNotNull { entity ->
                    conversationEntityToConversation(entity, emptyList())
                }
            }
    }

    suspend fun togglePinStatus(conversationId: Uuid) {
        val idStr = conversationId.toString()
        val currentlyPinned = conversationDAO.getConversationById(idStr)?.isPinned ?: false
        conversationDAO.updatePinStatus(
            id = idStr,
            isPinned = !currentlyPinned
        )
    }

    suspend fun updatePinStatus(conversationId: Uuid, isPinned: Boolean) {
        conversationDAO.updatePinStatus(
            id = conversationId.toString(),
            isPinned = isPinned,
        )
    }

    suspend fun updateConversationAssistant(conversationId: Uuid, assistantId: Uuid) {
        conversationDAO.updateAssistantId(conversationId.toString(), assistantId.toString())
    }

    /**
     * 只更新会话持有的配置（含注入绑定和工作目录），不重写消息节点。
     */
    suspend fun updateConversationConfig(conversation: Conversation) {
        if (conversation.messageLoadIncomplete) return
        conversationDAO.updateConfig(
            id = conversation.id.toString(),
            config = conversation.config?.let { JsonInstant.encodeToString(it).replaceLoneSurrogates() } ?: "",
            modeInjectionIds = JsonInstant.encodeToString(conversation.modeInjectionIds),
            lorebookIds = JsonInstant.encodeToString(conversation.lorebookIds),
            workspaceCwd = conversation.workspaceCwd ?: "",
        )
    }

    suspend fun updateTitle(conversationId: Uuid, title: String) {
        conversationDAO.updateTitle(conversationId.toString(), title)
        messageFtsManager.updateTitle(conversationId.toString(), title)
    }

    suspend fun updateCustomSystemPrompt(conversationId: Uuid, customSystemPrompt: String?) {
        conversationDAO.updateCustomSystemPrompt(conversationId.toString(), customSystemPrompt ?: "")
    }

    suspend fun updateChatSuggestions(conversationId: Uuid, chatSuggestions: List<String>) {
        conversationDAO.updateChatSuggestions(
            id = conversationId.toString(),
            chatSuggestions = JsonInstant.encodeToString(chatSuggestions).replaceLoneSurrogates(),
        )
    }

    /**
     * 单列更新会话的文件夹归属，folderId 为 null 表示移出文件夹（未归类）。
     */
    suspend fun updateConversationFolderId(conversationId: Uuid, folderId: Uuid?) {
        conversationDAO.updateFolderId(
            id = conversationId.toString(),
            folderId = folderId?.toString() ?: ""
        )
    }

    /**
     * 单列更新会话的滚动压缩摘要，summary 为 null 表示清除。
     */
    suspend fun updateRollingContextSummary(
        conversationId: Uuid,
        summary: me.rerere.rikkahub.data.ai.context.RollingContextSummary?,
    ) {
        conversationDAO.updateRollingContextSummary(
            id = conversationId.toString(),
            summary = summary?.let { JsonInstant.encodeToString(it) } ?: ""
        )
    }

    private data class LoadedNodes(val items: List<MessageNode>, val incomplete: Boolean)

    private suspend fun loadMessageNodes(conversationId: String, preview: RecentChatPreview? = null): LoadedNodes {
        val favoriteNodeIds = favoriteDAO
            .getFavoriteNodeIdsOfConversation(conversationId)
            .mapNotNull { runCatching { Uuid.parse(it) }.getOrNull() }
            .toSet()

        return database.withTransaction {
            var incomplete = false
            val recovery = NodeRecoveryBudget()
            fun decode(entity: MessageNodeEntity) = readStoredNode(
                entity.id, entity.selectIndex, favoriteNodeIds,
                onIncomplete = { incomplete = true },
                decode = { onDropped -> decodeNodeMessages(entity, onDropped, onSanitized = { incomplete = true }) },
            )
            val total = messageNodeDAO.countNodesOfConversation(conversationId)
            val nodes = readChatPages(total, preview) { offset, pageSize ->
                val page = try {
                    messageNodeDAO.getNodesOfConversationPaged(conversationId, pageSize, offset)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: RuntimeException) {
                    currentCoroutineContext().ensureActive()
                    if (!e.isCursorWindowFailure()) {
                        if (e !is IllegalStateException) throw e
                        incomplete = true
                        return@readChatPages emptyList()
                    }
                    // A single large node must not hide the other 63 messages in this page.
                    val db = database.openHelper.readableDatabase
                    val recovered = mutableListOf<MessageNode>()
                    db.query(
                        "SELECT substr(id,1,37),node_index,select_index,length(CAST(messages AS BLOB)) FROM message_node " +
                            "WHERE conversation_id = ? ORDER BY node_index LIMIT ? OFFSET ?",
                        arrayOf<Any>(conversationId, pageSize, offset),
                    ).use { rows ->
                        while (rows.moveToNext()) {
                            currentCoroutineContext().ensureActive()
                            val id = rows.getString(0)
                            val bytes = rows.getLong(3)
                            if (Uuid.parseOrNull(id) == null) {
                                incomplete = true
                                continue
                            }
                            try {
                                val node = recovery.recover(
                                    bytes,
                                    read = { size ->
                                        val json = MigrationJsonColumn.NODE_MESSAGES.readJson(db, id, size)
                                        MessageNodeEntity(id, conversationId, rows.getInt(1), json, rows.getInt(2))
                                    },
                                    decode = ::decode,
                                )
                                if (node == null) incomplete = true else recovered.add(node)
                            } catch (badText: java.nio.charset.CharacterCodingException) {
                                incomplete = true
                                Log.w(TAG, "Invalid UTF-8 in oversized message", badText)
                            } catch (error: RuntimeException) {
                                if (!error.isCursorWindowFailure()) throw error
                                incomplete = true
                            }
                        }
                    }
                    if (recovered.size != pageSize) incomplete = true
                    return@readChatPages recovered
                }
                if (page.size != pageSize) incomplete = true
                page.mapNotNull { entity ->
                    currentCoroutineContext().ensureActive()
                    decode(entity)
                }
            }
            LoadedNodes(nodes, incomplete || nodes.size != total)
        }
    }

    private fun decodeNodeMessages(
        entity: MessageNodeEntity,
        onDropped: (Int) -> Unit,
        onSanitized: () -> Unit = {},
    ): List<UIMessage>? {
        // 先走严格反序列化，使旧版 SQLite 合并孤立代理对的 SerializationException 能进入修复分支。
        try {
            return JsonInstant.decodeFromString<List<UIMessage>>(entity.messages)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val repaired = entity.messages.splitSqliteMergedSurrogates()
            if (repaired != entity.messages) {
                try {
                    return JsonInstant.decodeFromString<List<UIMessage>>(repaired).also {
                        Log.w(TAG, "decodeNodeMessages: repaired node ${entity.id}", e)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                }
            }
            val source = if (repaired != entity.messages) repaired else entity.messages
            val decoded = ForeignBackupCompat.decodeMessages(
                encoded = source,
                json = JsonInstant,
                onDropped = onDropped,
                onSanitized = onSanitized,
            )
            if (decoded.isEmpty()) {
                Log.e(TAG, "decodeNodeMessages: skip broken node ${entity.id}", e)
                return null
            }
            return decoded
        }
    }

    private suspend fun saveMessageNodes(conversationId: String, nodes: List<MessageNode>) {
        val entities = nodes.mapIndexed { index, node ->
            MessageNodeEntity(
                id = node.id.toString(),
                conversationId = conversationId,
                nodeIndex = index,
                messages = JsonInstant.encodeToString(node.messages).replaceLoneSurrogates(),
                selectIndex = node.selectIndex
            )
        }
        messageNodeDAO.insertAll(entities)
    }
}

/**
 * 轻量级的会话查询结果，不包含 nodes 和 suggestions 字段
 */
data class LightConversationEntity(
    val id: String,
    val assistantId: String,
    val title: String,
    val isPinned: Boolean,
    val createAt: Long,
    val updateAt: Long,
    val folderId: String = "",
)

data class DrawerConversation(val conversation: Conversation, val floorCount: Int)

internal fun DrawerConversationRow.toDrawerConversation() =
    conversationSummaryToConversation(summary)?.let { DrawerConversation(it, floorCount) }

private fun conversationSummaryToConversation(entity: LightConversationEntity): Conversation? {
    return Conversation(
        id = Uuid.parseOrNull(entity.id) ?: return null,
        assistantId = Uuid.parseOrNull(entity.assistantId) ?: return null,
        title = entity.title,
        isPinned = entity.isPinned,
        createAt = Instant.ofEpochMilli(entity.createAt),
        updateAt = Instant.ofEpochMilli(entity.updateAt),
        messageNodes = emptyList(),
        folderId = entity.folderId.toFolderUuidOrNull(),
    )
}

data class ConversationPageResult(
    val items: List<Conversation>,
    val nextOffset: Int?,
)

package me.rerere.rikkahub.service

import androidx.room.withTransaction
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.entity.MemoryConsolidationEntity
import me.rerere.rikkahub.data.db.entity.MessageNodeEntity
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.NodeFavoriteTarget
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.NodeFavoriteAdapter
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.utils.replaceLoneSurrogates

/** Only replace the verified prefix. Never rewrite unrelated metadata or the retained tail. */
internal suspend fun AppDatabase.commitCompression(
    repo: ConversationRepository,
    source: Conversation,
    updated: Conversation,
    range: IntRange,
    changed: String,
    backupLabel: String? = "Pre-compression backup",
    validateSession: () -> Unit,
): Conversation? {
    require(range.first == 0 && !range.isEmpty() && range.last in source.messageNodes.indices)
    val checkpoint = updated.messageNodes.first()
    require(checkpoint.currentMessage.isContextCheckpoint &&
        updated.messageNodes.drop(1) == source.messageNodes.drop(range.last + 1))
    val encoded = JsonInstant.encodeToString(checkpoint.messages).replaceLoneSurrogates()
    // Keep the single new row readable even on devices with small CursorWindows.
    require(encoded.encodeToByteArray().size < 1_000_000) { "Compressed summary is too large to store safely" }
    return withTransaction {
        val stored = checkNotNull(repo.getConversationById(source.id)) { changed }
        check(stored.matchesCompressionSource(source, repo.getMessageNodeCount(source.id))) { changed }
        val backup = stored.prepareCompressionBackup(backupLabel, range, validateSession) { branch ->
            val original = checkNotNull(conversationDao().getConversationById(source.id.toString())) { changed }
            conversationDao().insert(original.copy(
                id = branch.id.toString(), title = branch.title, isPinned = false,
                createAt = branch.createAt.toEpochMilli(), updateAt = branch.updateAt.toEpochMilli(),
            ))
            // Copy the original JSON verbatim, including unselected alternatives and file URLs.
            // File cleanup checks references across conversations. Never copy or unlink files here.
            openHelper.writableDatabase.compileStatement(
                """INSERT INTO message_node (id, conversation_id, node_index, messages, select_index)
                   SELECT ?, ?, node_index, messages, select_index FROM message_node
                   WHERE conversation_id = ? AND id = ?"""
            ).use { statement ->
                statement.bindString(2, branch.id.toString())
                statement.bindString(3, source.id.toString())
                branch.messageNodes.forEachIndexed { index, node ->
                    statement.bindString(1, node.id.toString())
                    statement.bindString(4, stored.messageNodes[index].id.toString())
                    check(statement.executeInsert() != -1L) { changed }
                }
            }
            check(repo.getMessageNodeCount(branch.id) == stored.messageNodes.size) { changed }
            // Keep each favorite's identity and timestamps. Only the replaced prefix changes owner.
            val favorites = favoriteDao()
            for (index in range) {
                val old = stored.messageNodes[index]
                if (!old.isFavorite) continue
                val key = NodeFavoriteAdapter.buildRefKey(stored.id.toString(), old.id.toString())
                val existing = checkNotNull(favorites.getByRefKey(key)) { changed }
                val node = branch.messageNodes[index]
                val moved = NodeFavoriteAdapter.buildFavoriteEntity(
                    NodeFavoriteTarget(branch.id, branch.title, node.id, node), existing, existing.updatedAt,
                ).copy(snapshotJson = existing.snapshotJson)
                check(!favorites.existsByRefKey(moved.refKey)) { changed }
                favorites.upsert(moved)
            }
            // Same watermark as onConversationForked, committed before any worker can see the branch.
            memoryConsolidationDao().upsert(
                MemoryConsolidationEntity(branch.id.toString(), maxOf(System.currentTimeMillis(), branch.updateAt.toEpochMilli()))
            )
            repo.getConversationById(branch.id)
        }
        val dao = messageNodeDao()
        check(!dao.containsId(checkpoint.id.toString())) { changed }
        for (index in range) dao.deleteById(source.messageNodes[index].id.toString())
        dao.insert(MessageNodeEntity(checkpoint.id.toString(), source.id.toString(), 0, encoded, 0))
        repo.updateChatSuggestions(source.id, emptyList())
        validateSession() // Any concurrent edit aborts the entire Room transaction.
        backup
    }
}

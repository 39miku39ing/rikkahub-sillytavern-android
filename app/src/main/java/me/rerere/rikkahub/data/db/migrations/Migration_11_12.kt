package me.rerere.rikkahub.data.db.migrations

import android.util.Log
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.rikkahub.data.db.DatabaseMigrationTracker
import me.rerere.rikkahub.utils.JsonInstant
import kotlin.uuid.Uuid

private const val TAG = "Migration_11_12"

val Migration_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        Log.i(TAG, "migrate: start migrate from 11 to 12 (extracting message nodes to separate table)")
        DatabaseMigrationTracker.onMigrationStart(11, 12)
        db.beginTransaction()
        try {
            // 1. 创建 message_node 表
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS message_node (
                    id TEXT NOT NULL PRIMARY KEY,
                    conversation_id TEXT NOT NULL,
                    node_index INTEGER NOT NULL,
                    messages TEXT NOT NULL,
                    select_index INTEGER NOT NULL,
                    FOREIGN KEY (conversation_id) REFERENCES ConversationEntity(id) ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS index_message_node_conversation_id ON message_node(conversation_id)")

            // 2. 从 conversationentity.nodes 迁移数据到 message_node
            var migratedCount = 0
            var nodeCount = 0
            MigrationJsonColumn.NODES.forEachRow(db) { conversationId, json ->
                val nodesArray = JsonInstant.parseToJsonElement(json).jsonArray
                nodesArray.forEachIndexed { index, nodeElement ->
                    val nodeObject = nodeElement.jsonObject
                    val messagesElement = nodeObject["messages"] ?: JsonArray(emptyList())
                    // 保留原始 JSON，迁移旧版 UIMessagePart 类型名。
                    val messagesJson = JsonInstant.encodeToString(migrateMessagesElement(messagesElement))
                    val selectIndex = runCatching {
                        nodeObject["selectIndex"]?.jsonPrimitive?.int ?: 0
                    }.getOrDefault(0)
                    db.execSQL(
                        "INSERT INTO message_node (id, conversation_id, node_index, messages, select_index) VALUES (?, ?, ?, ?, ?)",
                        arrayOf<Any>(Uuid.random().toString(), conversationId, index, messagesJson, selectIndex)
                    )
                    nodeCount++
                }
                db.execSQL(
                    "UPDATE conversationentity SET nodes = '[]' WHERE id = ?",
                    arrayOf(conversationId)
                )
                migratedCount++
            }

            db.setTransactionSuccessful()
            Log.i(
                TAG,
                "migrate: migrate from 11 to 12 success ($migratedCount conversations, $nodeCount nodes)"
            )
        } finally {
            db.endTransaction()
            DatabaseMigrationTracker.onMigrationEnd()
        }
    }
}

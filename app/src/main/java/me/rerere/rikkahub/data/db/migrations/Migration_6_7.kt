package me.rerere.rikkahub.data.db.migrations

import android.util.Log
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put
import me.rerere.rikkahub.data.db.DatabaseMigrationTracker
import me.rerere.rikkahub.utils.JsonInstant
import kotlin.uuid.Uuid

private const val TAG = "Migration_6_7"

val Migration_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        Log.i(TAG, "migrate: start migrate from 6 to 7")
        DatabaseMigrationTracker.onMigrationStart(6, 7)
        db.beginTransaction()
        try {
            // 上一次迁移失败可能留下中间表，先清掉再重建
            db.execSQL("DROP TABLE IF EXISTS ConversationEntity_new")
            // 创建新表结构（不包含messages列）
            db.execSQL(
                """
                CREATE TABLE ConversationEntity_new (
                    id TEXT NOT NULL PRIMARY KEY,
                    assistant_id TEXT NOT NULL DEFAULT '0950e2dc-9bd5-4801-afa3-aa887aa36b4e',
                    title TEXT NOT NULL,
                    nodes TEXT NOT NULL,
                    usage TEXT,
                    create_at INTEGER NOT NULL,
                    update_at INTEGER NOT NULL,
                    truncate_index INTEGER NOT NULL DEFAULT -1
                )
            """.trimIndent()
            )

            // 只包装原始消息，保留旧类型和未知字段；格式错误时让整个事务回滚。
            var migratedCount = 0
            MigrationJsonColumn.LEGACY_MESSAGES.forEachRow(db) { id, json ->
                val messages = JsonInstant.parseToJsonElement(json).jsonArray
                val nodes = messages.mapIndexed { index, message ->
                    require(message is JsonObject) { "Invalid message $index in conversation $id" }
                    buildJsonObject {
                        put("id", Uuid.random().toString())
                        put("messages", JsonArray(listOf(message)))
                        put("selectIndex", 0)
                    }
                }
                db.execSQL(
                    """
                    INSERT INTO ConversationEntity_new
                        (id, assistant_id, title, nodes, usage, create_at, update_at, truncate_index)
                    SELECT id, assistant_id, title, ?, usage, create_at, update_at, truncate_index
                    FROM ConversationEntity WHERE id = ?
                    """.trimIndent(),
                    arrayOf(JsonInstant.encodeToString(JsonArray(nodes)), id)
                )
                migratedCount++
            }

            // 删除旧表
            db.execSQL("DROP TABLE ConversationEntity")

            // 重命名新表
            db.execSQL("ALTER TABLE ConversationEntity_new RENAME TO ConversationEntity")

            db.setTransactionSuccessful()

            Log.i(TAG, "migrate: migrate from 6 to 7 success ($migratedCount conversations updated)")
        } finally {
            db.endTransaction()
            DatabaseMigrationTracker.onMigrationEnd()
        }
    }
}

package me.rerere.rikkahub.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.db.migrations.MigrationJsonColumn
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent
import kotlin.uuid.Uuid

@RunWith(AndroidJUnit4::class)
class ReauditDataRegressionTest {
    @Test fun sanitizingOnePartMustNotSwitchBranch() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "recheck-${Uuid.random()}"
        val db = AppDatabaseFactory.create(ctx, name)
        try {
            val dao = db.messageNodeDao()
            val repo = ConversationRepository(
                db.conversationDao(),
                dao,
                db.favoriteDao(),
                db,
                KoinJavaComponent.get<FilesManager>(FilesManager::class.java),
                MessageFtsManager(db),
            )
            val source = Conversation(
                assistantId = Uuid.random(),
                messageNodes = listOf(UIMessage.user("seed").toMessageNode()),
            )
            repo.insertConversation(source)
            val row = dao.getNodesOfConversation(source.id.toString()).single()
            val branches = listOf(UIMessage.assistant("FIRST"), UIMessage.assistant("SECOND"))
            val raw = JsonInstant.encodeToString(branches)
            dao.update(row.copy(messages = raw, selectIndex = 1))
            assertEquals("SECOND", repo.getConversationById(source.id)!!.currentMessages.single().toText())
            val array = JsonInstant.parseToJsonElement(raw).jsonArray
            val first = array.first().jsonObject
            val extra = buildJsonObject { put("type", "UnknownForeignPart") }
            val changed = JsonObject(first + ("parts" to JsonArray(first.getValue("parts").jsonArray + extra)))
            val encoded = JsonArray(listOf(changed, array.last())).toString()
            dao.update(row.copy(messages = encoded, selectIndex = 1))
            val result = repo.getConversationById(source.id)!!
            assertTrue(result.messageLoadIncomplete)
            assertEquals(2, result.messageNodes.single().messages.size)
            assertEquals(1, dao.getNodesOfConversation(source.id.toString()).single().selectIndex)
            assertEquals("Selected branch changed after sanitization", "SECOND", result.currentMessages.single().toText())
        } finally {
            db.close()
            ctx.deleteDatabase(name)
        }
        Unit
    }

    @Test fun migrationReaderPreservesOrRejectsMalformedBytes() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "bytes-${Uuid.random()}"
        val db = AppDatabaseFactory.create(ctx, name)
        try {
            val sql = db.openHelper.writableDatabase
            sql.beginTransaction()
            try {
                sql.execSQL("CREATE TEMP TABLE ConversationEntity (id TEXT PRIMARY KEY, messages BLOB)")
                val bytes = "[\"".encodeToByteArray() +
                    byteArrayOf(0xed.toByte(), 0xa0.toByte(), 0x80.toByte()) +
                    "\"]".encodeToByteArray()
                sql.execSQL("INSERT INTO temp.ConversationEntity VALUES (?,?)", arrayOf("fixture", bytes))
                val decoded = try {
                    MigrationJsonColumn.LEGACY_MESSAGES.readJson(sql, "fixture", bytes.size)
                } catch (_: java.nio.charset.CharacterCodingException) {
                    return
                }
                assertFalse("Reader silently returned replacement character: $decoded", '\uFFFD' in decoded)
            } finally {
                sql.endTransaction()
            }
        } finally {
            db.close()
            ctx.deleteDatabase(name)
        }
    }
}

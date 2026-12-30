package me.rerere.rikkahub.data.db.migrations

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.uuid.Uuid

@RunWith(AndroidJUnit4::class)
class LegacyMessageMigrationTest {
    private val name = "legacy-message-migration-test"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    private fun SupportSQLiteDatabase.insertLegacy(id: String, messages: String) {
        execSQL(
            """
            INSERT INTO ConversationEntity (id, title, messages, usage, create_at, update_at, truncate_index)
            VALUES (?, '旧对话', ?, '{}', 10, 20, 3)
            """.trimIndent(),
            arrayOf(id, messages)
        )
    }

    @Test
    fun migrate6To7_preservesLegacyAndUnknownMessagesInOrder() {
        val json = """[{"parts":[{"type":"me.rerere.ai.ui.UIMessagePart.Text","text":"花灯"}]},
            {"parts":[{"type":"legacy.Custom","extra":[1,null]}],"unknown":true}]"""
        helper.createDatabase(name, 6).use { db ->
            db.insertLegacy("a", json)
            db.insertLegacy("b", "[]")
        }
        helper.runMigrationsAndValidate(name, 7, true, Migration_6_7).use { db ->
            db.query("SELECT nodes, title, usage, create_at, update_at, truncate_index FROM ConversationEntity ORDER BY id").use { rows ->
                assertEquals(2, rows.count)
                assertTrue(rows.moveToFirst())
                val nodes = JsonInstant.parseToJsonElement(rows.getString(0)).jsonArray
                val messages = JsonInstant.parseToJsonElement(json).jsonArray
                assertEquals(messages.size, nodes.size)
                val ids = mutableSetOf<Uuid>()
                nodes.forEachIndexed { index, element ->
                    val node = element.jsonObject
                    assertTrue(ids.add(Uuid.parse(node.getValue("id").jsonPrimitive.content)))
                    assertEquals(0, node.getValue("selectIndex").jsonPrimitive.int)
                    assertEquals(JsonArray(listOf(messages[index])), node.getValue("messages"))
                }
                assertEquals("旧对话", rows.getString(1))
                assertEquals("{}", rows.getString(2))
                assertEquals(10, rows.getInt(3))
                assertEquals(20, rows.getInt(4))
                assertEquals(3, rows.getInt(5))
                assertTrue(rows.moveToNext())
                assertEquals("[]", rows.getString(0))
            }
        }
    }

    @Test
    fun migrate6To7_invalidMessageRollsBackTableReplacement() {
        helper.createDatabase(name, 6).use { db ->
            db.insertLegacy("a", "[{}]")
            db.insertLegacy("b", "[null]")
            try {
                Migration_6_7.migrate(db)
                fail("A non-object message must abort migration")
            } catch (error: IllegalArgumentException) {
                assertTrue(error.message.orEmpty().contains("conversation b"))
            }
            db.query("SELECT messages FROM ConversationEntity ORDER BY id").use { rows ->
                assertEquals(2, rows.count)
                assertTrue(rows.moveToFirst())
                assertEquals("[{}]", rows.getString(0))
                assertTrue(rows.moveToNext())
                assertEquals("[null]", rows.getString(0))
            }
            db.query("SELECT name FROM sqlite_master WHERE name = 'ConversationEntity_new'").use {
                assertEquals(0, it.count)
            }
        }
    }

    @Test
    fun migrate13To14_mapsLargeMessageAcrossUtf8ChunkBoundary() {
        val prefix = """[{"parts":[{"type":"UIMessagePart.Text","text":""""
        // 让第一个四字节字符从首片最后一个字节开始。
        val text = "x".repeat(128 * 1024 - prefix.length - 1) + "🏮花灯".repeat(300_000)
        val json = prefix + text + """"},{"type":"legacy.Custom","output":[{"type":"Image"}]}]}]"""
        val expected = json.replace("UIMessagePart.Text", "text").replace("Image", "image")
        helper.createDatabase(name, 13).use { db ->
            db.execSQL("INSERT INTO ConversationEntity (id, title, nodes, create_at, update_at) VALUES ('c', 'test', '[]', 1, 2)")
            db.execSQL(
                "INSERT INTO message_node (id, conversation_id, node_index, messages, select_index) VALUES ('n', 'c', 0, ?, 0)",
                arrayOf(json)
            )
        }
        helper.runMigrationsAndValidate(name, 14, true, Migration_13_14).use { db ->
            db.query("SELECT messages = ? FROM message_node WHERE id = 'n'", arrayOf(expected)).use {
                assertTrue(it.moveToFirst())
                assertEquals(1, it.getInt(0))
            }
        }
    }
}

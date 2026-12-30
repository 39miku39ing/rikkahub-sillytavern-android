package me.rerere.rikkahub.data.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.requery.android.database.sqlite.SQLiteDatabase
import io.requery.android.database.sqlite.SQLiteDatabaseConfiguration
import me.rerere.rikkahub.data.db.AppDatabaseSchema
import me.rerere.rikkahub.data.db.SQLiteConfiguration
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class DatabaseBackupTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var directory: File

    @Before fun setUp() {
        directory = Files.createTempDirectory(context.cacheDir.toPath(), "database-backup-test-").toFile()
    }

    @After fun tearDown() {
        directory.deleteRecursively()
    }

    private fun open(file: File): SQLiteDatabase = SQLiteDatabase.openDatabase(
        SQLiteConfiguration.configure(context, SQLiteDatabaseConfiguration(file.path, SQLiteDatabase.CREATE_IF_NECESSARY)),
        null,
        null,
    )

    private fun createWalDatabase(file: File): SQLiteDatabase = open(file).apply {
        enableWriteAheadLogging()
        query("PRAGMA wal_autocheckpoint=0").use { assertTrue(it.moveToFirst()) }
        execSQL("CREATE TABLE messages (id INTEGER PRIMARY KEY, text TEXT)")
        query("PRAGMA wal_checkpoint(TRUNCATE)").use { assertTrue(it.moveToFirst()) }
        execSQL("INSERT INTO messages(text) VALUES ('committed only in WAL')")
        assertTrue(File(file.path + "-wal").length() > 0)
    }

    @Test fun legacyWalIsMergedWithoutShmAndWithoutChangingOriginalArchiveFiles() {
        val source = File(directory, "source")
        val staged = File(directory, "rikka_hub")
        createWalDatabase(source).use {
            source.copyTo(staged)
            File(source.path + "-wal").copyTo(File(staged.path + "-wal"))
        }
        DatabaseBackup.normalize(context, staged)
        assertFalse(File(staged.path + "-wal").exists())
        assertFalse(File(staged.path + "-shm").exists())
        open(staged).use {
            assertEquals("committed only in WAL", it.stringForQuery("SELECT text FROM messages", null))
        }
    }

    @Test fun snapshotContainsWalCommitsAndFtsTablesAndNeedsNoSidecars() {
        val source = File(directory, "source")
        val snapshot = File(directory, "snapshot")
        createWalDatabase(source).use {
            it.execSQL("CREATE VIRTUAL TABLE search USING fts5(text, tokenize='simple')")
            it.execSQL("INSERT INTO search(text) VALUES ('hello backup')")
            DatabaseBackup.createSnapshot(it, snapshot)
            // Subsequent writes must not appear in the already-created snapshot.
            it.execSQL("INSERT INTO messages(text) VALUES ('after snapshot')")
        }
        assertFalse(File(snapshot.path + "-wal").exists())
        assertFalse(File(snapshot.path + "-shm").exists())
        DatabaseBackup.normalize(context, snapshot)
        open(snapshot).use {
            assertEquals(1L, it.longForQuery("SELECT count(*) FROM messages", null))
            assertEquals(1L, it.longForQuery("SELECT count(*) FROM search WHERE search MATCH 'hello'", null))
        }
    }

    private fun createCoreTables(db: SQLiteDatabase, omitSelectIndex: Boolean) {
        val conversation = AppDatabaseSchema.TABLES.single { it.name == "ConversationEntity" }
        val node = AppDatabaseSchema.TABLES.single { it.name == "message_node" }
        db.execSQL(conversation.createSql)
        db.execSQL(node.createSql)
        if (omitSelectIndex) db.execSQL("ALTER TABLE message_node DROP COLUMN select_index")
        db.version = AppDatabaseSchema.VERSION
    }

    @Test fun missingRequiredColumnCannotReachRoomCompatibilityFallback() {
        val file = File(directory, "missing-column")
        open(file).use { createCoreTables(it, omitSelectIndex = true) }
        val failure = runCatching { DatabaseBackup.upgradeToCurrent(context, file, JsonInstant) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException && failure.message.orEmpty().contains("message_node.select_index"))
    }

    @Test fun repairableColumnAndLargeUtf8MessageSurviveUpgrade() {
        val file = File(directory, "large-message")
        val prefix = "[{\"parts\":[{\"type\":\"text\",\"text\":\""
        val text = "a".repeat(128 * 1024 - prefix.length - 1) + "你好" + "b".repeat(3 * 1024 * 1024)
        val part = prefix + text + "\"}"
        val original = part + """,{"type":"unknown_backup_part"}]}]"""
        val expected = part + "]}]"
        open(file).use { db ->
            createCoreTables(db, omitSelectIndex = false)
            db.execSQL("ALTER TABLE ConversationEntity DROP COLUMN suggestions")
            db.execSQL("INSERT INTO ConversationEntity(id,title,nodes,create_at,update_at) VALUES ('c','title','[]',1,1)")
            db.execSQL(
                "INSERT INTO message_node(id,conversation_id,node_index,messages,select_index) VALUES ('n','c',0,?,0)",
                arrayOf<Any>(original),
            )
        }
        DatabaseBackup.upgradeToCurrent(context, file, JsonInstant)
        open(file).use { db ->
            assertEquals("[]", db.stringForQuery("SELECT suggestions FROM ConversationEntity", null))
            db.query("SELECT messages = ? FROM message_node WHERE id = 'n'", arrayOf<Any>(expected)).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
        }
    }

    @Test fun corruptDatabaseIsRejected() {
        val file = File(directory, "invalid")
        file.writeText("not a SQLite database")
        var failed = false
        try {
            DatabaseBackup.normalize(context, file)
        } catch (_: Exception) {
            failed = true
        }
        assertTrue("Corrupt backup must not be published", failed)
    }
}

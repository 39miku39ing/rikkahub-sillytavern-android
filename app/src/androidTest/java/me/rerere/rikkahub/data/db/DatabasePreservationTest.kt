package me.rerere.rikkahub.data.db

import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID

class DatabasePreservationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "preservation-${UUID.randomUUID()}"
    private val file = context.getDatabasePath(name)

    @After
    fun cleanUp() {
        context.deleteDatabase(name)
    }

    @Test
    fun corruptionCallbackPreservesOpenDatabaseAndWalFiles() {
        val room = AppDatabaseFactory.create(context, name)
        try {
            val db = room.openHelper.writableDatabase
            db.execSQL("CREATE TABLE preservation_probe (value TEXT)")
            db.execSQL("INSERT INTO preservation_probe VALUES ('keep')")
            val files = listOf(file, File("$file-wal"), File("$file-shm"))
            files.forEach { assertTrue(it.name, it.isFile) }
            val callback = object : SupportSQLiteOpenHelper.Callback(db.version) {
                override fun onCreate(db: SupportSQLiteDatabase) = Unit
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                override fun onCorruption(db: SupportSQLiteDatabase) = error("Unexpected delegation")
            }
            KeepFilesOnCorruptionCallback(callback).onCorruption(db)
            files.forEach { assertTrue(it.name, it.isFile) }
            db.query("SELECT value FROM preservation_probe").use {
                assertTrue(it.moveToFirst())
                assertEquals("keep", it.getString(0))
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun missingDowngradePathPreservesVersionAndData() {
        val room = AppDatabaseFactory.create(context, name)
        try {
            val db = room.openHelper.writableDatabase
            db.execSQL("CREATE TABLE preservation_probe (value TEXT)")
            db.execSQL("INSERT INTO preservation_probe VALUES ('keep')")
            db.version = 9999
        } finally {
            room.close()
        }
        val older = AppDatabaseFactory.create(context, name)
        try {
            val failure = runCatching { older.openHelper.writableDatabase }.exceptionOrNull()
            assertTrue("Expected migration failure, got $failure", failure is IllegalStateException)
        } finally {
            older.close()
        }
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            assertEquals(9999, db.version)
            db.rawQuery("SELECT value FROM preservation_probe", null).use {
                assertTrue(it.moveToFirst())
                assertEquals("keep", it.getString(0))
            }
        }
    }
}

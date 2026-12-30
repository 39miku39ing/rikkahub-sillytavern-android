package me.rerere.rikkahub.data.sync

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class BackupRestoreGuardTest {
    @Test fun coreTableRequirementsFollowHistoricalSchemas() {
        for (version in 1..34) {
            val tables = mutableSetOf("ConversationEntity")
            if (version >= 12) tables.add("message_node")
            DatabaseBackup.requireCoreTables(version, tables::contains)
            for (missing in tables) {
                val failure = runCatching {
                    DatabaseBackup.requireCoreTables(version, (tables - missing)::contains)
                }.exceptionOrNull()
                assertTrue("v$version missing $missing", failure is IllegalArgumentException)
            }
        }
    }

    @Test fun missingSelectedDatabaseBlocksPublicationButFilesOnlyRestoresImages() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val root = Files.createTempDirectory(app.cacheDir.toPath(), "backup-guard-").toFile()
        val context = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = root.resolve("files").apply { mkdirs() }
            override fun getCacheDir() = root.resolve("cache").apply { mkdirs() }
            override fun getNoBackupFilesDir() = root.resolve("no-backup").apply { mkdirs() }
            override fun getDatabasePath(name: String): File = root.resolve(name)
        }
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = scope) { root.resolve("test.preferences_pb") }
        val db = AppDatabaseFactory.create(context)
        try {
            val manager = BackupManager(context, db, SettingsStore(store, scope), JsonInstant)
            val image = context.filesDir.resolve("images/generated.png")
            image.parentFile!!.mkdirs()
            image.writeText("generated image")
            val archive = manager.createBackup(includeDatabase = false, includeFiles = true)
            assertTrue(image.delete())
            val pending = context.noBackupFilesDir.resolve("backup-restore/pending")
            val failure = runCatching {
                manager.stageRestore(archive, includeDatabase = true, includeFiles = true)
            }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException)
            assertFalse(pending.exists())
            manager.stageRestore(archive, includeDatabase = false, includeFiles = true)
            assertEquals("generated image", pending.resolve("payload/files/images/generated.png").readText())
            assertFalse(image.exists())
        } finally {
            job.cancelAndJoin()
            db.close()
            root.deleteRecursively()
        }
    }
}

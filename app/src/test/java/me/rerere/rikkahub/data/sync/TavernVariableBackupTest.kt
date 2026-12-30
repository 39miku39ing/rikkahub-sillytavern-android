package me.rerere.rikkahub.data.sync

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import me.rerere.rikkahub.data.sync.BackupManager.Companion.checkedSettingsObject
import me.rerere.rikkahub.data.sync.BackupManager.Companion.encodeSettings
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.zip.ZipEntry

class TavernVariableBackupTest {
    @get:Rule val temporary = TemporaryFolder()

    private val snapshot = """
        {
          "version":2,"mutationVersion":9876543210,
          "global":{"code":"001","empty":"","nothing":null,"flag":false,"number":42},
          "chats":{"A":{"tree":{"枝":[1,true,null]}},"B":{"tree":["001",2]},"C":{}},
          "scoped":{"char:hero":{"level":3},"script:one":{"active":true}},
          "messageVars":{"A":[[{"choice":0},{"choice":1}]]},
          "globalInitialized":true,"initializedChats":["A","B","C","removed"],
          "deletedGlobalKeys":["gone"],"deletedChatKeys":{"C":["gone"]},
          "committedTurns":{"A":["branch:turn:macro"]},
          "legacyConflicts":{"global":{"number":{"runtime":42,"legacy":"old"}}}
        }
    """.trimIndent()

    private val files get() = temporary.root.resolve("files")
    private val live get() = files.resolve(TavernVariableBackup.ARCHIVE_PATH)
    private fun restore() = PendingRestore(temporary.root.resolve("restore"), temporary.root.resolve("db"), files)

    @Test fun freshRestorePreservesTheEntireSnapshotAndExportsOnlyStringViewsToLegacyClients() = runBlocking {
        val settings = Settings(
            macroGlobalVariables = mapOf("gone" to "stale", "obsolete" to "old"),
            macroChatVariables = mapOf(
                "A" to mapOf("tree" to "stale"),
                "C" to mapOf("gone" to "stale", "obsolete" to "old"),
                "removed" to mapOf("gone" to "stale"),
                "uninitialized" to mapOf("key" to "001"),
            ),
        )
        val export = TavernVariableBackup.prepare(snapshot, settings)
        val encoded = JsonInstant.encodeSettings(export.settings, 4, export.digest)
        val staging = restore().createStagingDirectory()
        val staged = staging.resolve("payload/${TavernVariableBackup.PAYLOAD_PATH}")
        staged.parentFile!!.mkdirs()
        staged.writeBytes(export.bytes)
        assertEquals(export.digest, TavernVariableBackup.validateStaged(staged, JsonInstant.checkedSettingsObject(encoded)))
        staging.resolve("settings.json").writeText(encoded)
        restore().publish(staging)
        assertFalse(live.exists())
        assertTrue(restore().apply { text ->
            TavernVariableBackup.verifyInstalled(files, JsonInstant.checkedSettingsObject(text))
            val legacy = JsonInstant.decodeFromString<Settings>(text)
            assertEquals(
                mapOf("code" to "001", "empty" to "", "nothing" to "", "flag" to "false", "number" to "42"),
                legacy.macroGlobalVariables,
            )
            assertEquals("""{"枝":[1,true,null]}""", legacy.macroChatVariables["A"]?.get("tree"))
            assertEquals("""["001",2]""", legacy.macroChatVariables["B"]?.get("tree"))
            assertTrue(legacy.macroChatVariables["C"].orEmpty().isEmpty())
            assertFalse("removed" in legacy.macroChatVariables)
            assertEquals(mapOf("key" to "001"), legacy.macroChatVariables["uninitialized"])
        })
        assertEquals(snapshot, live.readText())
        assertEquals("stale", settings.macroGlobalVariables["gone"])
        // Cold start with stale legacy data must still honor initialized scopes and tombstones.
        TavernVariableStore.clearForTest()
        try {
            TavernVariableStore.initialize(live)
            TavernVariableStore.importLegacy(settings.macroGlobalVariables, settings.macroChatVariables)
            assertTrue(TavernVariableStore.isDeleted(null, "gone"))
            assertTrue(TavernVariableStore.isDeleted("C", "gone"))
            assertFalse(TavernVariableStore.macroHas("C", "gone"))
            assertFalse(TavernVariableStore.macroHas("removed", "gone"))
            assertEquals(JsonPrimitive(42), TavernVariableStore.getGlobal()["number"])
        } finally {
            TavernVariableStore.clearForTest()
        }
    }

    @Test fun legacySettingsRetireOnlyTheOldSnapshotAndRollBackOnFailure() = runBlocking {
        live.parentFile!!.mkdirs()
        live.writeText(snapshot)
        val sibling = live.resolveSibling("other.json").apply { writeText("keep") }
        val legacy = """{"macroChatVariables":{"A":{"code":"001"}}}"""
        fun stage() {
            val staging = restore().createStagingDirectory()
            staging.resolve("settings.json").writeText(legacy)
            restore().publish(staging)
            assertEquals(snapshot, live.readText())
        }
        stage()
        val failure = runCatching {
            restore().apply {
                assertFalse(live.exists())
                throw IOException("Disk full")
            }
        }.exceptionOrNull()
        assertTrue(failure is RestoreFailedException && failure.cause is IOException)
        assertEquals(snapshot, live.readText())
        stage()
        assertTrue(restore().apply { assertEquals(legacy, it) })
        assertFalse(live.exists())
        assertEquals("keep", sibling.readText())
        TavernVariableStore.clearForTest()
        try {
            val settings = JsonInstant.decodeFromString<Settings>(legacy)
            TavernVariableStore.initialize(live)
            TavernVariableStore.importLegacy(settings.macroGlobalVariables, settings.macroChatVariables)
            assertEquals(JsonPrimitive("001"), TavernVariableStore.getChat("A")["code"])
            assertTrue(TavernVariableStore.getGlobal().isEmpty())
            assertTrue(TavernVariableStore.getScoped("char:hero").isEmpty())
            val migrated = TavernVariableStore.flushForBackup()
            assertEquals(migrated, live.readText())
            TavernVariableStore.validateSnapshot(migrated)
        } finally {
            TavernVariableStore.clearForTest()
        }
    }

    @Test fun interruptedInstallationRechecksTheInstalledBytesBeforeCommittingSettings() = runBlocking {
        live.parentFile!!.mkdirs()
        live.writeText("original")
        val staging = restore().createStagingDirectory()
        val export = TavernVariableBackup.prepare(snapshot, Settings())
        val staged = staging.resolve("payload/${TavernVariableBackup.PAYLOAD_PATH}")
        staged.parentFile!!.mkdirs()
        staged.writeBytes(export.bytes)
        staging.resolve("settings.json").writeText(JsonInstant.encodeSettings(export.settings, 1, export.digest))
        restore().publish(staging)
        class ProcessDeath : Error()
        assertTrue(runCatching { restore().apply { throw ProcessDeath() } }.exceptionOrNull() is ProcessDeath)
        assertEquals(snapshot, live.readText())
        live.writeText(snapshot.replace("001", "002"))
        val failure = runCatching {
            restore().apply { TavernVariableBackup.verifyInstalled(files, JsonInstant.checkedSettingsObject(it)) }
        }.exceptionOrNull()
        assertTrue(failure is RestoreFailedException && failure.cause is IllegalArgumentException)
        assertEquals("original", live.readText())
        assertFalse(restore().apply { error("Failed restore replayed") })
    }

    @Test fun archivesWithoutSettingsLeaveAllLiveVariablesAlone() = runBlocking {
        live.parentFile!!.mkdirs()
        live.writeText(snapshot)
        val staging = restore().createStagingDirectory()
        staging.resolve("payload/files/upload").mkdirs()
        staging.resolve("payload/files/upload/photo").writeText("photo")
        restore().publish(staging)
        assertTrue(restore().apply { error("No settings expected") })
        assertEquals(snapshot, live.readText())
    }

    @Test fun missingSourceAfterJournalCreationCannotMoveAnUntouchedOriginalIntoTheFailedBackup() = runBlocking {
        live.parentFile!!.mkdirs()
        live.writeText("original")
        val staging = restore().createStagingDirectory()
        staging.resolve("settings.json").writeText("settings")
        staging.resolve("journal.json").writeText(
            """[{"path":"files/st_runtime/vars.json","install":true,"hadOriginal":true}]"""
        )
        restore().publish(staging)
        val failure = runCatching { restore().apply { throw AssertionError("Unexpected settings write") } }.exceptionOrNull()
        assertTrue(failure is RestoreFailedException)
        assertEquals("original", live.readText())
    }

    @Test fun missingCorruptOrUnsupportedVariablesCannotSilentlyBecomeALegacyRestore() {
        val file = temporary.root.resolve("vars.json")
        val legacy = JsonObject(emptyMap())
        val marked = JsonObject(mapOf(TavernVariableBackup.DIGEST_KEY to JsonPrimitive("wrong")))
        assertEquals(null, TavernVariableBackup.validateStaged(file, legacy))
        assertThrows(IllegalArgumentException::class.java) { TavernVariableBackup.validateStaged(file, marked) }
        file.writeText(snapshot)
        assertThrows(IllegalArgumentException::class.java) { TavernVariableBackup.validateStaged(file, marked) }
        val invalidSnapshots = listOf(
            "", "{}", "{",
            snapshot.replace("\"version\":2", "\"version\":999"),
            snapshot.replace("\"deletedGlobalKeys\":[\"gone\"]", "\"deletedGlobalKeys\":[1]"),
        )
        for (invalid in invalidSnapshots) {
            file.writeText(invalid)
            assertTrue(runCatching { TavernVariableBackup.validateStaged(file, legacy) }.isFailure)
            assertTrue(runCatching { TavernVariableBackup.prepare(invalid, Settings()) }.isFailure)
        }
        file.writeBytes(snapshot.toByteArray().apply { this[snapshot.indexOf("001")] = 0xff.toByte() })
        assertThrows(java.nio.charset.CharacterCodingException::class.java) {
            TavernVariableBackup.validateStaged(file, legacy)
        }
        file.writeText("""{"version":1,"global":{},"chats":{},"scoped":{},"messageVars":{}}""")
        assertTrue(TavernVariableBackup.validateStaged(file, legacy) != null)
    }

    @Test fun variablesHaveASmallerBudgetThanAttachments() {
        val budget = BackupManager.BackupRestoreBudget()
        val oversized = TavernVariableBackup.MAX_BYTES + 1
        budget.consume(ZipEntry("upload/large").apply { size = oversized })
        assertThrows(IllegalArgumentException::class.java) {
            budget.consume(ZipEntry(TavernVariableBackup.ARCHIVE_PATH).apply { size = oversized })
        }
    }
}

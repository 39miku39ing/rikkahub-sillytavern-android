package me.rerere.rikkahub.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import me.rerere.rikkahub.data.datastore.migration.PreferenceStoreV1Migration
import me.rerere.rikkahub.data.datastore.migration.PreferenceStoreV2Migration
import me.rerere.rikkahub.data.datastore.migration.PreferenceStoreV3Migration
import me.rerere.rikkahub.data.datastore.migration.PreferenceStoreV4Migration
import me.rerere.rikkahub.data.datastore.migration.PreferenceStoreV5Migration
import me.rerere.rikkahub.data.datastore.migration.PreferenceStoreV6Migration
import me.rerere.rikkahub.data.datastore.migration.SettingsJsonMigrator
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class M01CharacterBookRestoreTest {
    @Test
    fun restoredBooksAndBindingsSurviveReopen() = verifyRestore(legacyDisk = false)

    @Test
    fun previouslyRestoredUnversionedStoreKeepsBooksAndBindingsDuringMigration() =
        verifyRestore(legacyDisk = true)

    private fun verifyRestore(legacyDisk: Boolean) = runBlocking {
        val character = Lorebook(
            name = "Synthetic character book",
            isCharacterBook = true,
            entries = listOf(PromptInjection.RegexInjection(content = "Edited after import")),
        )
        val global = Lorebook(name = "Synthetic global book")
        val owner = Assistant(name = "Owner", lorebookIds = setOf(global.id, character.id))
        val shared = Assistant(name = "Shared", lorebookIds = setOf(character.id))
        val backup = Settings(
            assistantId = owner.id,
            assistants = listOf(owner, shared),
            lorebooks = listOf(character, global),
        )
        val migrated = SettingsJsonMigrator.migrate(JsonInstant.encodeToString(backup))
        val restored = JsonInstant.decodeFromString<Settings>(migrated).normalized()
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val root = Files.createTempDirectory(cache.toPath(), "m01-restore-").toFile()
        try {
            val file = root.resolve("settings.preferences_pb")
            // Avoid Context.settingsStore: its singleton can point at the running app's file.
            withStore(file) { store, _ ->
                store.edit { prefs ->
                    // A fresh DataStore already ran migrations before this edit.
                    prefs.remove(SettingsStore.VERSION)
                    prefs.putSettings(restored, restoring = true)
                    assertEquals(SettingsJsonMigrator.CURRENT_VERSION, prefs[SettingsStore.VERSION])
                    if (legacyDisk) prefs.remove(SettingsStore.VERSION)
                }
            }
            withStore(file) { store, scope ->
                val loaded = SettingsStore(store, scope).awaitLoaded()
                assertEquals(SettingsJsonMigrator.CURRENT_VERSION, store.data.first()[SettingsStore.VERSION])
                assertEquals(backup.lorebooks, loaded.lorebooks)
                for (assistant in backup.assistants) {
                    val actual = loaded.assistants.single { it.id == assistant.id }
                    assertEquals(assistant.lorebookIds, actual.lorebookIds)
                }
            }
        } finally {
            root.deleteRecursively()
        }
    }

    private suspend fun withStore(file: File, block: suspend (DataStore<Preferences>, CoroutineScope) -> Unit) {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(
                scope = scope,
                migrations = listOf(
                    PreferenceStoreV1Migration(),
                    PreferenceStoreV2Migration(),
                    PreferenceStoreV3Migration(),
                    PreferenceStoreV4Migration(),
                    PreferenceStoreV5Migration(),
                    PreferenceStoreV6Migration(),
                ),
                produceFile = { file },
            )
            block(store, scope)
        } finally {
            job.cancelAndJoin()
        }
    }
}

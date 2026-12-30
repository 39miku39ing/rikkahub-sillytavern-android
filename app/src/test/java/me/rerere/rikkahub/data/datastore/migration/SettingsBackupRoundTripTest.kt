package me.rerere.rikkahub.data.datastore.migration

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.GroupActivationStrategy
import me.rerere.rikkahub.data.model.GroupChat
import me.rerere.rikkahub.data.model.GroupGenerationMode
import me.rerere.rikkahub.data.sync.BackupManager.Companion.checkedSettingsObject
import me.rerere.rikkahub.data.sync.BackupManager.Companion.encodeSettings
import me.rerere.rikkahub.data.sync.ForeignBackupCompat
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SettingsBackupRoundTripTest {
    @Test
    fun `metadata and unknown keys cannot stand in for a settings payload`() {
        for (value in listOf(
            "{}", """{"settingsVersion":6}""", """{"launchCount":12}""",
            """{"settingsVersion":1,"init":false,"futureOption":true,"titleModelId":null}""",
        )) {
            assertThrows(IllegalArgumentException::class.java) { JsonInstant.checkedSettingsObject(value) }
        }
        for (legacy in listOf("""{"dynamicColor":false}""", """{"assistants":[{"name":"legacy"}]}""")) {
            assertEquals(JsonInstant.parseToJsonElement(legacy), JsonInstant.checkedSettingsObject(legacy))
        }
    }

    private val group = GroupChat(
        activationStrategy = GroupActivationStrategy.NATURAL,
        generationMode = GroupGenerationMode.APPEND,
        autoModeDelay = 5,
        autoChatRounds = 5,
    )

    @Test
    fun `current backups preserve deliberately selected legacy values across repeated restores`() {
        var settings = Settings(groupChats = listOf(group))
        repeat(2) {
            val archive = JsonInstant.encodeSettings(settings, launchCount = 17)
            val root = JsonInstant.parseToJsonElement(archive).jsonObject
            assertEquals(JsonPrimitive(SettingsJsonMigrator.CURRENT_VERSION), root["settingsVersion"])
            assertEquals(JsonPrimitive(17), root["launchCount"])
            val migrated = SettingsJsonMigrator.migrate(archive)
            val sanitized = ForeignBackupCompat.sanitizeSettingsJson(migrated, JsonInstant)
            settings = JsonInstant.decodeFromString<Settings>(sanitized)
            assertEquals(group, settings.groupChats.single())
        }
    }

    @Test
    fun `only unversioned and pre V6 backups migrate matching group defaults`() {
        val updated = group.copy(
            activationStrategy = GroupActivationStrategy.LIST,
            generationMode = GroupGenerationMode.SWAP,
            autoModeDelay = 0,
        )
        val groups = JsonInstant.encodeToString(listOf(group))
        for (version in listOf(null, 5, 6, 7)) {
            val marker = version?.let { "\"settingsVersion\":$it," }.orEmpty()
            val migrated = SettingsJsonMigrator.migrate("""{$marker"groupChats":$groups}""")
            val restored = JsonInstant.decodeFromString<Settings>(migrated)
            assertEquals(if (version == null || version < 6) updated else group, restored.groupChats.single())
            val root = JsonInstant.parseToJsonElement(migrated).jsonObject
            assertEquals(JsonPrimitive(maxOf(version ?: 0, 6)), root["settingsVersion"])
            assertEquals(migrated, SettingsJsonMigrator.migrate(migrated))
        }
    }
}

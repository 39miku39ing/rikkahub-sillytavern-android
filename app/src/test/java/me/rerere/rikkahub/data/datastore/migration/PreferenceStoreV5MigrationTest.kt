package me.rerere.rikkahub.data.datastore.migration

import androidx.datastore.preferences.core.mutablePreferencesOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.ai.transformers.collectInjections
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.normalized
import me.rerere.rikkahub.data.datastore.putSettings
import me.rerere.rikkahub.data.datastore.toSettings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.data.model.selectPrompts
import me.rerere.rikkahub.data.sync.BackupManager.Companion.encodeSettings
import me.rerere.rikkahub.data.sync.ForeignBackupCompat
import me.rerere.rikkahub.ui.pages.assistant.detail.parseTavernCardJson
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class PreferenceStoreV5MigrationTest {
    private fun card(version: Int) = parseTavernCardJson(
        """{"spec":"chara_card_v$version","data":{"name":"Synthetic","character_book":{
            "name":"Source","entries":[{"id":1,"keys":["key"],"content":"original","enabled":true}]
        }}}"""
    )

    private fun edited(book: Lorebook) = book.copy(
        name = "Renamed",
        entries = listOf(book.entries.single().copy(content = "edited", enabled = true, priority = 71)),
    )

    @Test
    fun `backup applies V6 once and preserves customized group chats`() {
        val legacy = """{"activationStrategy":"NATURAL","generationMode":"APPEND","autoModeDelay":5,"autoChatRounds":5}"""
        val customized = legacy.replace("\"autoModeDelay\":5", "\"autoModeDelay\":9")
        val migrated = SettingsJsonMigrator.migrate("""{"groupChats":[$legacy,$customized]}""")
        val groups = JsonInstant.parseToJsonElement(migrated).jsonObject.getValue("groupChats").jsonArray
        val expected = """{"activationStrategy":"LIST","generationMode":"SWAP","autoModeDelay":0,"autoChatRounds":5}"""
        assertEquals(JsonInstant.parseToJsonElement(expected), groups[0])
        assertEquals(JsonInstant.parseToJsonElement(customized), groups[1])
        assertEquals(migrated, SettingsJsonMigrator.migrate(migrated))
    }

    @Test
    fun `restored materialized book controls injection even when embedded original is active`() {
        val (imported, books) = card(3)
        val tav = requireNotNull(imported.tavernData)
        val embedded = requireNotNull(tav.embeddedBook)
        // 当前导入器默认关掉两份条目。模拟旧备份中能独立触发的内嵌原文。
        val active = embedded.entries.single().copy(disable = false, constant = true)
        val assistant = imported.copy(tavernData = tav.copy(embeddedBook = embedded.copy(entries = listOf(active))))
        val book = books.single()
        val entry = book.entries.single().copy(enabled = true, constantActive = true)
        val global = Lorebook(entries = listOf(PromptInjection.RegexInjection(content = "global", constantActive = true)))
        val owner = assistant.copy(lorebookIds = setOf(book.id, global.id))
        roundTrip(listOf(owner), listOf(book.copy(entries = listOf(entry)), global)) { restored ->
            val materialized = restored.lorebooks.first()
            val original = materialized.entries.single()
            val edited = original.copy(content = "edited")
            fun injected(current: Lorebook, ids: Set<Uuid>? = null) = collectInjections(
                messages = listOf(UIMessage.user("key")),
                assistant = restored.assistants.single(),
                modeInjections = emptyList(),
                lorebooks = listOf(current, restored.lorebooks.last()),
                allowConversationBinding = ids != null,
                conversationLorebookIds = ids.orEmpty(),
            )
            assertEquals(listOf(original, global.entries.single()), injected(materialized))
            val renamed = materialized.copy(name = "Renamed", entries = listOf(edited))
            assertEquals(listOf(edited, global.entries.single()), injected(renamed))
            assertEquals(listOf(global.entries.single()), injected(renamed.copy(enabled = false)))
            val disabledEntry = renamed.copy(entries = listOf(edited.copy(enabled = false)))
            assertEquals(listOf(global.entries.single()), injected(disabledEntry))
            assertEquals(listOf(global.entries.single()), injected(renamed.copy(entries = emptyList())))
            assertEquals(listOf(edited), injected(renamed, setOf(book.id)))
            assertEquals(listOf(global.entries.single()), injected(renamed, setOf(global.id)))
            // 原物化书被删除，只剩未绑定的其他角色书，也不能恢复内嵌原文。
            val unrelated = renamed.copy(id = Uuid.random())
            assertEquals(listOf(global.entries.single()), injected(unrelated))
        }
        val savedEdit = edited(book)
        roundTrip(listOf(owner), listOf(savedEdit, global)) { restored ->
            val injections = collectInjections(
                messages = listOf(UIMessage.user("key")),
                assistant = restored.assistants.single(),
                modeInjections = emptyList(),
                lorebooks = restored.lorebooks,
            )
            assertEquals(listOf(savedEdit.entries.single(), global.entries.single()), injections)
        }
    }

    @Test
    fun `collectInjections uses only materialized PHI and depth for V2 and V3`() {
        for (version in listOf(2, 3)) {
            val (card, books) = parseTavernCardJson(
                """{"spec":"chara_card_v$version","data":{"name":"Synthetic","post_history_instructions":"after",
                    "extensions":{"depth_prompt":{"prompt":"depth","depth":2,"role":"user"}},
                    "character_book":{"entries":[{"id":1,"keys":["key"],"content":"original"}]}}}"""
            )
            val book = books.single()
            val owner = card.copy(lorebookIds = setOf(book.id))
            assertTrue(requireNotNull(owner.tavernData).embeddedBookMaterialized)
            fun injected(current: Lorebook) = collectInjections(
                listOf(UIMessage.user("key")), owner, emptyList(), listOf(current),
            ).map { it.content }.sorted()
            assertTrue(injected(book).isEmpty())
            val enabled = book.copy(entries = book.entries.map { it.copy(enabled = true, constantActive = true) })
            assertEquals(listOf("after", "depth", "original"), injected(enabled))
            assertTrue(injected(enabled.copy(enabled = false)).isEmpty())
            assertTrue(injected(enabled.copy(entries = emptyList())).isEmpty())
        }
    }

    @Test
    fun `collectInjections keeps standalone PHI and depth when no book was materialized`() {
        val (owner, books) = parseTavernCardJson(
            """{"spec":"chara_card_v3","data":{"name":"Synthetic","post_history_instructions":"after",
                "extensions":{"depth_prompt":{"prompt":"depth"}}}}"""
        )
        assertTrue(books.isEmpty())
        assertFalse(requireNotNull(owner.tavernData).embeddedBookMaterialized)
        val injections = collectInjections(listOf(UIMessage.user("key")), owner, emptyList(), books)
        assertEquals(listOf("after", "depth"), injections.map { it.content }.sorted())
    }

    @Test
    fun `collectInjections never revives legacy materialized originals after unbinding or deletion`() {
        val (card, books) = card(3)
        val tav = requireNotNull(card.tavernData)
        val embedded = requireNotNull(tav.embeddedBook)
        val active = embedded.entries.single().copy(disable = false, constant = true)
        val legacy = card.copy(
            lorebookIds = setOf(books.single().id),
            tavernData = tav.copy(
                embeddedBookMaterialized = false, embeddedBook = embedded.copy(entries = listOf(active)),
                postHistoryInstructions = "after", depthPrompt = "depth",
            ),
        )
        val migrated = Settings(assistants = listOf(legacy), lorebooks = books).normalized().assistants.single()
        for (remaining in listOf(books, emptyList())) {
            roundTrip(listOf(migrated.copy(lorebookIds = emptySet())), remaining) { restored ->
                val owner = restored.assistants.single()
                assertTrue(requireNotNull(owner.tavernData).embeddedBookMaterialized)
                assertNull(owner.selectPrompts(emptyList(), restored.lorebooks).embeddedBook)
                assertTrue(collectInjections(listOf(UIMessage.user("key")), owner, emptyList(), restored.lorebooks).isEmpty())
            }
        }
    }

    @Test
    fun `V4 disk upgrade preserves even unbound character books and still converts quota`() = runBlocking {
        val (assistant, books) = card(2)
        val book = edited(books.single())
        val disk = mutablePreferencesOf(
            SettingsStore.VERSION to 4,
            SettingsStore.LOREBOOKS to JsonInstant.encodeToString(listOf(book, book.copy(id = Uuid.random()))),
            SettingsStore.ASSISTANTS to JsonInstant.encodeToString(listOf(assistant.copy(lorebookIds = setOf(book.id)))),
            SettingsStore.PROVIDERS to """[{"type":"openai","balanceOption":{"enabled":true}}]""",
        )
        val migration = PreferenceStoreV5Migration()
        assertTrue(migration.shouldMigrate(disk))
        val migrated = migration.migrate(disk)
        assertEquals(disk[SettingsStore.LOREBOOKS], migrated[SettingsStore.LOREBOOKS])
        assertEquals(disk[SettingsStore.ASSISTANTS], migrated[SettingsStore.ASSISTANTS])
        assertTrue("quotaQuery" in migrated[SettingsStore.PROVIDERS].orEmpty())
        assertEquals(5, migrated[SettingsStore.VERSION])
        assertFalse(migration.shouldMigrate(migrated))
    }

    @Test
    fun `V3 embedded and edited materialized copies survive with shared references`() {
        val (assistant, books) = card(3)
        val book = edited(books.single())
        val global = Lorebook(name = "Global")
        val shared = Assistant(name = "Other", lorebookIds = setOf(book.id))
        roundTrip(
            listOf(assistant.copy(lorebookIds = setOf(global.id, book.id)), shared),
            listOf(global, book),
        )
    }

    @Test
    fun `materialized only card keeps its only copy including disabled state`() {
        val (assistant, books) = card(2)
        val book = edited(books.single()).copy(enabled = false)
        val external = assistant.copy(
            tavernData = requireNotNull(assistant.tavernData).copy(embeddedBook = null),
            lorebookIds = setOf(book.id),
        )
        roundTrip(listOf(external), listOf(book))
    }

    @Test
    fun `legacy embedded only card does not acquire duplicate books or bindings`() {
        val (imported, _) = card(2)
        val assistant = imported.copy(tavernData = requireNotNull(imported.tavernData).copy(embeddedBookMaterialized = false))
        assertEquals("original", assistant.tavernData?.embeddedBook?.entries?.single()?.content)
        roundTrip(listOf(assistant), emptyList()) { restored ->
            assertEquals(assistant.tavernData?.embeddedBook, restored.selectPrompts(restored.assistants.single()).embeddedBook)
        }
    }

    private fun cardWithoutBook(): Assistant {
        val (assistant, books) = parseTavernCardJson(
            """{"spec":"chara_card_v3","data":{"name":"Synthetic","description":"No embedded book"}}"""
        )
        assertTrue(books.isEmpty())
        assertTrue(assistant.lorebookIds.isEmpty())
        assertNull(requireNotNull(assistant.tavernData).embeddedBook)
        return assistant
    }

    @Test
    fun `card bound only to a regular external book keeps that binding and no embedded book`() {
        val book = Lorebook(
            name = "External",
            entries = listOf(PromptInjection.RegexInjection(name = "Entry", content = "external only")),
            isCharacterBook = false,
        )
        val assistant = cardWithoutBook().copy(lorebookIds = setOf(book.id))
        roundTrip(listOf(assistant), listOf(book)) { restored ->
            val card = restored.assistants.single()
            assertNull(requireNotNull(card.tavernData).embeddedBook)
            assertEquals(setOf(book.id), card.lorebookIds)
            assertFalse(restored.lorebooks.single().isCharacterBook)
            assertEquals(book, restored.lorebooks.single())
        }
    }

    @Test
    fun `card without any book stays unbound and creates no books`() {
        roundTrip(listOf(cardWithoutBook()), emptyList()) { restored ->
            val card = restored.assistants.single()
            assertNull(requireNotNull(card.tavernData).embeddedBook)
            assertTrue(card.lorebookIds.isEmpty())
            assertTrue(restored.lorebooks.isEmpty())
        }
    }

    private fun roundTrip(
        assistants: List<Assistant>,
        books: List<Lorebook>,
        verify: (Settings) -> Unit = {},
    ) = runBlocking {
        val source = Settings(assistantId = assistants.first().id, assistants = assistants, lorebooks = books)
        // A → B 用无版本的旧备份；B → A 走当前备份编码。两次都写入独立的空偏好存储。
        var archive = JsonInstant.encodeToString(source)
        repeat(2) {
            val migrated = SettingsJsonMigrator.migrate(archive)
            assertEquals(migrated, SettingsJsonMigrator.migrate(migrated))
            val sanitized = ForeignBackupCompat.sanitizeSettingsJson(migrated, JsonInstant)
            val staged = JsonInstant.encodeSettings(JsonInstant.decodeFromString<Settings>(sanitized), 0)
            val disk = mutablePreferencesOf()
            disk.putSettings(JsonInstant.decodeFromString<Settings>(staged).normalized(), restoring = true)
            assertEquals(6, disk[SettingsStore.VERSION])
            assertFalse(PreferenceStoreV5Migration().shouldMigrate(disk))
            assertFalse(PreferenceStoreV6Migration().shouldMigrate(disk))
            val loaded = disk.toSettings().normalized()
            assertEquals(books, loaded.lorebooks)
            assertEquals(source.assistantId, loaded.assistantId)
            assertEquals(assistants.map { it.id }, loaded.assistants.map { it.id })
            assistants.zip(loaded.assistants).forEach { (before, after) ->
                assertEquals(before.lorebookIds, after.lorebookIds)
                assertEquals(before.tavernData?.embeddedBook, after.tavernData?.embeddedBook)
            }
            verify(loaded)
            archive = JsonInstant.encodeSettings(loaded, 0)
        }
    }
}

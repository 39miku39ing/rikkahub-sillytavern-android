package me.rerere.rikkahub.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.uuid.Uuid
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.utils.JsonInstant

class SettingsStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    // 这些测试靠卡住读写来排时序，出问题时表现为一直挂着
    @get:Rule
    val timeout: Timeout = Timeout.seconds(30)

    private var opened: OpenedStore? = null

    @After
    fun tearDown() {
        runBlocking { opened?.close() }
    }

    // 同一个文件同一时间只能有一个 DataStore，重新打开前先关掉上一个
    private suspend fun open(loadGate: CompletableDeferred<Unit>? = null): OpenedStore {
        opened?.close()
        return OpenedStore(File(temp.root, "settings.preferences_pb"), loadGate).also { opened = it }
    }

    private suspend fun reopened(): Settings = open().store.awaitLoaded()

    @Test fun `one malformed book preserves raw list and bindings across full and incremental writes`() = runBlocking {
        val book = Lorebook(name = "intact")
        val ids = setOf(book.id, Uuid.random())
        val assistant = Assistant(lorebookIds = ids, quickMessageIds = setOf(Uuid.random()))
        val raw = """[ ${JsonInstant.encodeToString(book)}, {"id":"invalid"} ]"""
        open().disk.edit {
            it[SettingsStore.ASSISTANTS] = JsonInstant.encodeToString(listOf(assistant))
            it[SettingsStore.LOREBOOKS] = raw
        }
        val opened = open()
        val loaded = opened.store.awaitLoaded()
        assertEquals(setOf("lorebooks"), loaded.failedFields)
        assertEquals(ids, loaded.assistants.single().lorebookIds)
        assertEquals(emptySet<Uuid>(), loaded.assistants.single().quickMessageIds)
        opened.store.update { it.copy(themeId = "other") }
        assertEquals(raw, opened.disk.data.first()[SettingsStore.LOREBOOKS])
        opened.store.update { it.copy(assistants = listOf(it.assistants.single().copy(name = "renamed"))) }
        val stored = opened.disk.data.first()
        assertEquals(raw, stored[SettingsStore.LOREBOOKS])
        assertEquals(ids, stored.toSettings().assistants.single().lorebookIds)
        val reloaded = reopened()
        assertEquals("other", reloaded.themeId)
        assertEquals("renamed", reloaded.assistants.single().name)
        assertEquals(ids, reloaded.assistants.single().lorebookIds)
    }

    @Test fun `repair and reset release only the requested field and keep recovery copies`() = runBlocking {
        val book = Lorebook()
        val assistant = Assistant(lorebookIds = setOf(book.id, Uuid.random()))
        open().disk.edit {
            it[SettingsStore.ASSISTANTS] = JsonInstant.encodeToString(listOf(assistant))
            it[SettingsStore.LOREBOOKS] = "broken list"
            it[SettingsStore.HUADENG_SETTINGS] = "broken object"
            it[stringPreferencesKey("lorebooks_corrupt_0")] = "older"
        }
        val opened = open()
        opened.store.update { it.copy(lorebooks = listOf(book)) }
        val repaired = opened.disk.data.first()
        assertEquals("older", repaired[stringPreferencesKey("lorebooks_corrupt_0")])
        assertEquals("broken list", repaired[stringPreferencesKey("lorebooks_corrupt_1")])
        assertEquals("broken object", repaired[SettingsStore.HUADENG_SETTINGS])
        assertEquals(setOf(book.id), repaired.toSettings().assistants.single().lorebookIds)
        opened.store.resetStoredField(SettingsStore.HUADENG_SETTINGS.name)
        assertEquals("broken object", opened.disk.data.first()[stringPreferencesKey("huadeng_settings_corrupt_0")])
        val reloaded = reopened()
        assertEquals(emptySet<String>(), reloaded.failedFields)
        assertEquals(listOf(book), reloaded.lorebooks)
        assertEquals(HuaDengSettings(), reloaded.huadengSettings)
    }

    @Test fun `card import cannot merge into an unreadable list or clear its bindings`() = runBlocking {
        val ids = setOf(Uuid.random())
        val existing = Assistant(lorebookIds = ids)
        open().disk.edit {
            it[SettingsStore.ASSISTANTS] = JsonInstant.encodeToString(listOf(existing))
            it[SettingsStore.LOREBOOKS] = "broken"
        }
        val opened = open()
        val card = Assistant()
        val failure = runCatching { opened.store.importAssistant(card, listOf(Lorebook())) }.exceptionOrNull()
        assertEquals(IllegalArgumentException::class.java, failure?.javaClass)
        assertEquals(0, opened.disk.writes.get())
        opened.store.importAssistant(card, emptyList())
        assertEquals("broken", opened.disk.data.first()[SettingsStore.LOREBOOKS])
        val restored = reopened()
        assertEquals(listOf(existing.id, card.id), restored.assistants.map { it.id })
        assertEquals(ids, restored.assistants.first().lorebookIds)
    }

    @Test fun `terminal read failure wakes current and late startup collectors without writing defaults`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val opened = open(gate)
        val failure = java.io.IOException("unreadable settings")
        val waiting = CompletableDeferred<Throwable?>()
        launch(start = CoroutineStart.UNDISPATCHED) {
            waiting.complete(runCatching { opened.store.settingsFlowRaw.first() }.exceptionOrNull())
        }
        gate.completeExceptionally(failure)
        kotlinx.coroutines.withTimeout(5000) {
            // Coroutine stack trace recovery may wrap the original exception in a copy.
            fun assertReadFailure(error: Throwable?) {
                assertEquals(failure.javaClass, error?.javaClass)
                assertSame(failure, generateSequence(error) { it.cause }.last())
            }
            assertReadFailure(waiting.await())
            assertReadFailure(runCatching { opened.store.awaitLoaded() }.exceptionOrNull())
            assertReadFailure(runCatching { opened.store.settingsFlowRaw.first() }.exceptionOrNull())
        }
        assertEquals(true, opened.store.settingsFlow.value.init)
        assertEquals(0, opened.disk.writes.get())
    }

    @Test fun `failed card import is never published by later settings writes`() = runBlocking {
        val opened = open()
        val assistant = Assistant()
        val book = Lorebook()
        opened.disk.writeGate = CompletableDeferred<Unit>().also { it.completeExceptionally(java.io.IOException("full")) }
        val result = runCatching { opened.store.importAssistant(assistant, listOf(book)) }
        assertEquals(java.io.IOException::class.java, result.exceptionOrNull()?.javaClass)
        opened.disk.writeGate = null
        opened.store.update { it.copy(titlePrompt = "next") }
        val saved = reopened()
        assertFalse(saved.assistants.any { it.id == assistant.id })
        assertFalse(saved.lorebooks.any { it.id == book.id })
    }

    @Test fun `slow card import preserves concurrent preferences and linked books`() = runBlocking {
        val opened = open()
        val assistant = Assistant()
        val book = Lorebook()
        val gate = CompletableDeferred<Unit>()
        opened.disk.writeGate = gate
        val job = launch { opened.store.importAssistant(assistant, listOf(book)) }
        while (opened.disk.writes.get() == 0) delay(1)
        assertFalse(opened.store.settingsFlow.value.assistants.any { it.id == assistant.id })
        val change = launch(start = CoroutineStart.UNDISPATCHED) { opened.store.update { it.copy(titlePrompt = "edited") } }
        gate.complete(Unit)
        joinAll(job, change)
        val saved = reopened()
        assertEquals("edited", saved.titlePrompt)
        assertEquals(book.id, saved.assistants.single { it.id == assistant.id }.lorebookIds.single())
    }

    @Test
    fun `typing faster than the disk can write loses no keystroke`() = runBlocking {
        val opened = open()
        val store = opened.store
        store.update { it.copy(titlePrompt = "") }
        opened.disk.writeDelayMillis = 20

        val typing = "hello world".map { char ->
            // 和输入框一样：在当前显示的值后面追加，不等上一次写盘
            val shown = store.settingsFlow.value.titlePrompt
            launch(start = CoroutineStart.UNDISPATCHED) {
                store.update { it.copy(titlePrompt = shown + char) }
            }.also { delay(5) }
        }
        typing.joinAll()

        assertEquals("hello world", store.settingsFlow.value.titlePrompt)
        assertEquals("hello world", reopened().titlePrompt)
    }

    @Test
    fun `concurrent updates are all applied`() = runBlocking {
        val store = open().store
        store.update { it.copy(webServerPort = 0) }

        (1..8).map {
            launch(Dispatchers.Default) {
                repeat(50) { store.update { it.copy(webServerPort = it.webServerPort + 1) } }
            }
        }.joinAll()

        assertEquals(400, store.settingsFlow.value.webServerPort)
        assertEquals(400, reopened().webServerPort)
    }

    @Test
    fun `changes made during a slow write are flushed in a single write`() = runBlocking {
        val opened = open()
        val store = opened.store
        store.awaitLoaded()
        val gate = CompletableDeferred<Unit>()
        opened.disk.writeGate = gate

        val first = launch(start = CoroutineStart.UNDISPATCHED) { store.update { it.copy(webServerPort = 9001) } }
        while (opened.disk.writes.get() == 0) delay(1)
        val rest = (9002..9050).map { port ->
            launch(start = CoroutineStart.UNDISPATCHED) { store.update { it.copy(webServerPort = port) } }
        }
        gate.complete(Unit)
        (rest + first).joinAll()

        assertEquals(2, opened.disk.writes.get())
        assertEquals(9050, store.settingsFlow.value.webServerPort)
        assertEquals(9050, reopened().webServerPort)
    }

    @Test
    fun `fields that did not change are not rewritten`() = runBlocking {
        val opened = open()
        val store = opened.store
        store.update { it.copy(titlePrompt = "first") }
        // 绕过 store 直接改盘上的值：之后的写入如果把没变的字段也重写一遍，它就会被内存里的值盖回去
        opened.disk.edit { it[SettingsStore.OCR_PROMPT] = "on disk" }

        store.update { it.copy(titlePrompt = "second") }

        val stored = opened.disk.data.first()
        assertEquals("second", stored[SettingsStore.TITLE_PROMPT])
        assertEquals("on disk", stored[SettingsStore.OCR_PROMPT])
    }

    @Test
    fun `values repaired while loading are written back by the next update`() = runBlocking {
        // 盘上留着一个越界的下标，读盘时会被收回 0。它必须跟着下一次写入落盘，
        // 否则以后搜索服务变多、这个下标重新落在范围内时，重启后选中的服务会悄悄变掉
        open().disk.edit { it[SettingsStore.SEARCH_SELECTED] = 3 }
        val opened = open()
        val store = opened.store
        assertEquals(0, store.awaitLoaded().searchServiceSelected)

        store.update { it.copy(titlePrompt = "anything") }

        assertEquals(0, opened.disk.data.first()[SettingsStore.SEARCH_SELECTED])
    }

    @Test
    fun `objects that an update did not touch keep their identity`() = runBlocking {
        val store = open().store
        val before = store.awaitLoaded()

        store.update { it.copy(titlePrompt = "anything") }

        val after = store.settingsFlow.value
        assertSame(before.providers, after.providers)
        assertSame(before.assistants, after.assistants)
    }

    @Test
    fun `update issued before settings are loaded is applied on top of the stored settings`() = runBlocking {
        open().store.update { it.copy(titlePrompt = "custom") }

        val gate = CompletableDeferred<Unit>()
        val store = open(loadGate = gate).store
        val assistantId = DEFAULT_ASSISTANTS.last().id
        val update = launch(start = CoroutineStart.UNDISPATCHED) { store.selectAssistant(assistantId) }
        val loadedBeforeGate = !store.settingsFlow.value.init
        gate.complete(Unit)
        update.join()

        assertFalse(loadedBeforeGate)
        assertEquals("custom", store.settingsFlow.value.titlePrompt)
        assertEquals(assistantId, store.settingsFlow.value.assistantId)
        val stored = reopened()
        assertEquals("custom", stored.titlePrompt)
        assertEquals(assistantId, stored.assistantId)
    }

    @Test
    fun `first launch offers the built-in mode injection until the user removes it`() = runBlocking {
        val store = open().store
        assertEquals(DEFAULT_MODE_INJECTIONS, store.awaitLoaded().modeInjections)

        store.update { it.copy(modeInjections = emptyList()) }

        assertEquals(emptyList<Any>(), reopened().modeInjections)
    }

    @Test
    fun `settings are normalized as soon as they are updated`() = runBlocking {
        val store = open().store

        store.update {
            it.copy(providers = emptyList(), favoriteModels = listOf(Uuid.random()), searchServiceSelected = 5)
        }

        val settings = store.settingsFlow.value
        assertEquals(DEFAULT_PROVIDERS.map { it.id }, settings.providers.map { it.id })
        assertEquals(emptyList<Uuid>(), settings.favoriteModels)
        assertEquals(0, settings.searchServiceSelected)
    }

    @Test
    fun `change is still written when its caller is cancelled`() = runBlocking {
        val opened = open()
        val store = opened.store
        store.awaitLoaded()
        val gate = CompletableDeferred<Unit>()
        opened.disk.writeGate = gate

        // 页面关闭时 viewModelScope 里还没写完的修改
        val update = launch(start = CoroutineStart.UNDISPATCHED) { store.update { it.copy(titlePrompt = "kept") } }
        update.cancel()
        gate.complete(Unit)
        update.join()

        assertEquals("kept", reopened().titlePrompt)
    }
}

private class OpenedStore(file: File, loadGate: CompletableDeferred<Unit>?) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val disk = GatedDataStore(PreferenceDataStoreFactory.create(scope = scope) { file }, loadGate)
    val store = SettingsStore(disk, scope)

    suspend fun close() = scope.coroutineContext.job.cancelAndJoin()
}

// 可以卡住或拖慢读写的磁盘，用来确定地制造「内存已经改了、盘还没写完」的时刻
private class GatedDataStore(
    private val delegate: DataStore<Preferences>,
    private val loadGate: CompletableDeferred<Unit>?,
) : DataStore<Preferences> {
    val writes = AtomicInteger()

    @Volatile
    var writeGate: CompletableDeferred<Unit>? = null

    @Volatile
    var writeDelayMillis = 0L

    override val data: Flow<Preferences> = flow {
        loadGate?.await()
        emitAll(delegate.data)
    }

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        writes.incrementAndGet()
        writeGate?.await()
        delay(writeDelayMillis)
        return delegate.updateData(transform)
    }
}

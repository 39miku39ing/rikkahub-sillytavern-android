package me.rerere.rikkahub.ui.pages.memory

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.rerere.rikkahub.data.db.dao.MemoryDAO
import me.rerere.rikkahub.data.db.entity.MemoryFileEntity
import me.rerere.rikkahub.data.repository.FakeMemoryDAO
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.data.repository.MemoryWriteResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MemoryDraftSaveTest {
    private val id = "assistant"
    private val path = "/profile.md"
    private val storage = FakeMemoryDAO()
    private val releaseWrite = CompletableDeferred<Unit>()
    private val repository = MemoryRepository(object : MemoryDAO by storage {
        override suspend fun upsertFile(file: MemoryFileEntity) {
            releaseWrite.await()
            storage.upsertFile(file)
        }
    })

    private fun withEditor(target: String?, block: suspend TestScope.(MemoryFileVM) -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm = MemoryFileVM(id, target, repository)
        try {
            block(vm)
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun blockedCreateKeepsItsSnapshotAndAcceptsNextEditOnSamePath() = withEditor(null) { vm ->
        val first = MemoryFileDraft(path = "profile.md", body = "first")
        val later = first.copy(path = path, body = "second", aliasInput = "pending")
        vm.saveDraft(first, first.body, null)
        runCurrent()
        vm.saveDraft(later, later.body, null)
        val pending = requireNotNull(vm.draftSave.value)
        assertEquals(first, pending.draft)
        assertNull(pending.result)
        assertFalse(vm.consumeSave(pending))
        releaseWrite.complete(Unit)
        runCurrent()
        val completed = requireNotNull(vm.draftSave.value)
        assertEquals(first, completed.draft)
        val saved = requireNotNull((completed.result as MemoryWriteResult.Success).file)
        assertEquals("first", saved.content)
        assertTrue(vm.consumeSave(completed))
        assertFalse(vm.consumeSave(completed))
        vm.saveDraft(later, later.body, saved)
        runCurrent()
        assertEquals("second", repository.getFile(id, path)?.content)
    }

    @Test
    fun changedCreatePathCannotOverwriteAnotherFileEvenWithIdenticalVersion() = withEditor(null) { vm ->
        releaseWrite.complete(Unit)
        val saved = (repository.writeFile(id, path, "same") as MemoryWriteResult.Success).file
        val other = "/other.md"
        repository.writeFile(id, other, "same")
        vm.saveDraft(MemoryFileDraft(path = other, body = "later"), "later", saved)
        runCurrent()
        assertTrue(vm.draftSave.value?.result is MemoryWriteResult.Conflict)
        assertEquals("same", repository.getFile(id, other)?.content)
    }

    @Test
    fun laterEditsUseOwnSaveVersionEvenIfRepositoryRefreshes() = withEditor(path) { vm ->
        releaseWrite.complete(Unit)
        val original = (repository.writeFile(id, path, "old") as MemoryWriteResult.Success).file
        vm.saveDraft(MemoryFileDraft(body = "first"), "first", original)
        runCurrent()
        val completed = requireNotNull(vm.draftSave.value)
        val saved = (completed.result as MemoryWriteResult.Success).file
        vm.consumeSave(completed)
        repository.writeFile(id, path, "external")
        runCurrent()
        vm.saveDraft(MemoryFileDraft(body = "later"), "later", saved)
        runCurrent()
        assertTrue(vm.draftSave.value?.result is MemoryWriteResult.Conflict)
        assertEquals("external", repository.getFile(id, path)?.content)
    }
}

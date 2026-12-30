package me.rerere.rikkahub.service

import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import me.rerere.mediagen.model.MediaGenerationOutput
import me.rerere.mediagen.model.MediaGenerationStatus
import me.rerere.mediagen.model.MediaGenerationTask
import me.rerere.mediagen.model.MediaKind
import me.rerere.rikkahub.data.model.MediaCreationOutput
import me.rerere.rikkahub.data.model.MediaCreationRecord
import me.rerere.rikkahub.data.model.MediaCreationStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import kotlin.uuid.Uuid

class MediaCreationProgressTest {
    @get:Rule
    val files = TemporaryFolder()

    private val record = MediaCreationRecord(
        sessionId = Uuid.random(),
        providerId = Uuid.random(),
        providerName = "provider",
        modelId = "model",
        kind = MediaKind.IMAGE,
        prompt = "cat",
    )
    private val batch = MediaGenerationTask(
        id = "local",
        provider = "openai",
        hasRemoteId = false,
        status = MediaGenerationStatus.SUCCEEDED,
        outputs = List(3) { MediaGenerationOutput(url = "https://cdn.example/$it.png", mimeType = "image/png") },
    )

    @Test
    fun middleDownloadFailureKeepsBothNeighboursAndRetryOnlyFetchesMissingFile() = runBlocking {
        var latest = record.withMediaTask(batch)
        assertNull(latest.taskId)
        val downloads = mutableListOf<Int>()
        suspend fun download(fail: Boolean) {
            saveMediaOutputs(latest.pendingOutputs, save = { index, source ->
                downloads += index
                if (index == 1 && fail) {
                    assertEquals(listOf(0), latest.outputs.map { it.sourceIndex })
                    throw IOException("exhausted retries")
                }
                val file = files.newFile("out_$index.png").apply { writeText(checkNotNull(source.url)) }
                MediaCreationOutput(file.name, source.mimeType)
            }) { index, output -> latest = latest.withSavedOutput(index, output) }
        }
        assertTrue(runCatching { download(fail = true) }.exceptionOrNull() is IOException)
        latest = latest.copy(status = MediaCreationStatus.FAILED).forRetry()
        assertEquals(MediaCreationStatus.DOWNLOADING, latest.status)
        assertEquals(listOf(0, 2), latest.outputs.map { it.sourceIndex })
        assertEquals(setOf(1), latest.pendingOutputs.keys)
        download(fail = false)
        assertEquals(listOf(0, 1, 2, 1), downloads)
        assertEquals(MediaCreationStatus.SUCCEEDED, latest.status)
        assertEquals(batch.outputs.map { it.url }, latest.outputs.map { files.root.resolve(it.path).readText() })
        assertTrue(latest.pendingOutputs.isEmpty())
    }

    @Test
    fun cancellingAfterFileWriteStillRegistersItAndStopsBeforeNextDownload() = runBlocking {
        var latest = record.withMediaTask(batch)
        val job = launch {
            saveMediaOutputs(latest.pendingOutputs, save = { index, source ->
                currentCoroutineContext().cancel()
                MediaCreationOutput("$index.png", source.mimeType)
            }) { index, output ->
                yield()
                latest = latest.withSavedOutput(index, output)
            }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(listOf(0), latest.outputs.map { it.sourceIndex })
        assertEquals(setOf(1, 2), latest.pendingOutputs.keys)
    }

    @Test
    fun cancelledTaskResumesByIdAndRefreshesOnlyMissingUrls() {
        val remote = batch.copy(id = "paid", hasRemoteId = true)
        val submitted = record.withMediaTask(remote.copy(status = MediaGenerationStatus.QUEUED, outputs = emptyList()))
        val retry = submitted.copy(status = MediaCreationStatus.CANCELLED).forRetry()
        assertEquals("paid", retry.taskId)
        assertEquals(MediaCreationStatus.RUNNING, retry.status)
        val partial = retry.withMediaTask(remote).withSavedOutput(0, MediaCreationOutput("out_0.png", "image/png"))
        val refreshed = remote.copy(outputs = remote.outputs.map { it.copy(url = "${it.url}?new") })
        val resumed = partial.copy(status = MediaCreationStatus.FAILED).forRetry()
        assertEquals(MediaCreationStatus.RUNNING, resumed.status)
        assertEquals(refreshed.outputs.drop(1), resumed.withMediaTask(refreshed).pendingOutputs.values.toList())
        assertEquals("paid", record.withMediaTask(remote).taskId)
    }

    @Test
    fun completedChildStaysRegisteredWhenSiblingFinishesLaterOrFails() {
        val running = batch.copy(
            id = "batch",
            hasRemoteId = true,
            batchTaskIds = listOf("a", "b"),
            status = MediaGenerationStatus.RUNNING,
            outputs = listOf(batch.outputs[1].copy(batchOutputIndex = 65536)),
        )
        val saved = record.withMediaTask(running)
            .withSavedOutput(65536, MediaCreationOutput("b.png", "image/png"), running)
        assertEquals(MediaCreationStatus.RUNNING, saved.status)
        val partial = saved.withMediaTask(running.copy(status = MediaGenerationStatus.FAILED))
        assertEquals(MediaCreationStatus.FAILED, partial.status)
        assertTrue(partial.canResume)
        val completed = running.copy(
            status = MediaGenerationStatus.SUCCEEDED,
            outputs = listOf(batch.outputs[0].copy(batchOutputIndex = 0)) + running.outputs,
        )
        val retry = partial.forRetry().withMediaTask(completed)
        assertEquals(setOf(0), retry.pendingOutputs.keys)
        val done = retry.withSavedOutput(0, MediaCreationOutput("a.png", "image/png"), completed)
        assertEquals(listOf("a.png", "b.png"), done.outputs.map { it.path })
        assertEquals(MediaCreationStatus.SUCCEEDED, done.status)
    }

    @Test
    fun htmlOrJsonErrorPageCannotRemoveDownloadSource() = runBlocking {
        var latest = record.withMediaTask(batch.copy(outputs = batch.outputs.take(1)))
        val file = files.newFile("out_0.png")
        for (text in listOf("<html><body><svg/></body></html>", "\uFEFF <!DOCTYPE html>Expired", "{\"error\":true}")) {
            file.writeText(text)
            val failure = runCatching {
                saveMediaOutputs(latest.pendingOutputs, save = { _, source ->
                    if (!file.isMediaOutput(video = false) { false }) throw IOException("invalid response")
                    MediaCreationOutput(file.name, source.mimeType)
                }) { index, output -> latest = latest.withSavedOutput(index, output) }
            }.exceptionOrNull()
            assertTrue(failure is IOException)
            assertFalse(file.isMediaOutput(video = true) { false })
            assertTrue(latest.canResume)
            assertTrue(latest.outputs.isEmpty())
        }
    }

    @Test
    fun svgAndContainersRemainUsableWithoutPlatformDimensions() {
        val file = files.newFile("out.part")
        file.writeText("\uFEFF<?xml version=\"1.0\"?>\n<!-- generated -->\n<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>")
        assertTrue(file.isMediaOutput(video = false) { false })
        assertFalse(file.isMediaOutput(video = true) { false })
        file.writeBytes(byteArrayOf(0, 0, 0, 16) + "ftypisom0000".encodeToByteArray())
        assertFalse(file.isMediaOutput(video = true) { false })
        file.appendBytes(byteArrayOf(0, 0, 0, 12) + "mdat1234".encodeToByteArray())
        assertTrue(file.isMediaOutput(video = true) { false })
        assertFalse(file.isMediaOutput(video = false) { false })
        file.writeBytes(byteArrayOf(0, 0, 0, 16) + "ftypavif0000".encodeToByteArray())
        file.appendBytes(byteArrayOf(0, 0, 0, 12) + "mdat1234".encodeToByteArray())
        assertTrue(file.isMediaOutput(video = false) { false })
    }

    @Test
    fun retryWithoutSourceCannotResubmit() {
        val failed = record.copy(status = MediaCreationStatus.FAILED, outputs = listOf(MediaCreationOutput("a.png", "image/png")))
        assertFalse(failed.canResume)
        assertEquals(failed, failed.forRetry())
    }
}

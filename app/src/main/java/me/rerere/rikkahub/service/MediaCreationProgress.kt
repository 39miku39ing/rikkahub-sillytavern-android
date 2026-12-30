package me.rerere.rikkahub.service

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.rerere.mediagen.model.MediaGenerationOutput
import me.rerere.mediagen.model.MediaGenerationStatus
import me.rerere.mediagen.model.MediaGenerationTask
import me.rerere.rikkahub.data.model.MediaCreationOutput
import me.rerere.rikkahub.data.model.MediaCreationRecord
import me.rerere.rikkahub.data.model.MediaCreationStatus

internal fun MediaCreationRecord.forRetry(): MediaCreationRecord {
    if (!canResume || status.isActive || status == MediaCreationStatus.SUCCEEDED) return this
    return copy(
        status = if (taskId != null) MediaCreationStatus.RUNNING else MediaCreationStatus.DOWNLOADING,
        error = null,
    )
}

internal fun MediaGenerationStatus.toCreationStatus(current: MediaCreationStatus): MediaCreationStatus = when (this) {
    MediaGenerationStatus.QUEUED -> MediaCreationStatus.QUEUED
    MediaGenerationStatus.RUNNING -> MediaCreationStatus.RUNNING
    // 认不出的状态当作还在进行，保持界面上原来的显示
    else -> current.takeIf { it == MediaCreationStatus.QUEUED } ?: MediaCreationStatus.RUNNING
}

internal fun MediaCreationRecord.withMediaTask(task: MediaGenerationTask): MediaCreationRecord {
    val taskId = this.taskId ?: task.id.takeIf { task.hasRemoteId && it.isNotBlank() }
    if (task.outputs.isEmpty() || (task.status != MediaGenerationStatus.SUCCEEDED && task.batchTaskIds.isEmpty())) {
        return copy(taskId = taskId, status = task.status.toCreationStatus(status))
    }
    // 查询可能刷新签名地址，不能用新地址判断某一项是否已下载，也不能遗失旧响应中尚未下载的项。
    val pending = pendingOutputs.toMutableMap()
    task.outputs.forEachIndexed { index, output -> pending[output.batchOutputIndex ?: index] = output }
    outputs.forEach { it.sourceIndex?.let(pending::remove) }
    return copy(taskId = taskId, pendingOutputs = pending).withDownloadStatus(task)
}

internal fun MediaCreationRecord.withSavedOutput(
    index: Int,
    output: MediaCreationOutput,
    task: MediaGenerationTask? = null,
): MediaCreationRecord {
    if (index !in pendingOutputs) return this
    val pending = pendingOutputs - index
    return copy(
        outputs = (outputs + output.copy(sourceIndex = index)).sortedBy { it.sourceIndex },
        pendingOutputs = pending,
    ).withDownloadStatus(task)
}

// 已返回的文件全部落盘，也可能还有其他子任务在执行或已失败。
private fun MediaCreationRecord.withDownloadStatus(task: MediaGenerationTask?): MediaCreationRecord {
    val status = when {
        pendingOutputs.isNotEmpty() -> MediaCreationStatus.DOWNLOADING
        task == null || task.status == MediaGenerationStatus.SUCCEEDED -> MediaCreationStatus.SUCCEEDED
        !task.isTerminal -> MediaCreationStatus.RUNNING
        else -> MediaCreationStatus.FAILED
    }
    return copy(status = status, error = task?.error?.message.takeIf { status == MediaCreationStatus.FAILED })
}

/** 一项失败不影响后续项。文件写入完成后，先登记它再响应取消，最后将首个错误交给任务处理。 */
internal suspend fun saveMediaOutputs(
    sources: Map<Int, MediaGenerationOutput>,
    save: suspend (Int, MediaGenerationOutput) -> MediaCreationOutput,
    commit: suspend (Int, MediaCreationOutput) -> Unit,
) {
    var failure: Exception? = null
    for ((index, source) in sources) {
        currentCoroutineContext().ensureActive()
        val output = try {
            save(index, source)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (failure == null) failure = e
            continue
        }
        withContext(NonCancellable) { commit(index, output) }
    }
    failure?.let { throw it }
}

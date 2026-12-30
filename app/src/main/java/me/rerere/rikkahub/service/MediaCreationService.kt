package me.rerere.rikkahub.service

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.common.http.await
import me.rerere.mediagen.model.MediaGenerationModel
import me.rerere.mediagen.model.MediaGenerationOutput
import me.rerere.mediagen.model.MediaGenerationStatus
import me.rerere.mediagen.model.MediaGenerationTask
import me.rerere.mediagen.model.MediaKind
import me.rerere.mediagen.provider.MediaGenerationManager
import me.rerere.mediagen.provider.MediaGenerationProviderSetting
import me.rerere.mediagen.provider.capabilities
import me.rerere.mediagen.provider.providers.MediaGenerationApiException
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.MEDIA_CREATION_NOTIFICATION_CHANNEL_ID
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.files.MediaCreationFiles
import me.rerere.rikkahub.data.remote.RemoteFileStore
import me.rerere.rikkahub.data.model.MediaCreationAsset
import me.rerere.rikkahub.data.model.MediaCreationOutput
import me.rerere.rikkahub.data.model.MediaCreationParams
import me.rerere.rikkahub.data.model.MediaCreationRecord
import me.rerere.rikkahub.data.model.MediaCreationStatus
import me.rerere.rikkahub.data.model.buildMediaGenerationRequest
import me.rerere.rikkahub.data.model.deriveMediaCreationTitle
import me.rerere.rikkahub.data.model.supportedBy
import me.rerere.rikkahub.data.repository.MediaCreationRepository
import me.rerere.rikkahub.utils.sendNotification
import okhttp3.Headers.Companion.toHeaders
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlin.uuid.Uuid

private const val TAG = "MediaCreationService"

/**
 * 一次提交的内容。[assets] 可以指向任何已有的本地文件（草稿里的素材、别的记录的输入或输出），
 * 提交时会复制一份到新记录自己的目录下。
 *
 * [nodeId] 非空时新记录成为时间线上那一项的新版本，否则另起一项。
 */
data class MediaCreationSubmission(
    val sessionId: Uuid,
    val nodeId: Uuid? = null,
    val provider: MediaGenerationProviderSetting,
    val model: MediaGenerationModel,
    val prompt: String,
    val params: MediaCreationParams,
    val assets: List<MediaCreationAsset>,
)

/**
 * 媒体创作的生成任务。每条记录一个协程，互不阻塞；任务挂在应用级作用域上，离开页面后继续运行，
 * 并由 [MediaCreationForegroundService] 把进程留在前台。
 *
 * 一条记录的流程：上传素材（只有要求公网地址的接口需要）→ 提交 → 轮询到终态 → 把结果下载到本地。
 * 进度全部写进数据库，界面只需要观察记录。
 */
class MediaCreationService(
    private val context: Application,
    private val appScope: AppScope,
    private val settingsStore: SettingsStore,
    private val repository: MediaCreationRepository,
    private val manager: MediaGenerationManager,
    private val remoteFileStore: RemoteFileStore,
    private val okHttpClient: OkHttpClient,
) {
    private val jobs = ConcurrentHashMap<Uuid, Job>()

    /**
     * 新建一条记录并开始生成。提交过程放在应用级作用域里，调用方中途被取消也不会留下半条记录。
     */
    suspend fun submit(submission: MediaCreationSubmission): MediaCreationRecord = inAppScope {
        val capabilities = submission.provider.capabilities(submission.model.kind)
            ?: error(context.getString(R.string.media_creation_error_kind_unsupported, submission.provider.name))
        val recordId = Uuid.random()
        val assets = submission.assets.supportedBy(capabilities)
        val record = MediaCreationRecord(
            id = recordId,
            sessionId = submission.sessionId,
            nodeId = submission.nodeId ?: Uuid.random(),
            providerId = submission.provider.id,
            providerName = submission.provider.name,
            modelId = submission.model.modelId,
            kind = submission.model.kind,
            prompt = submission.prompt.trim(),
            params = submission.params.supportedBy(capabilities),
            inputs = copyInputs(submission.sessionId, recordId, assets),
        )
        // 先登记任务再写入记录：恢复逻辑把「进行中但没有任务」的记录当作被中断，不能让它看到这个空档
        val job = register(record.id, record.sessionId)
            ?: error(context.getString(R.string.media_creation_error_task_exists))
        try {
            repository.insertRecord(record)
            repository.updateSession(record.sessionId) { session ->
                session.copy(
                    title = session.title.ifBlank { deriveMediaCreationTitle(record.prompt) },
                    updateAt = Instant.now(),
                )
            }
        } catch (e: Throwable) {
            jobs.remove(record.id, job)
            job.cancel()
            withContext(Dispatchers.IO) { repository.recordDir(record.sessionId, record.id).deleteRecursively() }
            throw e
        }
        job.start()
        record
    }

    /**
     * 只恢复已有任务或下载。需要重新提交时由用户确认计费后另建版本，原记录及文件不变。
     */
    suspend fun retry(recordId: Uuid) = inAppScope {
        val sessionId = repository.getRecord(recordId)?.sessionId ?: return@inAppScope
        // 和 submit 一样先登记任务，再把记录改成进行中
        val job = register(recordId, sessionId) ?: return@inAppScope
        var started = false
        try {
            val record = repository.updateRecord(recordId) { it.forRetry() }
            if (record != null && record.canResume && record.status.isActive) {
                job.start()
                started = true
            }
        } finally {
            if (!started) {
                jobs.remove(recordId, job)
                job.cancel()
            }
        }
    }

    /**
     * 停止等待一条记录。已经提交给服务端的任务无法撤回，[MediaCreationRecord.taskId] 会保留，之后可以重试接着查询。
     */
    suspend fun cancel(recordId: Uuid) = inAppScope {
        jobs[recordId]?.cancelAndJoin()
        repository.updateRecord(recordId) { record ->
            if (record.status.isActive) record.copy(status = MediaCreationStatus.CANCELLED) else record
        }
    }

    suspend fun deleteRecord(recordId: Uuid) = inAppScope {
        jobs[recordId]?.cancelAndJoin()
        repository.getRecord(recordId)?.let { repository.deleteRecord(it) }
    }

    /** 删除时间线上的若干项，连同它们的所有版本，返回删掉的记录。 */
    suspend fun deleteNodes(sessionId: Uuid, nodeIds: Collection<Uuid>): List<Uuid> = inAppScope {
        nodeIds.flatMap { nodeId ->
            val versions = repository.getVersionIds(nodeId)
            versions.forEach { jobs[it]?.cancelAndJoin() }
            repository.deleteNode(sessionId, nodeId)
            versions
        }
    }

    suspend fun deleteSession(sessionId: Uuid) = inAppScope {
        repository.getRecordsOfSession(sessionId).forEach { jobs[it.id]?.cancelAndJoin() }
        repository.deleteSession(sessionId)
    }

    /**
     * 进程启动后只恢复查询和下载。没有来源时无法断定提交是否已计费，不自动重发。
     */
    fun resumePending() {
        appScope.launch {
            runCatching {
                repository.getActiveRecords().forEach { record ->
                    if (jobs.containsKey(record.id)) return@forEach
                    // 只有内联数据时也检查一次本地文件：进程可能刚完成原子改名就退出了。
                    if (record.taskId != null || record.pendingOutputs.isNotEmpty()) {
                        register(record.id, record.sessionId)?.start()
                    } else {
                        repository.updateRecord(record.id) {
                            if (!it.status.isActive || it.taskId != null || it.pendingOutputs.isNotEmpty()) {
                                return@updateRecord it
                            }
                            it.copy(
                                status = MediaCreationStatus.FAILED,
                                error = context.getString(R.string.media_creation_error_interrupted),
                            )
                        }
                    }
                }
            }.onFailure {
                Log.e(TAG, "resumePending failed", it)
            }
        }
    }

    // 记录已有任务在跑时返回 null
    private fun register(recordId: Uuid, sessionId: Uuid): Job? {
        val job = appScope.launch(start = CoroutineStart.LAZY) {
            val foreground = MediaCreationForegroundService.acquire(context, recordId, sessionId)
            try {
                run(recordId)
            } finally {
                if (foreground) MediaCreationForegroundService.release(context, recordId)
            }
        }
        if (jobs.putIfAbsent(recordId, job) != null) {
            job.cancel()
            return null
        }
        // LAZY 任务在进入协程体之前被取消时不会执行 finally。
        job.invokeOnCompletion { jobs.remove(recordId, job) }
        return job
    }

    private suspend fun run(recordId: Uuid) {
        try {
            generate(recordId)
        } catch (e: Throwable) {
            // 被取消时记录的状态由取消方负责
            currentCoroutineContext().ensureActive()
            Log.e(TAG, "Generation $recordId failed", e)
            repository.updateRecord(recordId) {
                it.copy(status = MediaCreationStatus.FAILED, error = e.toDisplayMessage())
            }
        }
        repository.getRecord(recordId)?.let(::notifyFinished)
    }

    private suspend fun generate(recordId: Uuid) {
        val record = repository.getRecord(recordId)?.takeIf { it.status.isActive } ?: return
        val setting = settingsStore.awaitLoaded()
            .mediaGenerationProviders.find { it.id == record.providerId }
            ?: error(context.getString(R.string.media_creation_error_provider_deleted, record.providerName))
        val model = MediaGenerationModel(modelId = record.modelId, kind = record.kind)

        val task = if (record.taskId != null) {
            val queried = try {
                awaitTask(setting, model, record.id, record.taskId, since = record.updateAt)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                // 多任务中可能仍有未返回结果的子任务，不能仅凭缓存中的地址判定整批成功。
                if (record.pendingOutputs.isEmpty() || record.pendingOutputs.values.any { it.batchOutputIndex != null }) {
                    throw e
                }
                // 查询接口可能已经删除任务，而上次取得的 CDN 地址仍然有效。
                return downloadOutputs(setting, record, record.pendingOutputs)
            }
            if (queried.batchTaskIds.isEmpty() && queried.outputs.isEmpty() && record.pendingOutputs.isNotEmpty()) {
                return downloadOutputs(setting, record, record.pendingOutputs)
            }
            queried
        } else if (record.pendingOutputs.isNotEmpty()) {
            return downloadOutputs(setting, record, record.pendingOutputs)
        } else {
            check(record.status == MediaCreationStatus.PREPARING) {
                context.getString(R.string.media_creation_error_interrupted)
            }
            val created = create(setting, model, record)
            when {
                created.status == MediaGenerationStatus.SUCCEEDED && created.outputs.isNotEmpty() -> {
                    // 回调已保存内联结果，只下载剩下的项。
                    val latest = repository.getRecord(recordId) ?: return
                    return downloadOutputs(setting, latest, latest.pendingOutputs)
                }
                created.isTerminal && (created.status != MediaGenerationStatus.SUCCEEDED || !created.hasRemoteId) -> created
                else -> {
                    if (!created.isTerminal) delay(POLL_INTERVAL)
                    awaitTask(setting, model, record.id, created.id, since = Instant.now())
                }
            }
        }

        if (task.status != MediaGenerationStatus.SUCCEEDED && (task.batchTaskIds.isEmpty() || task.outputs.isEmpty())) {
            repository.updateRecord(record.id) {
                it.copy(
                    status = MediaCreationStatus.FAILED,
                    taskId = it.taskId.takeIf { task.batchTaskIds.isNotEmpty() },
                    error = task.failureMessage(context),
                )
            }
            return
        }

        check(task.outputs.isNotEmpty()) { context.getString(R.string.media_creation_error_no_output) }
        saveTaskOutputs(setting, recordId, task)
    }

    private suspend fun saveTaskOutputs(
        setting: MediaGenerationProviderSetting,
        recordId: Uuid,
        task: MediaGenerationTask,
    ) {
        val latest = repository.updateRecord(recordId) { it.withMediaTask(task) } ?: return
        if (latest.pendingOutputs.isNotEmpty()) downloadOutputs(setting, latest, latest.pendingOutputs, task)
    }

    private suspend fun create(
        setting: MediaGenerationProviderSetting,
        model: MediaGenerationModel,
        record: MediaCreationRecord,
    ): MediaGenerationTask {
        val capabilities = setting.capabilities(record.kind)
            ?: error(context.getString(R.string.media_creation_error_kind_unsupported, setting.name))
        val inputUrls = if (capabilities.requiresRemoteInputs && record.inputs.isNotEmpty()) {
            check(remoteFileStore.isConfigured) { context.getString(R.string.media_creation_error_upload_required) }
            repository.updateRecord(record.id) { it.copy(status = MediaCreationStatus.PREPARING) }
            record.inputs.map { remoteFileStore.upload(repository.resolve(it.path)).getOrThrow().url }
        } else {
            record.inputs.map { repository.resolve(it.path).absolutePath }
        }
        repository.updateRecord(record.id) { it.copy(status = MediaCreationStatus.RUNNING) }
        val request = buildMediaGenerationRequest(record.prompt, record.params, record.inputs, inputUrls, capabilities)
        return manager.create(setting, model, request) persist@{ created ->
            // 在供应商的调度器上完成持久化。同步结果的内联字节无法重查，必须在这里落盘；网络下载仍可取消。
            val latest = repository.updateRecord(record.id) { it.withMediaTask(created) } ?: return@persist
            val inline = latest.pendingOutputs.filterValues { it.data?.isNotEmpty() == true }
            if (inline.isNotEmpty()) downloadOutputs(setting, latest, inline)
        }.getOrElse {
            currentCoroutineContext().ensureActive()
            throw it
        }
    }

    /**
     * 轮询到终态。网络抖动和服务端的临时错误不代表任务失败，退避后继续查询；
     * 接口明确拒绝（4xx）、连续失败太多次或等待超时才放弃，此时记录仍保留任务 ID，可以重试。
     *
     * 时限从 [since] 算起。接着查询已有任务时传记录最后一次变化的时间，而不是现在：
     * 否则进程每重启一次时限就续一次，一个始终不结束的任务会被永远查下去。
     */
    private suspend fun awaitTask(
        setting: MediaGenerationProviderSetting,
        model: MediaGenerationModel,
        recordId: Uuid,
        taskId: String,
        since: Instant,
    ): MediaGenerationTask {
        val deadline = since + MAX_WAIT.toJavaDuration()
        var failures = 0
        while (true) {
            val result = manager.query(setting, model, taskId)
            currentCoroutineContext().ensureActive()
            result.onSuccess { task ->
                failures = 0
                if (task.isTerminal) return task
                if (task.batchTaskIds.isNotEmpty() && task.outputs.isNotEmpty()) {
                    saveTaskOutputs(setting, recordId, task)
                } else {
                    repository.updateRecord(recordId) { it.copy(status = task.status.toCreationStatus(it.status)) }
                }
            }.onFailure { error ->
                failures++
                Log.w(TAG, "Query $taskId failed ($failures)", error)
                if (!error.isRetryable() || failures >= MAX_QUERY_FAILURES) throw error
            }
            check(Instant.now() < deadline) { context.getString(R.string.media_creation_error_timeout) }
            delay(pollDelay(failures))
        }
    }

    private suspend fun copyInputs(
        sessionId: Uuid,
        recordId: Uuid,
        assets: List<MediaCreationAsset>,
    ): List<MediaCreationAsset> = withContext(Dispatchers.IO) {
        if (assets.isEmpty()) return@withContext emptyList()
        val dir = repository.recordDir(sessionId, recordId)
        try {
            dir.mkdirs()
            assets.mapIndexed { index, asset ->
                val source = repository.resolve(asset.path)
                check(source.isFile) { context.getString(R.string.media_creation_error_asset_missing) }
                val target = File(dir, "in_$index.${source.extension.ifEmpty { "bin" }}")
                source.copyTo(target, overwrite = true)
                asset.copy(path = repository.relativePath(target))
            }
        } catch (e: Throwable) {
            dir.deleteRecursively()
            throw e
        }
    }

    private suspend fun downloadOutputs(
        setting: MediaGenerationProviderSetting,
        record: MediaCreationRecord,
        outputs: Map<Int, MediaGenerationOutput>,
        task: MediaGenerationTask? = null,
    ) = withContext(Dispatchers.IO) {
        if (outputs.isEmpty()) return@withContext
        val dir = repository.recordDir(record.sessionId, record.id).apply { mkdirs() }
        saveMediaOutputs(outputs, save = { index, output ->
            val isVideo = output.mimeType.startsWith("video/")
            val file = File(dir, "$OUTPUT_PREFIX$index.${output.fileExtension()}")
            val data = output.data
            val url = output.url
            // 进程可能在原子改名后、登记前退出。已完成的文件直接复用，不清空别的项。
            when {
                file.isValidOutput(isVideo) -> Unit
                data != null && data.isNotEmpty() -> {
                    val partial = File(dir, file.name + MediaCreationFiles.PARTIAL_SUFFIX)
                    try {
                        partial.writeBytes(data)
                        check(partial.isValidOutput(isVideo)) { context.getString(R.string.media_creation_invalid_output) }
                        check(partial.renameTo(file)) { context.getString(R.string.media_creation_error_save_failed) }
                    } finally {
                        partial.delete()
                    }
                }
                url != null -> {
                    download(setting, url, file, isVideo)
                    Log.i(TAG, "Downloaded output $index: ${file.length()} bytes -> ${file.name}")
                }
                else -> error(context.getString(R.string.media_creation_error_no_output))
            }

            if (isVideo) {
                val poster = File(dir, "$OUTPUT_PREFIX${index}_poster.jpg")
                    .takeIf { MediaCreationFiles.extractFrame(file, it, last = false) }
                // 尾帧只是「续写」时的捷径，下载不到就等用的时候再从视频里抽
                val lastFrame = output.lastFrameUrl?.let { lastFrameUrl ->
                    File(dir, "$OUTPUT_PREFIX${index}_last.${lastFrameUrl.urlExtension() ?: "jpg"}")
                        .takeIf { runCatching { download(setting, lastFrameUrl, it, attempts = 1) }.isSuccess }
                }
                val info = MediaCreationFiles.videoInfo(file)
                MediaCreationOutput(
                    path = repository.relativePath(file),
                    mimeType = output.mimeType,
                    width = info?.width,
                    height = info?.height,
                    durationSeconds = output.durationSeconds ?: info?.durationSeconds,
                    posterPath = poster?.let(repository::relativePath),
                    lastFramePath = lastFrame?.let(repository::relativePath),
                )
            } else {
                val info = MediaCreationFiles.imageInfo(file)
                MediaCreationOutput(
                    path = repository.relativePath(file),
                    mimeType = output.mimeType,
                    width = info?.width,
                    height = info?.height,
                )
            }
        }) { index, output ->
            repository.updateRecord(record.id) { it.withSavedOutput(index, output, task) }
        }
    }

    private fun File.isValidOutput(video: Boolean): Boolean = isMediaOutput(video) {
        if (video) MediaCreationFiles.videoInfo(this) != null else MediaCreationFiles.imageInfo(this) != null
    }

    private suspend fun download(
        setting: MediaGenerationProviderSetting,
        url: String,
        target: File,
        video: Boolean = false,
        attempts: Int = DOWNLOAD_ATTEMPTS,
    ) {
        // 个别厂商的结果地址没有签名，要带着密钥去取
        val request = Request.Builder().url(url).headers(setting.downloadHeaders(url).toHeaders()).build()
        var attempt = 0
        while (true) {
            attempt++
            try {
                downloadOnce(request, target, video)
                return
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (attempt >= attempts) throw e
                Log.w(TAG, "Download failed ($attempt/$attempts)", e)
                delay(POLL_INTERVAL)
            }
        }
    }

    private suspend fun downloadOnce(request: Request, target: File, video: Boolean) {
        val partial = File(target.parentFile, target.name + MediaCreationFiles.PARTIAL_SUFFIX)
        val call = okHttpClient.newCall(request)
        try {
            coroutineScope {
                // 断流时线程卡在 read() 里，走不到 ensureActive()：取消时关掉连接，让 read() 立刻抛出来
                val canceller = launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        call.cancel()
                    }
                }
                call.await().use { response ->
                    check(response.isSuccessful) {
                        context.getString(R.string.media_creation_error_download_failed, response.code)
                    }
                    response.body.byteStream().use { input ->
                        partial.outputStream().use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                            }
                        }
                    }
                }
                canceller.cancel()
            }
            check(partial.isValidOutput(video)) { context.getString(R.string.media_creation_invalid_output) }
            check(partial.renameTo(target)) { context.getString(R.string.media_creation_error_save_failed) }
        } finally {
            partial.delete()
        }
    }

    private fun notifyFinished(record: MediaCreationRecord) {
        if (record.status != MediaCreationStatus.SUCCEEDED && record.status != MediaCreationStatus.FAILED) return
        // 应用在前台时时间线上已经能看到结果
        if (ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        val isVideo = record.kind == MediaKind.VIDEO
        val succeeded = record.status == MediaCreationStatus.SUCCEEDED
        val titleRes = when {
            isVideo && succeeded -> R.string.media_creation_notification_video_succeeded
            isVideo -> R.string.media_creation_notification_video_failed
            succeeded -> R.string.media_creation_notification_image_succeeded
            else -> R.string.media_creation_notification_image_failed
        }
        context.sendNotification(
            channelId = MEDIA_CREATION_NOTIFICATION_CHANNEL_ID,
            notificationId = record.id.hashCode(),
        ) {
            title = context.getString(titleRes)
            content = record.error?.takeIf { record.status == MediaCreationStatus.FAILED }
                ?: record.prompt.ifBlank { record.modelId }
            autoCancel = true
            useDefaults = true
            category = NotificationCompat.CATEGORY_STATUS
            contentIntent = MediaCreationForegroundService.sessionPendingIntent(context, record.sessionId.toString())
        }
    }

    private suspend fun <T> inAppScope(block: suspend () -> T): T = appScope.async { block() }.await()

    companion object {
        private const val OUTPUT_PREFIX = "out_"
        private const val DOWNLOAD_ATTEMPTS = 3
        private const val MAX_QUERY_FAILURES = 20
        private val POLL_INTERVAL = 5.seconds
        private val MAX_POLL_INTERVAL = 60.seconds
        private val MAX_WAIT = 24.hours

        // 查询成功时按固定间隔轮询，连续失败时逐步放慢
        private fun pollDelay(failures: Int): Duration =
            (POLL_INTERVAL * (1 shl failures.coerceIn(0, 4))).coerceAtMost(MAX_POLL_INTERVAL)
    }
}

private fun MediaGenerationTask.failureMessage(context: Context): String {
    val reason = error?.let { error -> listOfNotNull(error.code, error.message).joinToString("：") }
    return reason?.takeIf(String::isNotBlank) ?: when (status) {
        MediaGenerationStatus.CANCELLED -> context.getString(R.string.media_creation_error_cancelled_remotely)
        MediaGenerationStatus.EXPIRED -> context.getString(R.string.media_creation_error_expired)
        else -> context.getString(R.string.media_creation_status_failed)
    }
}

// 4xx 是接口明确拒绝（密钥错误、任务不存在等），重试没有意义；限流和超时除外
private fun Throwable.isRetryable(): Boolean =
    this !is MediaGenerationApiException || statusCode !in 400..499 || statusCode == 408 || statusCode == 429

private fun Throwable.toDisplayMessage(): String = when (this) {
    is MediaGenerationApiException -> listOfNotNull("HTTP $statusCode", code, message).joinToString(" · ")
    else -> message?.takeIf(String::isNotBlank) ?: javaClass.simpleName
}

private fun MediaGenerationOutput.fileExtension(): String = when (mimeType.lowercase()) {
    "image/png" -> "png"
    "image/jpeg" -> "jpg"
    "image/webp" -> "webp"
    "image/gif" -> "gif"
    "image/svg+xml" -> "svg"
    "video/mp4" -> "mp4"
    "video/webm" -> "webm"
    "video/quicktime" -> "mov"
    else -> url?.urlExtension() ?: if (mimeType.startsWith("video/")) "mp4" else "png"
}

// 结果地址通常带签名参数，扩展名在 path 末尾
private fun String.urlExtension(): String? =
    substringBefore('?').substringAfterLast('/').substringAfterLast('.', "")
        .lowercase()
        .takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) }

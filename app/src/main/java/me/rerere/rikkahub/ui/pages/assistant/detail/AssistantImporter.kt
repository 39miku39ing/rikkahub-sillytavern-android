package me.rerere.rikkahub.ui.pages.assistant.detail

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.composables.icons.lucide.Link2
import com.composables.icons.lucide.Lucide
import me.rerere.ui.toast.ToastType
import me.rerere.ui.toast.ToasterState
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import me.rerere.common.http.jsonObjectOrNull
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.BuildConfig
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.richtext.findFencedHtmlDocument
import me.rerere.rikkahub.ui.components.richtext.splitCardSegments
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.data.model.InjectionPosition
import me.rerere.ai.core.MessageRole
import me.rerere.rikkahub.data.model.TavernCharacterData
import me.rerere.rikkahub.data.model.TavernEmbeddedBook
import me.rerere.rikkahub.data.model.TavernBookEntry
import me.rerere.rikkahub.data.model.TavernAsset
import me.rerere.rikkahub.data.model.SelectiveLogic
import me.rerere.rikkahub.data.model.AssistantRegex
import me.rerere.rikkahub.data.export.SillyTavernRegexImporter
import me.rerere.rikkahub.data.files.FileUtils
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.ui.components.ui.AutoAIIcon
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.utils.ImageUtils
import me.rerere.rikkahub.utils.jsonPrimitiveOrNull
import me.rerere.rikkahub.utils.l10n
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.koin.compose.koinInject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToLong
import kotlin.uuid.Uuid

/**
 * 酒馆导入结果
 */
data class TavernImportResult(
    val assistant: Assistant,
    val newLorebooks: List<Lorebook> = emptyList(),  // 保留字段：当前导入不再产生外置书（内嵌书随卡存储）
)

@Composable
fun AssistantImporter(
    modifier: Modifier = Modifier,
    importScope: CoroutineScope? = null,
    externalLoading: Boolean? = null,
    onLoadingChange: ((Boolean) -> Unit)? = null,
    onImport: suspend (TavernImportResult) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        SillyTavernImporter(
            importScope = importScope,
            externalLoading = externalLoading,
            onLoadingChange = onLoadingChange,
            onImport = onImport,
        )
    }
}

@Composable
private fun SillyTavernImporter(
    importScope: CoroutineScope? = null,
    externalLoading: Boolean? = null,
    onLoadingChange: ((Boolean) -> Unit)? = null,
    onImport: suspend (TavernImportResult) -> Unit
) {
    val context = LocalContext.current.applicationContext
    val filesManager: FilesManager = koinInject()
    val fallbackScope = rememberCoroutineScope()
    val scope = importScope ?: fallbackScope
    val toaster = LocalToaster.current
    var localLoading by remember { mutableStateOf(false) }
    val isLoading = externalLoading ?: localLoading
    val setLoading: (Boolean) -> Unit = { loading ->
        localLoading = loading
        onLoadingChange?.invoke(loading)
    }
    // 复用应用内已配置的 OkHttpClient（含用户设置的代理），显式限定连接/读取/整体超时
    val httpClient: OkHttpClient = koinInject()
    val downloadClient = remember(httpClient) {
        httpClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build()
    }
    // 多个开场白时，合并为同一对话的多条消息（部分卡片把开场白拆成连续多条）
    var mergeGreetings by remember { mutableStateOf(false) }
    // URL 导入对话框
    var showUrlDialog by remember { mutableStateOf(false) }

    val pngPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !isLoading) {
            importFile(context, uri, onImport, filesManager, toaster, scope, mergeGreetings, setLoading)
        }
    }

    val jsonPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !isLoading) {
            importFile(context, uri, onImport, filesManager, toaster, scope, mergeGreetings, setLoading)
        }
    }

    val charxPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !isLoading) {
            importFile(context, uri, onImport, filesManager, toaster, scope, mergeGreetings, setLoading)
        }
    }

    // 春水 AI 的对话导出走同一套 importFile——格式判定放在
    // importFromJson 里（靠 looksLikeConversation
    // 这样 URL 导入和拖文件两条路也能吃到它，不用各写一遍。
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { pngPickerLauncher.launch(arrayOf("image/png", "image/webp", "application/octet-stream")) },
            enabled = !isLoading
        ) {
            AutoAIIcon(name = "tavern", modifier = Modifier.padding(end = 8.dp))
            Text(if (isLoading) stringResource(R.string.assistant_importer_importing)
                 else stringResource(R.string.assistant_importer_import_tavern_png))
        }
        OutlinedButton(
            onClick = { jsonPickerLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
            enabled = !isLoading
        ) {
            AutoAIIcon(name = "tavern", modifier = Modifier.padding(end = 8.dp))
            Text(if (isLoading) stringResource(R.string.assistant_importer_importing)
                 else stringResource(R.string.assistant_importer_import_tavern_json))
        }
        OutlinedButton(
            onClick = {
                charxPickerLauncher.launch(
                    arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*")
                )
            },
            enabled = !isLoading
        ) {
            AutoAIIcon(name = "tavern", modifier = Modifier.padding(end = 8.dp))
            Text(if (isLoading) stringResource(R.string.assistant_importer_importing)
                 else stringResource(R.string.assistant_importer_import_tavern_charx))
        }
        OutlinedButton(
            onClick = { showUrlDialog = true },
            enabled = !isLoading
        ) {
            Icon(
                imageVector = Lucide.Link2,
                contentDescription = null,
                modifier = Modifier.padding(end = 8.dp),
            )
            Text(stringResource(R.string.assistant_importer_import_from_url))
        }
        if (showUrlDialog) {
            UrlImportDialog(
                isLoading = isLoading,
                onDismiss = { showUrlDialog = false },
                onConfirm = { url ->
                    if (!isLoading) {
                        runImport(scope, setLoading, { e ->
                            e.printStackTrace()
                            toaster.show(e.message ?: context.getString(R.string.assistant_importer_download_failed, ""))
                        }) {
                            importFromUrl(context, url, downloadClient, filesManager, onImport, toaster, mergeGreetings)
                        }
                    }
                },
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Checkbox(
                checked = mergeGreetings,
                onCheckedChange = { mergeGreetings = it },
            )
            Text(
                text = stringResource(R.string.assistant_importer_merge_greetings),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** URL 导入对话框：输入链接 → 确定后下载（进度条由按钮上的 loading 态体现） */
@Composable
private fun UrlImportDialog(
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var urlInput by remember { mutableStateOf("") }

    fun submit() {
        val value = urlInput.trim()
        if (value.isNotEmpty() && !isLoading) {
            onConfirm(value)
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.assistant_importer_import_from_url)) },
        text = {
            Column {
                if (isLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(bottom = 12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.assistant_importer_downloading))
                    }
                }
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    enabled = !isLoading,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.assistant_importer_url_hint)) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = !isLoading && urlInput.isNotBlank()) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isLoading) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

/** 统一的导入执行包装：文件选择器导入与 URL 导入共用，负责 loading 状态与错误提示（保留取消传播与 JVM Error） */
private fun runImport(
    scope: CoroutineScope,
    setLoading: (Boolean) -> Unit,
    onError: (Throwable) -> Unit,
    block: suspend () -> Unit,
) {
    setLoading(true)
    scope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e)
        } finally {
            setLoading(false)
        }
    }
}

private fun importFile(
    context: Context, uri: Uri,
    onImport: suspend (TavernImportResult) -> Unit,
    filesManager: FilesManager, toaster: ToasterState,
    scope: CoroutineScope,
    mergeGreetings: Boolean = false,
    setLoading: (Boolean) -> Unit
) {
    runImport(scope, setLoading, { e ->
        e.printStackTrace()
        toaster.show(e.message ?: context.getString(R.string.assistant_importer_import_failed))
    }) {
        importFromUri(context, uri, filesManager, onImport, toaster, mergeGreetings)
    }
}

/** 角色卡 JSON 文本体积上限（16 MiB），防止误选超大文件耗尽内存 */
private const val MAX_CARD_JSON_BYTES = 16 * 1024 * 1024

private val lenientCardJson = Json {
    isLenient = true
    ignoreUnknownKeys = true
}

private fun isZipBytes(bytes: ByteArray): Boolean =
    bytes.size >= 4 &&
        bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() &&
        ((bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()) ||
            (bytes[2] == 0x05.toByte() && bytes[3] == 0x06.toByte()) ||
            (bytes[2] == 0x07.toByte() && bytes[3] == 0x08.toByte()))

private fun looksLikeJsonPrefix(bytes: ByteArray): Boolean {
    var i = 0
    // 跳过 UTF-8 BOM (EF BB BF)
    if (bytes.size >= 3 &&
        bytes[0] == 0xEF.toByte() &&
        bytes[1] == 0xBB.toByte() &&
        bytes[2] == 0xBF.toByte()
    ) {
        i = 3
    }
    while (i < bytes.size) {
        val c = bytes[i].toInt() and 0xFF
        if (c == ' '.code || c == '\t'.code || c == '\r'.code || c == '\n'.code) {
            i++
        } else {
            return c == '{'.code
        }
    }
    return false
}

private fun readUpTo(stream: InputStream, count: Int): ByteArray {
    val buf = ByteArray(count)
    var total = 0
    while (total < count) {
        val n = stream.read(buf, total, count - total)
        if (n <= 0) break
        total += n
    }
    return if (total == count) buf else buf.copyOf(total)
}

private fun readBoundedBytesFromStream(stream: InputStream, maxBytes: Int, onExceed: () -> Nothing): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (true) {
        val n = stream.read(buf)
        if (n <= 0) break
        if (out.size() + n > maxBytes) {
            onExceed()
        }
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

private fun readBoundedUtf8Text(context: Context, uri: Uri, maxBytes: Int): String {
    val input = context.contentResolver.openInputStream(uri)
        ?: error(context.getString(R.string.assistant_importer_read_json_failed))
    return input.use { stream ->
        readBoundedBytesFromStream(stream, maxBytes) {
            error(context.getString(R.string.assistant_importer_file_too_large, maxBytes / 1024 / 1024))
        }.toString(Charsets.UTF_8)
    }
}

/**
 * 为 CHARX 暂存目录建立最外层所有权作用域：
 * - 在进入任何挂起点/withContext 前即建立清理保护，消除跨 dispatcher 返回时的 prompt-cancellation 泄漏空窗；
 * - 仅构造 File 引用而不预先 mkdirs，普通 PNG/JSON 导入零目录创建；
 * - 清理通过 [withCleanupIo] + [cleanupStageDir] 执行，不阻塞主线程、不覆盖主异常，也不因清理失败误报已提交导入失败。
 */
private suspend fun <T> withCharxStage(
    context: Context,
    block: suspend (File) -> T,
): T {
    val stageDir = File(context.filesDir, ".stage_charx_${Uuid.random()}")
    var failure: Throwable? = null
    return try {
        block(stageDir)
    } catch (t: Throwable) {
        failure = t
        throw t
    } finally {
        withCleanupIo {
            cleanupStageDir(stageDir, primaryError = failure)
        }
    }
}

/**
 * 统一导入文件事务作用域：在创建任何聊天文件（含本地/URL PNG 预存头像）或资产落盘前建立，
 * 消除跨 `withContext` 返回时的文件泄漏窗口；失败或取消时在 [withCleanupIo] 中按严格创建逆序回滚并检查删除结果。
 */
private suspend fun <T> withImportTransaction(
    filesManager: FilesManager,
    block: suspend (TavernImportTransaction) -> T,
): T {
    val transaction = TavernImportTransaction()
    return try {
        block(transaction)
    } catch (t: Throwable) {
        transaction.rollback(
            primaryError = t,
            deleteChatUri = { uri -> deleteChatUrisChecked(filesManager, listOf(uri)) },
        )
        throw t
    }
}

/** 绑定协程取消的 OkHttp 异步请求封装：协程取消时立即调用 Call.cancel() 释放连接。 */
private suspend fun Call.awaitCancellable(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation {
        runCatching { cancel() }
    }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) {
                cont.resumeWithException(e)
            }
        }

        override fun onResponse(call: Call, response: Response) {
            cont.resume(response) { _, _, _ ->
                runCatching { response.close() }
            }
        }
    })
}

private sealed interface UriImportPayload {
    data class TextCard(
        val jsonString: String,
        val backgroundStr: String?,
        val avatarUri: String?,
        val fallbackName: String?,
    ) : UriImportPayload

    data class CharxArchive(
        val extracted: TavernCharxImporter.ExtractedCharx,
        val fallbackName: String?,
    ) : UriImportPayload
}

private fun prepareImageCard(
    context: Context,
    bytes: ByteArray,
    filesManager: FilesManager,
    transaction: TavernImportTransaction,
    fallbackName: String?,
): UriImportPayload.TextCard {
    val webp = WebpCardReader.matches(bytes)
    val json = if (webp) WebpCardReader.extract(bytes) else ImageUtils.extractTavernCharacterJsonFromBytes(bytes).getOrNull()
    if (json == null) error(context.getString(R.string.assistant_importer_not_character_card))
    val extension = if (webp) "webp" else "png"
    val saved = filesManager.createChatFilesByByteArrays(listOf(bytes), "image.$extension", "image/$extension")
        .firstOrNull()?.also { transaction.registerChatUri(it) }?.toString()
    return UriImportPayload.TextCard(json, saved, saved, fallbackName)
}

private suspend fun importFromUri(
    context: Context, uri: Uri, filesManager: FilesManager,
    onImport: suspend (TavernImportResult) -> Unit, toaster: ToasterState,
    mergeGreetings: Boolean = false,
) {
    val missingCardMsg = context.getString(R.string.assistant_importer_charx_missing_card_json)
    val missingCardManifestMsg = context.getString(R.string.assistant_importer_charx_missing_card_json_manifest)

    withCharxStage(context) { stageDir ->
        withImportTransaction(filesManager) { transaction ->
            val payload = withContext(Dispatchers.IO) {
                val ctx = currentCoroutineContext()
                val mime = filesManager.getFileMimeType(uri)?.lowercase()
                val displayName = FileUtils.getFileNameFromUri(context, uri)
                    ?.substringBeforeLast('.')
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }

                val header = context.contentResolver.openInputStream(uri)?.use { stream ->
                    readUpTo(stream, 32)
                } ?: error(context.getString(R.string.assistant_importer_read_json_failed))

                // 魔数优先、MIME 辅助：兼容三星我的文件/微信/MT管理器返回 application/octet-stream 或 null
                val isPng = isPngBytes(header) || (header.isEmpty() && mime == "image/png")
                val isWebp = WebpCardReader.matches(header)
                val isZip = isZipBytes(header)
                val isJson = !isPng && !isWebp && !isZip && (
                    looksLikeJsonPrefix(header) ||
                        mime in setOf("application/json", "text/json", "text/plain")
                    )

                when {
                    isPng -> {
                        val json = ImageUtils.extractTavernCharacterJson(context, uri).getOrThrow()
                        // 创建成功后在 IO 块内立即登记至外层 transaction，杜绝跨 withContext 取消泄漏
                        val savedUri = filesManager.createChatFilesByContents(listOf(uri)).firstOrNull()
                        if (savedUri != null) {
                            transaction.registerChatUri(savedUri)
                        }
                        val savedStr = savedUri?.toString()
                        UriImportPayload.TextCard(json, savedStr, savedStr, displayName)
                    }
                    isZip -> {
                        val input = context.contentResolver.openInputStream(uri)
                            ?: error(context.getString(R.string.assistant_importer_read_json_failed))
                        val extracted = input.use { stream ->
                            TavernCharxImporter.extractCharxToStage(
                                rawInput = stream,
                                stageDir = stageDir,
                                missingCardJsonMessage = missingCardMsg,
                                missingCardJsonWithManifestMessage = missingCardManifestMsg,
                                checkActive = { ctx.ensureActive() },
                            )
                        }
                        UriImportPayload.CharxArchive(extracted, displayName)
                    }
                    isWebp -> {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                            readBoundedBytesFromStream(stream, MAX_DOWNLOAD_BYTES.toInt()) {
                                error(context.getString(R.string.assistant_importer_file_too_large, MAX_DOWNLOAD_BYTES / 1024 / 1024))
                            }
                        } ?: error(context.getString(R.string.assistant_importer_read_json_failed))
                        ctx.ensureActive()
                        prepareImageCard(context, bytes, filesManager, transaction, displayName)
                    }
                    isJson -> {
                        val json = readBoundedUtf8Text(context, uri, MAX_CARD_JSON_BYTES)
                        UriImportPayload.TextCard(json, null, null, displayName)
                    }
                    else -> error(context.getString(R.string.assistant_importer_unsupported_file_type, mime ?: "unknown"))
                }
            }

            when (payload) {
                is UriImportPayload.TextCard -> importFromString(
                    context = context,
                    filesManager = filesManager,
                    transaction = transaction,
                    jsonString = payload.jsonString,
                    backgroundStr = payload.backgroundStr,
                    avatarUri = payload.avatarUri,
                    onImport = onImport,
                    toaster = toaster,
                    mergeGreetings = mergeGreetings,
                    fallbackName = payload.fallbackName,
                )
                is UriImportPayload.CharxArchive -> finishCharxImport(
                    context = context,
                    filesManager = filesManager,
                    transaction = transaction,
                    extracted = payload.extracted,
                    onImport = onImport,
                    toaster = toaster,
                    mergeGreetings = mergeGreetings,
                    fallbackName = payload.fallbackName,
                )
            }
        }
    }
}

private sealed interface UrlDownloadPayload {
    data class RawBytes(val bytes: ByteArray, val isImage: Boolean) : UrlDownloadPayload
    data class CharxArchive(val extracted: TavernCharxImporter.ExtractedCharx) : UrlDownloadPayload
}

/** 本地 WebP 和 PNG/WebP/JSON 下载上限 20 MiB；CHARX 单独限制。 */
private const val MAX_DOWNLOAD_BYTES = 20L * 1024 * 1024

private fun isPngBytes(bytes: ByteArray): Boolean =
    bytes.size >= 8 &&
        bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()

/** 仅接受 http/https 链接；其余协议（file://、content:// 等）一律拒绝 */
private fun parseCardUrl(context: Context, raw: String): HttpUrl {
    val url = raw.trim().toHttpUrlOrNull()
        ?: error(context.getString(R.string.assistant_importer_invalid_url))
    if (url.scheme != "http" && url.scheme != "https") {
        error(context.getString(R.string.assistant_importer_invalid_url))
    }
    return url
}

/**
 * 从 URL 下载角色卡并导入，支持 PNG、WebP、JSON 与 CHARX（ZIP 容器流式有界解压，不整包入内存）
 *
 * 类型判定按权威性排序：魔数（ZIP/PNG/WebP）→ Content-Type → URL 后缀
 * （很多图床/CDN 直链返回 application/octet-stream 或 text/plain）
 */
private suspend fun importFromUrl(
    context: Context,
    rawUrl: String,
    client: OkHttpClient,
    filesManager: FilesManager,
    onImport: suspend (TavernImportResult) -> Unit,
    toaster: ToasterState,
    mergeGreetings: Boolean = false,
) {
    val url = parseCardUrl(context, rawUrl)
    val fallbackName = url.pathSegments.lastOrNull()
        ?.substringBeforeLast('.')
        ?.trim()
        ?.takeIf { it.isNotBlank() }
    val missingCardMsg = context.getString(R.string.assistant_importer_charx_missing_card_json)
    val missingCardManifestMsg = context.getString(R.string.assistant_importer_charx_missing_card_json_manifest)

    withCharxStage(context) { stageDir ->
        withImportTransaction(filesManager) { transaction ->
            val downloadPayload = withContext(Dispatchers.IO) {
                val ctx = currentCoroutineContext()
                val request = Request.Builder()
                    .url(url)
                    .get()
                    .addHeader("User-Agent", "RikkaHub/${BuildConfig.VERSION_NAME}")
                    .build()
                val call = client.newCall(request)
                // 使用结构化并发取消监听子协程：父协程进入 Cancelling 时立即触发 call.cancel() 中断阻塞读取，
                // 且读取任务完全退出后才会走出 withCharxStage 清理暂存目录，杜绝提前删目录竞态。
                coroutineScope {
                    val cancelWatcher = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
                        try {
                            awaitCancellation()
                        } finally {
                            runCatching { call.cancel() }
                        }
                    }
                    try {
                        call.awaitCancellable().use responseUse@{ response ->
                            if (!response.isSuccessful) {
                                error(context.getString(R.string.assistant_importer_download_failed, "${response.code}"))
                            }
                            val body = response.body
                            val declaredLength = body.contentLength()
                            if (declaredLength > TavernCharxImporter.MAX_ZIP_COMPRESSED_BYTES) {
                                error(
                                    context.getString(
                                        R.string.assistant_importer_file_too_large,
                                        TavernCharxImporter.MAX_ZIP_COMPRESSED_BYTES / 1024 / 1024,
                                    )
                                )
                            }

                            body.byteStream().buffered(16 * 1024).use streamUse@{ buffered ->
                                buffered.mark(64)
                                val header = readUpTo(buffered, 32)
                                if (header.isEmpty()) {
                                    error(context.getString(R.string.assistant_importer_download_failed, "empty body"))
                                }
                                buffered.reset()

                                if (isZipBytes(header)) {
                                    val extracted = TavernCharxImporter.extractCharxToStage(
                                        rawInput = buffered,
                                        stageDir = stageDir,
                                        missingCardJsonMessage = missingCardMsg,
                                        missingCardJsonWithManifestMessage = missingCardManifestMsg,
                                        checkActive = { ctx.ensureActive() },
                                    )
                                    return@streamUse UrlDownloadPayload.CharxArchive(extracted)
                                }

                                if (declaredLength > MAX_DOWNLOAD_BYTES) {
                                    error(
                                        context.getString(
                                            R.string.assistant_importer_file_too_large,
                                            MAX_DOWNLOAD_BYTES / 1024 / 1024,
                                        )
                                    )
                                }
                                // 流式有界读取，防止未知长度 / chunked 响应绕过 contentLength 检查引发 OOM
                                val data = readBoundedBytesFromStream(buffered, MAX_DOWNLOAD_BYTES.toInt()) {
                                    error(
                                        context.getString(
                                            R.string.assistant_importer_file_too_large,
                                            MAX_DOWNLOAD_BYTES / 1024 / 1024,
                                        )
                                    )
                                }
                                if (data.isEmpty()) {
                                    error(context.getString(R.string.assistant_importer_download_failed, "empty body"))
                                }

                                if (WebpCardReader.matches(data)) return@streamUse UrlDownloadPayload.RawBytes(data, isImage = true)
                                val contentType = response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
                                val path = url.encodedPath.lowercase()
                                // HTML 错误页/过期链接提示（用户体验层提前过滤，真正格式校验在解析器）
                                if (!isPngBytes(data) &&
                                    (contentType?.contains("text/html") == true ||
                                        String(data.copyOfRange(0, minOf(256, data.size)), Charsets.UTF_8)
                                            .trimStart().lowercase().startsWith("<!doctype html"))
                                ) {
                                    error(context.getString(R.string.assistant_importer_not_character_card))
                                }
                                // 魔数最可靠，其次是明确的 Content-Type / 后缀
                                val png = isPngBytes(data) ||
                                    contentType == "image/png" ||
                                    (contentType == null && path.endsWith(".png"))
                                if (!png && contentType != null &&
                                    contentType !in setOf(
                                        "application/json", "text/json", "text/plain",
                                        "application/octet-stream", "binary/octet-stream",
                                    ) && !path.endsWith(".json")
                                ) {
                                    error(context.getString(R.string.assistant_importer_not_character_card))
                                }
                                UrlDownloadPayload.RawBytes(data, png)
                            }
                        }
                    } catch (e: IOException) {
                        // 若 IOException 由 call.cancel() 中断引发，优先恢复协程取消语义
                        ctx.ensureActive()
                        throw e
                    } finally {
                        cancelWatcher.cancel()
                    }
                }
            }

            if (downloadPayload is UrlDownloadPayload.CharxArchive) {
                finishCharxImport(
                    context = context,
                    filesManager = filesManager,
                    transaction = transaction,
                    extracted = downloadPayload.extracted,
                    onImport = onImport,
                    toaster = toaster,
                    mergeGreetings = mergeGreetings,
                    fallbackName = fallbackName,
                )
                return@withImportTransaction
            }

            val (bytes, isImage) = downloadPayload as UrlDownloadPayload.RawBytes
            if (isImage) {
                val card = withContext(Dispatchers.IO) {
                    prepareImageCard(context, bytes, filesManager, transaction, fallbackName)
                }
                importFromString(
                    context = context,
                    filesManager = filesManager,
                    transaction = transaction,
                    jsonString = card.jsonString,
                    backgroundStr = card.backgroundStr,
                    avatarUri = card.avatarUri,
                    onImport = onImport,
                    toaster = toaster,
                    mergeGreetings = mergeGreetings,
                    fallbackName = fallbackName,
                )
            } else {
                if (bytes.size > MAX_CARD_JSON_BYTES) {
                    error(context.getString(R.string.assistant_importer_file_too_large, MAX_CARD_JSON_BYTES / 1024 / 1024))
                }
                val jsonString = withContext(Dispatchers.Default) { String(bytes, Charsets.UTF_8) }
                try {
                    importFromString(
                        context = context,
                        filesManager = filesManager,
                        transaction = transaction,
                        jsonString = jsonString,
                        backgroundStr = null,
                        avatarUri = null,
                        onImport = onImport,
                        toaster = toaster,
                        mergeGreetings = mergeGreetings,
                        fallbackName = fallbackName,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 网页错误页 / 非角色卡 JSON 在这里暴露，给出可读提示而非解析器内部异常
                    Log.w(TAG, "URL 内容不是有效的角色卡", e)
                    error(context.getString(R.string.assistant_importer_not_character_card))
                }
            }
        }
    }
}

private suspend fun finishCharxImport(
    context: Context,
    filesManager: FilesManager,
    transaction: TavernImportTransaction,
    extracted: TavernCharxImporter.ExtractedCharx,
    onImport: suspend (TavernImportResult) -> Unit,
    toaster: ToasterState,
    mergeGreetings: Boolean,
    fallbackName: String?,
) {
    val worldbookNameTemplate = context.getString(R.string.assistant_importer_worldbook_name, "%s")
    val historyLabel = context.getString(R.string.assistant_importer_label_history_instruction)
    val depthLabel = context.getString(R.string.assistant_importer_label_depth_prompt)
    val missingDataMsg = context.getString(R.string.assistant_importer_missing_data_field)
    val missingNameMsg = context.getString(R.string.assistant_importer_missing_name_field)

    val outcome = TavernCharxImporter.finishExtractedCharxImport(
        context = context,
        filesManager = filesManager,
        extracted = extracted,
        transaction = transaction,
        mergeGreetings = mergeGreetings,
        fallbackName = fallbackName,
        worldbookNameFormatter = { name -> worldbookNameTemplate.format(name) },
        historyInstructionLabel = historyLabel,
        depthPromptLabel = depthLabel,
        missingDataMessage = missingDataMsg,
        missingNameMessage = missingNameMsg,
        unsupportedSpecMessage = { spec -> context.getString(R.string.assistant_importer_unsupported_spec, spec) },
        onDeliver = onImport,
    )

    // 先交付下游并提交事务，再向用户展示导入成功与附加提醒
    toaster.show(context.getString(R.string.assistant_importer_import_success))
    if (outcome.skippedAssets.isNotEmpty()) {
        toaster.show(
            l10n(
                "已跳过 ${outcome.skippedAssets.size} 个缺失、超限或异常的角色卡素材",
                "Skipped ${outcome.skippedAssets.size} missing, oversized or invalid card assets",
            ),
            type = ToastType.Warning,
        )
    }
    if (outcome.hasFrontend) {
        toaster.show(
            l10n(
                "已识别前端角色卡（当前为气泡兼容模式，重度卡可在助手设置切换「对话兼容模式」）",
                "Frontend card detected (using inline compat mode; switch to full-page mode in assistant settings if needed)",
            ),
            type = ToastType.Success,
        )
    }
}

private const val TAG = "AssistantImporter"

/**
 * 解析角色卡 JSON 字符串并交付导入结果（全部 CPU 解析与正则/HTML 嗅探均在 Dispatchers.Default 执行，不阻塞主线程）
 * 文件导入与 URL 导入共用此入口；由外层 [withImportTransaction] 统一管理落盘资产、预存头像与下游交付的补偿回滚。
 */
private suspend fun importFromString(
    context: Context,
    filesManager: FilesManager,
    transaction: TavernImportTransaction,
    jsonString: String,
    backgroundStr: String?,
    avatarUri: String?,
    onImport: suspend (TavernImportResult) -> Unit,
    toaster: ToasterState,
    mergeGreetings: Boolean = false,
    fallbackName: String? = null,
) {
    val worldbookNameTemplate = context.getString(R.string.assistant_importer_worldbook_name, "%s")
    val historyLabel = context.getString(R.string.assistant_importer_label_history_instruction)
    val depthLabel = context.getString(R.string.assistant_importer_label_depth_prompt)
    val missingDataMsg = context.getString(R.string.assistant_importer_missing_data_field)
    val missingNameMsg = context.getString(R.string.assistant_importer_missing_name_field)

    val (finalAssistant, lorebooks, hasFrontend) = withContext(Dispatchers.Default) {
        currentCoroutineContext().ensureActive()
        val (assistant, books) = parseTavernCardJson(
            jsonString = jsonString,
            backgroundStr = backgroundStr,
            avatarUri = avatarUri,
            mergeGreetings = mergeGreetings,
            fallbackName = fallbackName,
            worldbookNameFormatter = { name -> worldbookNameTemplate.format(name) },
            historyInstructionLabel = historyLabel,
            depthPromptLabel = depthLabel,
            missingDataMessage = missingDataMsg,
            missingNameMessage = missingNameMsg,
            unsupportedSpecMessage = { spec -> context.getString(R.string.assistant_importer_unsupported_spec, spec) },
        )
        currentCoroutineContext().ensureActive()
        val detected = detectFrontendCard(assistant, books)
        val adjusted = if (detected) {
            assistant.copy(
                frontendCardPreferred = true,
                frontendCardMode = if (assistant.frontendCardMode == me.rerere.rikkahub.data.model.FrontendCardMode.NATIVE) {
                    me.rerere.rikkahub.data.model.FrontendCardMode.COMPAT
                } else {
                    assistant.frontendCardMode
                },
            )
        } else {
            assistant
        }
        Triple(adjusted, books, detected)
    }

    val offloadResult = TavernCardAssetOffloader.offloadAndSlimAssistant(
        context = context,
        assistant = finalAssistant,
        filesManager = filesManager,
        transaction = transaction,
    )

    currentCoroutineContext().ensureActive()
    withContext(NonCancellable) {
        onImport(TavernImportResult(assistant = offloadResult.assistant, newLorebooks = lorebooks))
        transaction.commit()
    }

    toaster.show(context.getString(R.string.assistant_importer_import_success))
    if (offloadResult.skippedAssets.isNotEmpty()) {
        toaster.show(
            l10n(
                "已跳过 ${offloadResult.skippedAssets.size} 个超限或异常内嵌资产",
                "Skipped ${offloadResult.skippedAssets.size} oversized or invalid embedded assets",
            ),
            type = ToastType.Warning,
        )
    }
    if (hasFrontend) {
        toaster.show(
            l10n(
                "已识别前端角色卡（当前为气泡兼容模式，重度卡可在助手设置切换「对话兼容模式」）",
                "Frontend card detected (using inline compat mode; switch to full-page mode in assistant settings if needed)",
            ),
            type = ToastType.Success,
        )
    }
}

/**
 * 纯 JVM 角色卡 JSON 解析入口（无 Android Context 依赖，便于单元测试直接覆盖 V1/V2/V3/JsonNull/边界异常）。
 */
internal fun parseTavernCardJson(
    jsonString: String,
    backgroundStr: String? = null,
    avatarUri: String? = null,
    mergeGreetings: Boolean = false,
    fallbackName: String? = null,
    worldbookNameFormatter: (String) -> String = { "$it Worldbook" },
    historyInstructionLabel: String = "Post-History Instructions",
    depthPromptLabel: String = "Depth Prompt",
    missingDataMessage: String = "Missing data field",
    missingNameMessage: String = "Missing name field",
    unsupportedSpecMessage: (String) -> String = { "Unsupported spec: $it" },
): Pair<Assistant, List<Lorebook>> {
    if (jsonString.length > MAX_CARD_JSON_BYTES) {
        error("Character card JSON exceeds size limit")
    }
    val cleanedJson = jsonString.removePrefix("\uFEFF").trim()
    val braceIdx = cleanedJson.indexOf('{')
    val normalizedJson = if (braceIdx > 0) cleanedJson.substring(braceIdx) else cleanedJson
    val json = lenientCardJson.parseToJsonElement(normalizedJson).jsonObjectSafe()
        ?: error(missingDataMessage)

    val rawSpec = json["spec"].stringSafe()?.trim()?.lowercase()
    val fields = ImageUtils.selectCardFields(json, rawSpec)
    val (assistant, books) = when (rawSpec) {
        null, "chara_card_v2", "chara_card_v1", "chara_card" -> parseV2Card(
            json = json,
            data = fields ?: error(missingDataMessage),
            background = backgroundStr,
            avatarUri = avatarUri,
            mergeGreetings = mergeGreetings,
            fallbackName = fallbackName,
            worldbookNameFormatter = worldbookNameFormatter,
            historyInstructionLabel = historyInstructionLabel,
            depthPromptLabel = depthPromptLabel,
            missingNameMessage = missingNameMessage,
        )
        "chara_card_v3" -> parseV3Card(
            json = json,
            data = fields ?: error(missingDataMessage),
            background = backgroundStr,
            avatarUri = avatarUri,
            mergeGreetings = mergeGreetings,
            fallbackName = fallbackName,
            worldbookNameFormatter = worldbookNameFormatter,
            historyInstructionLabel = historyInstructionLabel,
            depthPromptLabel = depthPromptLabel,
            missingNameMessage = missingNameMessage,
        )
        else -> error(unsupportedSpecMessage(rawSpec))
    }
    return assistant.copy(
        mergeGreetings = mergeGreetings,
        tavernData = if (books.isEmpty()) assistant.tavernData else assistant.tavernData?.copy(embeddedBookMaterialized = true),
    ) to books
}

/**
 * 卡内嵌世界书物化成外置书，让扩展管理能看到、能逐条开关。
 * 直接复用 [tavernEntryToInjection] 完整保留正则/次关键词/整词/递归/出口等 20+ 上游字段，
 * 并维持「导入的世界书条目一律默认关闭」的产品策略。
 */
private fun materializeEmbeddedBook(
    assistantName: String,
    tavData: TavernCharacterData,
    worldbookNameFormatter: (String) -> String,
    historyInstructionLabel: String,
    depthPromptLabel: String,
): List<Lorebook> {
    val book = tavData.embeddedBook ?: return emptyList()
    if (book.entries.isEmpty()) return emptyList()
    val bookEntries = buildList {
        addAll(book.entries.map { entry ->
            tavernEntryToInjection(entry).copy(enabled = false)
        })
        // 预设类内容也物化进来，扩展管理里可见可开关
        if (tavData.postHistoryInstructions.isNotBlank()) {
            add(
                PromptInjection.RegexInjection(
                    name = historyInstructionLabel,
                    enabled = false,
                    content = tavData.postHistoryInstructions,
                    constantActive = true,
                    position = InjectionPosition.AFTER_DIALOG,
                )
            )
        }
        if (tavData.depthPrompt.isNotBlank()) {
            add(
                PromptInjection.RegexInjection(
                    name = depthPromptLabel,
                    enabled = false,
                    content = tavData.depthPrompt,
                    constantActive = true,
                    position = InjectionPosition.AT_DEPTH,
                    injectDepth = tavData.depthPromptDepth,
                    role = mapTavernRole(tavData.depthPromptRole),
                )
            )
        }
    }
    return listOf(
        Lorebook(
            name = book.name.ifBlank { worldbookNameFormatter(assistantName) },
            description = book.description,
            enabled = true,
            entries = bookEntries,
            isCharacterBook = true,
        )
    )
}

private fun mapEntryRole(role: String): MessageRole = when (role.lowercase()) {
    "user" -> MessageRole.USER
    "assistant" -> MessageRole.ASSISTANT
    else -> MessageRole.SYSTEM
}


// 本地 PNG 抽出的图优先，其次远程 URL（仅认 http/https）
private fun resolveCardAvatar(avatarUri: String?, remoteAvatar: String?): Avatar = when {
    !avatarUri.isNullOrBlank() -> Avatar.Image(avatarUri)
    !remoteAvatar.isNullOrBlank() &&
        (remoteAvatar.startsWith("http://") || remoteAvatar.startsWith("https://")) ->
        Avatar.Image(remoteAvatar)
    else -> Avatar.Dummy
}

// ?.jsonObject 挡不住「字段存在但值是 JSON null」
private fun JsonElement?.jsonObjectSafe(): JsonObject? =
    (this as? JsonObject)

private fun JsonElement?.jsonArraySafe(): JsonArray? =
    (this as? JsonArray)

private fun JsonElement?.stringSafe(): String? =
    (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

private fun JsonElement?.rawNonNullJson(): String =
    if (this == null || this is JsonNull) "" else this.toString()

private fun JsonElement?.intSafe(): Int? {
    val raw = stringSafe()?.trim() ?: return null
    raw.toIntOrNull()?.let { return it }
    val d = raw.toDoubleOrNull() ?: return null
    if (!d.isFinite()) return null
    return d.roundToLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
}

private fun JsonElement?.boolSafe(): Boolean? {
    val raw = stringSafe()?.trim()?.lowercase() ?: return null
    return when (raw) {
        "true", "1" -> true
        "false", "0" -> false
        else -> null
    }
}

private fun resolveCardName(
    data: JsonObject,
    root: JsonObject,
    fallbackName: String?,
    missingNameMessage: String,
): String {
    val candidate = data["name"].stringSafe()?.trim()?.takeIf { it.isNotBlank() }
        ?: data["nickname"].stringSafe()?.trim()?.takeIf { it.isNotBlank() }
        ?: root["name"].stringSafe()?.trim()?.takeIf { it.isNotBlank() }
        ?: fallbackName?.trim()?.takeIf { it.isNotBlank() }
    return candidate ?: error(missingNameMessage)
}

// ==================== V2 Parser ====================

private fun parseV2Card(
    json: JsonObject,
    data: JsonObject,
    background: String?,
    avatarUri: String?,
    mergeGreetings: Boolean = false,
    fallbackName: String? = null,
    worldbookNameFormatter: (String) -> String,
    historyInstructionLabel: String,
    depthPromptLabel: String,
    missingNameMessage: String,
): Pair<Assistant, List<Lorebook>> {
    val name = resolveCardName(data, json, fallbackName, missingNameMessage)

    // 官方兼容：V2 顶层 talkativeness/fav 归入 data.extensions
    // 原始 extensions 结构保持无损
    val extensionsObj = data["extensions"]?.jsonObjectOrNull?.let { JsonObject(it.toMap()) }
        ?: JsonObject(emptyMap())
    val mergedExtensions = extensionsObj.toMutableMap()
    (json["talkativeness"]?.jsonPrimitiveOrNull)?.takeIf { it !is JsonNull }?.let { mergedExtensions.putIfAbsent("talkativeness", it) }
    (json["fav"]?.jsonPrimitiveOrNull)?.takeIf { it !is JsonNull }?.let { mergedExtensions.putIfAbsent("fav", it) }
    val mergedExtensionsRaw = if (mergedExtensions.isEmpty()) "" else JsonObject(mergedExtensions).toString()

    val tavData = TavernCharacterData(
        spec = "chara_card_v2",
        specVersion = json["spec_version"].stringSafe() ?: "",
        name = name,
        description = data["description"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        personality = data["personality"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        scenario = data["scenario"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        firstMessage = data["first_mes"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        alternateGreetings = parseStringArray(data["alternate_greetings"]),
        mesExample = data["mes_example"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        systemPrompt = data["system_prompt"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        creator = data["creator"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        creatorNotes = data["creator_notes"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        characterVersion = data["character_version"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        tags = parseStringArray(data["tags"]),
        postHistoryInstructions = data["post_history_instructions"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        extensions = parseExtensions(if (mergedExtensions.isEmpty()) null else JsonObject(mergedExtensions)),
        extensionsRaw = mergedExtensionsRaw,
        depthPrompt = parseDepthPromptText(data["extensions"]?.jsonObjectSafe()),
        depthPromptDepth = parseDepthPromptDepth(data["extensions"]?.jsonObjectSafe()),
        depthPromptRole = parseDepthPromptRole(data["extensions"]?.jsonObjectSafe()),
        embeddedBook = parseEmbeddedBook(data["character_book"].jsonObjectSafe() ?: data["character_embdings"].jsonObjectSafe()),
    )

    val systemPrompt = buildTavernSystemPrompt(tavData)
    val presetMessages = buildPresetMessages(tavData, mergeGreetings)

    val assistant = Assistant(
        name = name,
        // data.avatar 可能是 chub 这类平台的远程地址
        avatar = resolveCardAvatar(avatarUri, data["avatar"]?.jsonPrimitiveOrNull?.contentOrNull),
        systemPrompt = systemPrompt,
        presetMessages = presetMessages,
        background = background,
        tavernData = tavData,
        // 前端卡（HTML 卡）靠 extensions.regex_scripts 在渲
        // （<zd_status>、<StatusPlaceHolderImpl/> 等）
        // 不导入这些脚本，卡只会显示成标签文字。复用全局正则脚本的导入实现，
        // 避免两套语义分叉。
        regexes = extractCardRegexScripts(tavData),
    )

    // 内嵌世界书物化成独立外置书，让用户在扩展管理里能看到、能开关
    return assistant to materializeEmbeddedBook(
        assistantName = assistant.name,
        tavData = tavData,
        worldbookNameFormatter = worldbookNameFormatter,
        historyInstructionLabel = historyInstructionLabel,
        depthPromptLabel = depthPromptLabel,
    )
}

// ==================== V3 Parser ====================

private fun parseV3Card(
    json: JsonObject,
    data: JsonObject,
    background: String?,
    avatarUri: String?,
    mergeGreetings: Boolean = false,
    fallbackName: String? = null,
    worldbookNameFormatter: (String) -> String,
    historyInstructionLabel: String,
    depthPromptLabel: String,
    missingNameMessage: String,
): Pair<Assistant, List<Lorebook>> {
    val name = resolveCardName(data, json, fallbackName, missingNameMessage)

    val tavData = TavernCharacterData(
        spec = "chara_card_v3",
        specVersion = json["spec_version"].stringSafe() ?: "",
        name = name,
        description = data["description"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        personality = data["personality"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        scenario = data["scenario"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        firstMessage = data["first_mes"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        alternateGreetings = parseStringArray(data["alternate_greetings"]),
        mesExample = data["mes_example"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        systemPrompt = data["system_prompt"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        creator = data["creator"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        creatorNotes = data["creator_notes"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        characterVersion = data["character_version"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        tags = parseStringArray(data["tags"]),
        postHistoryInstructions = data["post_history_instructions"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        extensions = parseExtensions(data["extensions"]?.jsonObjectSafe()),
        extensionsRaw = data["extensions"].rawNonNullJson(),
        assets = parseAssets(data["assets"].jsonArraySafe()),
        groupOnlyGreetings = parseStringArray(data["group_only_greetings"]),
        nickname = data["nickname"]?.jsonPrimitiveOrNull?.contentOrNull ?: "",
        creatorNotesMultilingual = data["creator_notes_multilingual"].rawNonNullJson(),
        source = parseStringArray(data["source"]),
        creationDate = data["creation_date"].rawNonNullJson(),
        modificationDate = data["modification_date"].rawNonNullJson(),
        depthPrompt = parseDepthPromptText(data["extensions"]?.jsonObjectSafe()),
        depthPromptDepth = parseDepthPromptDepth(data["extensions"]?.jsonObjectSafe()),
        depthPromptRole = parseDepthPromptRole(data["extensions"]?.jsonObjectSafe()),
        embeddedBook = parseEmbeddedBook(data["character_book"]?.jsonObjectSafe()),
    )

    val systemPrompt = buildTavernSystemPrompt(tavData)
    val presetMessages = buildPresetMessages(tavData, mergeGreetings)

    val assistant = Assistant(
        name = name,
        // data.avatar 可能是 chub 这类平台的远程地址
        avatar = resolveCardAvatar(avatarUri, data["avatar"]?.jsonPrimitiveOrNull?.contentOrNull),
        systemPrompt = systemPrompt,
        presetMessages = presetMessages,
        background = background,
        tavernData = tavData,
        // 前端卡（HTML 卡）靠 extensions.regex_scripts 在渲
        // （<zd_status>、<StatusPlaceHolderImpl/> 等）
        // 不导入这些脚本，卡只会显示成标签文字。复用全局正则脚本的导入实现，
        // 避免两套语义分叉。
        regexes = extractCardRegexScripts(tavData),
    )

    // 内嵌世界书物化成独立外置书，让用户在扩展管理里能看到、能开关
    return assistant to materializeEmbeddedBook(
        assistantName = assistant.name,
        tavData = tavData,
        worldbookNameFormatter = worldbookNameFormatter,
        historyInstructionLabel = historyInstructionLabel,
        depthPromptLabel = depthPromptLabel,
    )
}

// ==================== Helpers ====================

private fun parseStringArray(element: JsonElement?): List<String> {
    if (element == null || element is JsonNull) return emptyList()
    return when (element) {
        is JsonArray -> element.mapNotNull { it.stringSafe()?.takeIf(String::isNotBlank) }
        is JsonPrimitive -> element.stringSafe()
            ?.split(',', '，')
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        else -> emptyList()
    }
}

private fun parseExtensions(obj: JsonObject?): Map<String, String> {
    if (obj == null) return emptyMap()
    return obj.entries.associate { (k, v) -> k to (v.jsonPrimitiveOrNull?.contentOrNull ?: v.toString()) }
}

/** 官方深度提示（extensions.depth_prompt）解析 */
private fun parseDepthPrompt(obj: JsonObject?): JsonObject? {
    if (obj == null) return null
    return try {
        (obj["depth_prompt"] as? JsonObject) ?: runCatching {
            (obj["depth_prompt"]?.jsonPrimitiveOrNull?.contentOrNull?.let {
                lenientCardJson.parseToJsonElement(it)
            } as? JsonObject)
        }.getOrNull()
    } catch (_: Exception) { null }
}

private fun parseDepthPromptText(obj: JsonObject?): String =
    parseDepthPrompt(obj)?.get("prompt").stringSafe() ?: ""

private fun parseDepthPromptDepth(obj: JsonObject?): Int =
    parseDepthPrompt(obj)?.get("depth").intSafe() ?: 4

private fun parseDepthPromptRole(obj: JsonObject?): String =
    parseDepthPrompt(obj)?.get("role").stringSafe()?.lowercase() ?: "system"

private fun parseAssets(arr: JsonArray?): List<TavernAsset> {
    if (arr == null) return emptyList()
    return arr.mapNotNull { el ->
        val obj = el.jsonObjectSafe() ?: return@mapNotNull null
        TavernAsset(
            type = obj["type"].stringSafe() ?: "",
            name = obj["name"].stringSafe() ?: "",
            uri = obj["uri"].stringSafe() ?: "",
            ext = obj["ext"].stringSafe() ?: "",
        )
    }
}

private fun parseEmbeddedBook(obj: JsonObject?): TavernEmbeddedBook? {
    if (obj == null) return null
    val entries = parseWorldEntries(obj) { entry, _ ->
        // 卡内书遵循产品策略，导入后由用户手动开启。
        entry.copy(disable = true)
    }

    if (entries.isEmpty()) return null

    return TavernEmbeddedBook(
        name = obj["name"].stringSafe() ?: "",
        description = obj["description"].stringSafe() ?: "",
        extensions = parseExtensions(obj["extensions"]?.jsonObjectSafe()),
        extensionsRaw = obj["extensions"].rawNonNullJson(),
        entries = entries,
    )
}

internal fun parseStandaloneWorldEntries(book: JsonObject): List<PromptInjection.RegexInjection> =
    parseWorldEntries(book) { entry, vectorized ->
        tavernEntryToInjection(entry).copy(vectorized = vectorized)
    }

private fun <T : Any> parseWorldEntries(
    book: JsonObject,
    convert: (TavernBookEntry, Boolean) -> T,
): List<T> {
    val entries = book["entries"]
    val scanDepth = book["scan_depth"].intSafe()
    val noRecursion = book["recursive_scanning"].boolSafe() == false
    fun parse(raw: JsonElement, id: Int): T? {
        val e = raw.jsonObjectSafe() ?: return null
        val content = (e["content"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        // World Info 编辑后顶层字段可能与旧 extensions 不一致；卡内书则以扩展为准。
        val worldInfo = entries is JsonObject || ("key" in e && "keys" !in e)
        val ext = e["extensions"].jsonObjectSafe()
        fun field(key: String, alias: String = key): JsonElement? {
            fun read(obj: JsonObject?, first: String, second: String) =
                obj?.get(first)?.takeUnless { it is JsonNull } ?: obj?.get(second)?.takeUnless { it is JsonNull }
            return if (worldInfo) read(e, key, alias) ?: read(ext, alias, key)
            else read(ext, alias, key) ?: read(e, key, alias)
        }
        val position = field("position").stringSafe()?.trim()?.lowercase()
        val group = parseInclusionGroup(field("inclusionGroup", "inclusion_group"))
        val entry = TavernBookEntry(
            id = e["id"].intSafe() ?: e["uid"].intSafe() ?: id,
            keys = (parseStringArray(e["keys"]) + parseStringArray(e["key"])).distinct(),
            secondaryKeys = (parseStringArray(e["secondary_keys"]) + parseStringArray(e["keysecondary"])).distinct(),
            comment = e["comment"].stringSafe()?.ifBlank { null } ?: e["name"].stringSafe().orEmpty(),
            content = content,
            constant = e["constant"].boolSafe() ?: false,
            selective = e["selective"].boolSafe() ?: worldInfo,
            selectiveLogic = field("selectiveLogic", "selective_logic").intSafe() ?: 0,
            group = field("group").stringSafe() ?: group,
            position = when (position) {
                "before_char", "before" -> 0
                "after_char", "after" -> 1
                "outlet" -> 7
                else -> field("position").intSafe() ?: if (worldInfo) 0 else 1
            },
            priority = (if (worldInfo) e["order"].intSafe() else null)
                ?: e["insertion_order"].intSafe() ?: field("order").intSafe() ?: e["priority"].intSafe() ?: 100,
            disable = e["disable"].boolSafe() ?: (e["enabled"].boolSafe() == false),
            caseSensitive = field("caseSensitive", "case_sensitive").boolSafe() ?: false,
            matchWholeWords = field("matchWholeWords", "match_whole_words").boolSafe() ?: false,
            useRegex = field("useRegex", "use_regex").boolSafe() ?: false,
            probability = field("probability").intSafe() ?: 100,
            sticky = parseStickyInt(field("sticky")),
            cooldown = field("cooldown").intSafe() ?: 0,
            depth = field("depth").intSafe() ?: 4,
            scanDepth = field("scanDepth", "scan_depth").intSafe() ?: scanDepth,
            role = parseRoleString(field("role")),
            groupWeight = field("groupWeight", "group_weight").intSafe() ?: 100,
            groupOverride = field("groupOverride", "group_override").boolSafe()
                ?: field("groupPriority", "group_priority").boolSafe() ?: false,
            delay = field("delay").intSafe() ?: 0,
            excludeRecursion = noRecursion || field("excludeRecursion", "exclude_recursion").boolSafe() == true,
            preventRecursion = noRecursion || extBoolNullable(field("preventRecursion", "prevent_recursion")) == true,
            delayUntilRecursion = parseDelayUntilRecursionInt(field("delayUntilRecursion", "delay_until_recursion")) ?: 0,
            useProbability = field("useProbability", "use_probability").boolSafe() ?: true,
            extensionsRaw = field("vectorized").boolSafe()?.let { enabled ->
                JsonObject(ext.orEmpty() + ("vectorized" to JsonPrimitive(enabled))).toString()
            } ?: e["extensions"].rawNonNullJson(),
            inclusionGroup = group,
            useGroupScoring = field("useGroupScoring", "use_group_scoring").boolSafe() ?: false,
            groupPriority = field("groupPriority", "group_priority").boolSafe() ?: false,
            automationId = field("automationId", "automation_id").stringSafe().orEmpty(),
            displayIndex = field("displayIndex", "display_index").intSafe() ?: id,
            displayPosition = field("displayPosition", "display_position").intSafe() ?: 0,
            triggers = parseStringArray(field("triggers")).distinct(),
            matchPersonaDescription = field("matchPersonaDescription", "match_persona_description").boolSafe() ?: false,
            matchCharacterDescription = field("matchCharacterDescription", "match_character_description").boolSafe() ?: false,
            matchCharacterPersonality = field("matchCharacterPersonality", "match_character_personality").boolSafe() ?: false,
            matchCharacterDepthPrompt = field("matchCharacterDepthPrompt", "match_character_depth_prompt").boolSafe() ?: false,
            matchScenario = field("matchScenario", "match_scenario").boolSafe() ?: false,
            matchCreatorNotes = field("matchCreatorNotes", "match_creator_notes").boolSafe() ?: false,
            ignoreBudget = field("ignoreBudget", "ignore_budget").boolSafe() ?: false,
            outletName = field("outletName", "outlet_name").stringSafe() ?: field("outlet").stringSafe().orEmpty(),
        )
        return convert(entry, field("vectorized").boolSafe() ?: false)
    }
    return when (entries) {
        is JsonArray -> entries.mapIndexedNotNull { i, raw -> parse(raw, i) }
        is JsonObject -> entries.entries.mapIndexedNotNull { i, (key, raw) -> parse(raw, key.toIntOrNull() ?: i) }
        else -> emptyList()
    }
}

/** inclusion_group 可为逗号分隔字符串或数组，统一转逗号分隔字符串 */
private fun parseInclusionGroup(element: JsonElement?): String = when (element) {
    null, is JsonNull -> ""
    is JsonArray -> element.mapNotNull { it.stringSafe() }.joinToString(",")
    else -> element.stringSafe() ?: ""
}

/** extensions 里的递归控制可为布尔、数字（延迟层级）或 uid 数组；字段缺失/null 时返回 null，便于允许显式 false 覆盖 */
private fun extBoolNullable(element: JsonElement?): Boolean? = when (element) {
    null, is JsonNull -> null
    is JsonArray -> element.isNotEmpty()
    else -> element.boolSafe() ?: element.intSafe()?.let { it > 0 }
}

/**
 * 官方 delay_until_recursion：true=层级1，数字=层级 N，字符串同理解析。
 * 返回 null 表示字段不存在/无法解析。
 */
internal fun parseDelayUntilRecursionInt(element: JsonElement?): Int? {
    if (element == null || element is JsonNull) return null
    val content = element.stringSafe()?.trim() ?: return null
    content.toBooleanStrictOrNull()?.let { return if (it) 1 else 0 }
    return element.intSafe()
}

/**
 * 解析 role 字段：酒馆 JSON 可能用 0/1/2 数字或 "system"/"user"/"assistant" 字符串
 */
private fun parseRoleString(element: JsonElement?): String {
    val str = element.stringSafe()?.trim()?.lowercase() ?: return "system"
    return when (str) {
        "system", "0" -> "system"
        "user", "1" -> "user"
        "assistant", "2" -> "assistant"
        else -> when (element.intSafe()) {
            0 -> "system"
            1 -> "user"
            2 -> "assistant"
            else -> "system"
        }
    }
}

/** 解析 sticky：兼容数字和布尔值（酒馆旧格式） */
private fun parseStickyInt(element: JsonElement?): Int {
    if (element == null || element is JsonNull) return 0
    element.intSafe()?.let { return it }
    return if (element.boolSafe() == true) 1 else 0
}

/**
 * 将内嵌世界书条目转为Rikkahub的RegexInjection（用于导出/反向同步，故 id 随机）
 */
private fun tavernEntryToInjection(entry: TavernBookEntry): PromptInjection.RegexInjection {
    return PromptInjection.RegexInjection(
        id = Uuid.random(),
        name = entry.comment.ifEmpty { entry.keys.firstOrNull() ?: "Entry ${entry.id}" },
        enabled = !entry.disable,
        priority = entry.priority,
        position = mapTavernPosition(entry.position),
        injectDepth = entry.depth,
        content = entry.content,
        role = mapTavernRole(entry.role),
        keywords = entry.keys,
        secondaryKeys = entry.secondaryKeys,
        useRegex = entry.useRegex,
        caseSensitive = entry.caseSensitive,
        matchWholeWords = entry.matchWholeWords,
        excludeRecursion = entry.excludeRecursion,
        preventRecursion = entry.preventRecursion,
        delayUntilRecursion = entry.delayUntilRecursion,
        scanDepth = entry.scanDepth,
        constantActive = entry.constant,
        selective = entry.selective,
        selectiveLogic = mapSelectiveLogic(entry.selectiveLogic),
        group = entry.group,
        probability = entry.probability,
        sticky = entry.sticky,
        cooldown = entry.cooldown,
        delay = entry.delay,
        groupWeight = entry.groupWeight,
        groupOverride = entry.groupOverride,
        useProbability = entry.useProbability,
        inclusionGroup = entry.inclusionGroup,
        useGroupScoring = entry.useGroupScoring,
        groupPriority = entry.groupPriority,
        automationId = entry.automationId,
        displayIndex = entry.displayIndex,
        displayPosition = entry.displayPosition,
        triggers = entry.triggers,
        matchPersonaDescription = entry.matchPersonaDescription,
        matchCharacterDescription = entry.matchCharacterDescription,
        matchCharacterPersonality = entry.matchCharacterPersonality,
        matchCharacterDepthPrompt = entry.matchCharacterDepthPrompt,
        matchScenario = entry.matchScenario,
        matchCreatorNotes = entry.matchCreatorNotes,
        ignoreBudget = entry.ignoreBudget,
        outletName = entry.outletName,
        vectorized = if (entry.extensionsRaw.isBlank()) false else runCatching {
            Json.parseToJsonElement(entry.extensionsRaw).jsonObjectSafe()?.get("vectorized").boolSafe()
        }.getOrNull() ?: false,
    )
}

internal fun mapTavernPosition(pos: Int): InjectionPosition = when (pos) {
    0 -> InjectionPosition.BEFORE_CHARACTER    // 官方 before_char：主提示之后、角色卡之前
    1 -> InjectionPosition.AFTER_CHARACTER     // 官方 after_char：角色卡之后
    2 -> InjectionPosition.AUTHOR_NOTE        // 跟随用户 AN 位置设置
    3 -> InjectionPosition.AUTHOR_NOTE        // 官方 ANBottom（作者备注下方），本地跟随 AN 位置
    4 -> InjectionPosition.AT_DEPTH
    5 -> InjectionPosition.EM_TOP             // 官方 EMTop：示例消息之前
    6 -> InjectionPosition.EM_BOTTOM          // 官方 EMBottom：示例消息之后
    7 -> InjectionPosition.OUTLET
    else -> InjectionPosition.AFTER_CHARACTER
}

internal fun mapTavernRole(role: String): me.rerere.ai.core.MessageRole = when (role.lowercase()) {
    "user", "1" -> me.rerere.ai.core.MessageRole.USER
    "assistant", "2" -> me.rerere.ai.core.MessageRole.ASSISTANT
    else -> me.rerere.ai.core.MessageRole.SYSTEM   // 官方世界书/深度提示默认 system
}

/** 映射酒馆 selectiveLogic Int 到 SelectiveLogic 枚举（官方 world_info_logic：0=AND_ANY 1=NOT_ALL 2=NOT_ANY 3=AND_ALL） */
internal fun mapSelectiveLogic(logic: Int): SelectiveLogic = when (logic) {
    0 -> SelectiveLogic.AND_ANY
    1 -> SelectiveLogic.NOT_ALL
    2 -> SelectiveLogic.NOT_ANY
    3 -> SelectiveLogic.AND_ALL
    else -> SelectiveLogic.AND_ANY
}

/** 反向转换：RegexInjection → TavernBookEntry（内嵌书编辑/导出用） */
internal fun injectionToTavernEntry(
    injection: PromptInjection.RegexInjection,
    template: TavernBookEntry,
): TavernBookEntry {
    return template.copy(
        keys = injection.keywords,
        secondaryKeys = injection.secondaryKeys,
        content = injection.content,
        comment = injection.name,
        constant = injection.constantActive,
        selective = injection.selective,
        selectiveLogic = when (injection.selectiveLogic) {
            SelectiveLogic.AND_ANY -> 0
            SelectiveLogic.NOT_ALL -> 1
            SelectiveLogic.NOT_ANY -> 2
            SelectiveLogic.AND_ALL -> 3
            // 官方无 OR_ANY；本地遗留条目导出时按最接近的 AND_ANY 处理
            SelectiveLogic.OR_ANY -> 0
        },
        group = injection.group,
        position = mapInjectionToPosition(injection.position),
        priority = injection.priority,
        disable = !injection.enabled,
        caseSensitive = injection.caseSensitive,
        matchWholeWords = injection.matchWholeWords,
        excludeRecursion = injection.excludeRecursion,
        preventRecursion = injection.preventRecursion,
        delayUntilRecursion = injection.delayUntilRecursion,
        useRegex = injection.useRegex,
        probability = injection.probability,
        sticky = injection.sticky,
        cooldown = injection.cooldown,
        delay = injection.delay,
        depth = injection.injectDepth,
        scanDepth = injection.scanDepth,
        role = when (injection.role) {
            me.rerere.ai.core.MessageRole.USER -> "user"
            me.rerere.ai.core.MessageRole.ASSISTANT -> "assistant"
            else -> "system"
        },
        groupWeight = injection.groupWeight,
        groupOverride = injection.groupOverride,
        useProbability = injection.useProbability,
        inclusionGroup = injection.inclusionGroup,
        useGroupScoring = injection.useGroupScoring,
        groupPriority = injection.groupPriority,
        automationId = injection.automationId,
        displayIndex = injection.displayIndex,
        displayPosition = injection.displayPosition,
        triggers = injection.triggers,
        matchPersonaDescription = injection.matchPersonaDescription,
        matchCharacterDescription = injection.matchCharacterDescription,
        matchCharacterPersonality = injection.matchCharacterPersonality,
        matchCharacterDepthPrompt = injection.matchCharacterDepthPrompt,
        matchScenario = injection.matchScenario,
        matchCreatorNotes = injection.matchCreatorNotes,
        ignoreBudget = injection.ignoreBudget,
        outletName = injection.outletName,
        extensionsRaw = if (injection.vectorized) """{"vectorized":true}""" else "",
    )
}

/** 反向映射 InjectionPosition → 酒馆 position 数字 */
private fun mapInjectionToPosition(pos: InjectionPosition): Int = when (pos) {
    InjectionPosition.BEFORE_CHARACTER -> 0
    InjectionPosition.AFTER_CHARACTER -> 1
    InjectionPosition.BEFORE_SYSTEM_PROMPT -> 0
    InjectionPosition.AFTER_SYSTEM_PROMPT -> 1
    InjectionPosition.TOP_OF_CHAT -> 2
    InjectionPosition.BOTTOM_OF_CHAT -> 3
    InjectionPosition.AT_DEPTH -> 4
    InjectionPosition.AUTHOR_NOTE, InjectionPosition.BEFORE_AUTHOR_NOTE -> 2
    InjectionPosition.AFTER_AUTHOR_NOTE -> 3
    // 本地扩展位置写入官方枚举时落到最接近的出口（outlet=7）
    InjectionPosition.ANTAGONIZE, InjectionPosition.AFTER_DIALOG, InjectionPosition.OUTLET -> 7
    InjectionPosition.EM_TOP -> 5
    InjectionPosition.EM_BOTTOM -> 6
}

/**
 * 构建 system prompt — 只使用卡片原始的 system_prompt 字段，不拍平其他字段
 * 其他字段（description/personality/scenario/mes_example）由上下文模板展开
 * phi/creator_notes 由独立的注入系统处理
 */
private fun buildTavernSystemPrompt(d: TavernCharacterData): String {
    return d.systemPrompt.ifBlank { "" }
}

/**
 * 构建 presetMessages — 默认只使用 first_mes，alternate_greetings 由角色卡 UI 选择
 * 用户在角色卡页面点「使用此开场白」时替换 presetMessages
 * mergeGreetings 为 true 时（导入勾选「合并开场白」），把 first_mes 与所有
 * alternate_greetings 作为同一对话的连续多条消息导入
 */
private fun buildPresetMessages(d: TavernCharacterData, mergeGreetings: Boolean = false): List<UIMessage> {
    val messages = mutableListOf<UIMessage>()
    if (d.firstMessage.isNotBlank()) {
        messages.add(UIMessage.assistant(d.firstMessage))
    }
    if (mergeGreetings) {
        d.alternateGreetings.filter { it.isNotBlank() }.forEach { greeting ->
            messages.add(UIMessage.assistant(greeting))
        }
    }
    return messages
}

/**
 * 从角色卡 extensions.regex_scripts 提取正则脚本。
 *
 * 官方把前端卡的 HTML 挂在正则脚本的 replaceString 上，由渲染阶段执行；
 * 解析复用 [SillyTavernRegexImporter]（与用户手动导入正则脚本走同一条路径）。
 */
private fun extractCardRegexScripts(tavData: TavernCharacterData): List<AssistantRegex> {
    val raw = tavData.extensionsRaw.ifBlank { return emptyList() }
    val extensions = runCatching {
        lenientCardJson.parseToJsonElement(raw) as? JsonObject
    }.getOrNull() ?: return emptyList()
    val scripts = extensions["regex_scripts"] as? JsonArray ?: return emptyList()
    if (scripts.isEmpty()) return emptyList()
    return SillyTavernRegexImporter.parse(scripts.toString())
}

/** 限制前端 HTML 嗅探扫描量，避免超大世界书/超长文本阻塞解析 */
private const val MAX_FRONTEND_SCAN_TEXT_CHARS = 256 * 1024
private const val MAX_FRONTEND_SCAN_BOOK_ENTRIES = 120

private fun textHasFrontendCard(text: String): Boolean {
    if (text.isBlank()) return false
    if (text.contains("<html", ignoreCase = true) ||
        text.contains("<head", ignoreCase = true) ||
        text.contains("<body", ignoreCase = true)
    ) {
        return true
    }
    if (text.length > MAX_FRONTEND_SCAN_TEXT_CHARS) return false
    return findFencedHtmlDocument(text) != null || splitCardSegments(text).any { it.first }
}

internal fun detectFrontendCard(
    assistant: Assistant,
    lorebooks: List<Lorebook>,
): Boolean {
    if (assistant.hasFrontendCardContent()) return true
    var scanned = 0
    for (book in lorebooks) {
        for (entry in book.entries) {
            if (scanned >= MAX_FRONTEND_SCAN_BOOK_ENTRIES) return false
            scanned++
            if (textHasFrontendCard(entry.content)) return true
        }
    }
    return false
}

// 助手是否含前端卡内容：导入时置位，渲染时兜底（旧助手不会被追溯置位）

fun Assistant.hasFrontendCardContent(): Boolean {
    val texts = buildList {
        add(systemPrompt)
        presetMessages.forEach { message ->
            message.parts.filterIsInstance<me.rerere.ai.ui.UIMessagePart.Text>().forEach { add(it.text) }
        }
    }
    return texts.any(::textHasFrontendCard)
}

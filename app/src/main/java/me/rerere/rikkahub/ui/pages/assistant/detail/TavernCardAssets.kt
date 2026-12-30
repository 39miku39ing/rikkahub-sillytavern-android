package me.rerere.rikkahub.ui.pages.assistant.detail

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.core.net.toFile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.model.TavernAsset
import me.rerere.rikkahub.data.st.expressions.ExpressionLabels
import me.rerere.rikkahub.data.st.expressions.SpriteRepository
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import kotlin.uuid.Uuid

/**
 * 在不切换外层 dispatcher 的不可取消作用域中切到 [dispatcher] 执行清理，
 * 确保即使清理期间父协程被取消，切回调用方 dispatcher 时也不会因 prompt cancellation 吞掉或覆盖原始异常。
 */
internal suspend fun <T> withCleanupIo(
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    block: suspend () -> T,
): T = withContext(NonCancellable) {
    withContext(dispatcher) {
        block()
    }
}

/**
 * 统一清理暂存目录：无论是 `deleteRecursively()` 返回 `false` 还是抛出安全/IO 异常，
 * 都不会覆盖 [primaryError] 或导致已提交导入误报失败。
 */
internal fun cleanupStageDir(
    dir: File,
    primaryError: Throwable? = null,
) {
    try {
        if (dir.exists() && !dir.deleteRecursively()) {
            throw IOException("Failed to clean staging directory: ${dir.name}")
        }
    } catch (e: Exception) {
        if (primaryError != null && primaryError !== e) {
            primaryError.addSuppressed(e)
        } else {
            runCatching { Log.w("TavernStageCleanup", "Failed to clean staging directory: ${dir.name}", e) }
        }
    }
}

/**
 * 删除聊天文件并核查物理文件删除结果（补齐 `FilesManager.deleteChatFiles` 内部忽略 `file.delete()` 返回值的问题）。
 * 注：数据库记录由 `FilesManager.deleteChatFiles` 异步清理，此处仅核查磁盘文件是否已实际删除。
 */
internal fun deleteChatUrisChecked(
    filesManager: FilesManager,
    uris: List<Uri>,
): List<IOException> {
    if (uris.isEmpty()) return emptyList()
    val failures = ArrayList<IOException>()
    try {
        filesManager.deleteChatFiles(uris)
    } catch (e: Exception) {
        failures.add(if (e is IOException) e else IOException("Failed to delete chat files", e))
    }
    for (uri in uris) {
        if (uri.scheme.equals("file", ignoreCase = true)) {
            try {
                val file = uri.toFile()
                if (file.exists() && !file.delete()) {
                    failures.add(IOException("Failed to delete chat file: ${file.name}"))
                }
            } catch (e: Exception) {
                failures.add(if (e is IOException) e else IOException("Failed to verify chat file deletion", e))
            }
        }
    }
    return failures
}

/**
 * 单次角色卡导入的共享补偿式文件事务：
 * - 按创建先后顺序统一登记本次导入创建的普通文件与聊天文件 URI（覆盖 PNG 预存头像、Commit C CHARX 资产、主图标、Commit B 内嵌资产）；
 * - 失败或协程取消时，通过 [withCleanupIo] 按严格全局创建逆序执行补偿回滚，
 *   并把每个删除失败（含聊天文件）作为 suppressed exception 附着到原始异常（或记入日志），绝不静默丢弃也不覆盖主异常。
 *
 * 注：本事务为单文件暂存发布 + 本次导入补偿回滚，不等同于跨目录/跨数据库/跨进程崩溃的一次性原子提交。
 */
internal class TavernImportTransaction {

    internal sealed interface OwnedArtifact {
        data class LocalFile(val file: File) : OwnedArtifact
        data class ChatUri(val uri: Uri) : OwnedArtifact
    }

    private val artifacts = ArrayList<OwnedArtifact>()
    private var committed = false

    val filesSnapshot: List<File>
        get() = artifacts.filterIsInstance<OwnedArtifact.LocalFile>().map { it.file }

    val chatUrisSnapshot: List<Uri>
        get() = artifacts.filterIsInstance<OwnedArtifact.ChatUri>().map { it.uri }

    fun registerFile(file: File) {
        artifacts.add(OwnedArtifact.LocalFile(file))
    }

    fun registerChatUri(uri: Uri) {
        artifacts.add(OwnedArtifact.ChatUri(uri))
    }

    fun commit() {
        committed = true
    }

    fun isCommitted(): Boolean = committed

    /** 同步逆序回滚本次创建的普通文件（供无挂起纯目录工具或测试使用）。 */
    fun rollbackFilesSync(
        primaryError: Throwable? = null,
        deleteFile: (File) -> Boolean = { it.delete() },
    ) {
        if (committed) return
        val pending = artifacts.filterIsInstance<OwnedArtifact.LocalFile>().asReversed().toList()
        artifacts.removeAll { it is OwnedArtifact.LocalFile }
        for (item in pending) {
            try {
                if (item.file.exists() && !deleteFile(item.file)) {
                    recordCleanupFailure(primaryError, IOException("Failed to delete imported asset: ${item.file.name}"))
                }
            } catch (cleanupError: Exception) {
                recordCleanupFailure(primaryError, cleanupError)
            }
        }
    }

    /** 不可取消、不阻塞主线程且保留原始异常的严格全局逆序补偿回滚。 */
    suspend fun rollback(
        primaryError: Throwable? = null,
        deleteChatUri: suspend (Uri) -> List<IOException> = { emptyList() },
        deleteFile: (File) -> Boolean = { it.delete() },
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) {
        if (committed) return
        val pending = artifacts.asReversed().toList()
        artifacts.clear()
        if (pending.isEmpty()) return

        withCleanupIo(ioDispatcher) {
            for (item in pending) {
                when (item) {
                    is OwnedArtifact.ChatUri -> {
                        try {
                            val failures = deleteChatUri(item.uri)
                            for (err in failures) {
                                recordCleanupFailure(primaryError, err)
                            }
                        } catch (cleanupError: Exception) {
                            recordCleanupFailure(primaryError, cleanupError)
                        }
                    }
                    is OwnedArtifact.LocalFile -> {
                        try {
                            if (item.file.exists() && !deleteFile(item.file)) {
                                recordCleanupFailure(
                                    primaryError,
                                    IOException("Failed to delete imported asset: ${item.file.name}"),
                                )
                            }
                        } catch (cleanupError: Exception) {
                            recordCleanupFailure(primaryError, cleanupError)
                        }
                    }
                }
            }
        }
    }

    private fun recordCleanupFailure(primaryError: Throwable?, cleanupError: Throwable) {
        if (primaryError != null && primaryError !== cleanupError) {
            primaryError.addSuppressed(cleanupError)
        } else {
            runCatching { Log.w(TAG, "Import rollback cleanup error: ${cleanupError.message}") }
        }
    }

    private companion object {
        private const val TAG = "TavernImportTx"
    }
}

/**
 * V3 角色卡内嵌资产落盘与 DataStore 瘦身：
 * - `decodeBoundedDataUri` 直接按原串下标分块有界解码（零整串复制，不吞 OOM）；
 * - 格式校验区分：头部魔数嗅探 + `inJustDecodeBounds=true` 边界尺寸读取（≤4096×4096 / ≤16MP），
 *   边界尺寸通过不等同于全像素解码成功；AVIF 依赖 Android 12+（API 31+）平台解码器，低版本读取不到有效尺寸时自动跳过并上报；
 * - 单文件同文件系统暂存发布（`renameTo`）+ [TavernImportTransaction] 补偿式逆序回滚；
 * - 只清理派生的 `extensions` 映射，保留导出所需的 `extensionsRaw`；
 * - 超限或异常资产返回结构化 [OffloadResult.skippedAssets] 明确提示用户，不静默丢数据。
 */
internal object TavernCardAssetOffloader {

    private const val TAG = "TavernCardAssets"

    const val EMBEDDED_ASSET_PREFIX = "embedded://assets/"
    const val INLINE_DATA_URI_OFFLOAD_THRESHOLD = 4 * 1024
    const val EXTENSIONS_DATA_URI_STRIP_THRESHOLD = 64 * 1024
    const val MAX_INLINE_DATA_ASSETS = 64
    const val MAX_SINGLE_ASSET_BYTES = 8 * 1024 * 1024
    const val MAX_TOTAL_ASSET_BYTES = 32 * 1024 * 1024
    const val MAX_IMAGE_DIMENSION = 4096
    const val MAX_IMAGE_PIXELS = 16_777_216L // 16 MP
    private const val MAX_JSON_RECURSION_DEPTH = 32
    private const val BASE64_CHUNK_CHARS = 16 * 1024 // 必须是 4 的倍数

    private val lenientJson = Json {
        isLenient = true
        ignoreUnknownKeys = true
    }

    internal val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "avif")
    internal val AUDIO_EXTENSIONS = setOf("mp3", "ogg", "wav")

    // 可原样随独立角色卡导出，无需查找包内文件。data: 另走内嵌资产校验。
    internal fun isExternalOrDefaultUri(uri: String): Boolean =
        uri.startsWith("https://", true) || uri.startsWith("http://", true) || uri.startsWith("ccdefault:", true)

    data class DecodedDataUri(
        val bytes: ByteArray,
        val mime: String,
        val ext: String,
    )

    data class OffloadDirsResult(
        val assets: List<TavernAsset>,
        val offloadedDigests: Set<String>,
        val skippedAssets: List<String>,
        val committedFiles: List<File>,
    )

    data class OffloadResult(
        val assistant: Assistant,
        val skippedAssets: List<String>,
    )

    /**
     * 原串下标扫描 + 分块有界 Base64 解码：
     * - 不对 payload 调用 `substring` 复制整串；
     * - 先统计有效字符与尾部 `=` padding 精确估算字节数，超限立刻拒绝；
     * - 仅捕获 [IllegalArgumentException]，绝不吞 `OutOfMemoryError`。
     */
    fun decodeBoundedDataUri(
        uri: String,
        maxBytes: Int = MAX_SINGLE_ASSET_BYTES,
    ): DecodedDataUri? {
        if (maxBytes <= 0 || !uri.startsWith("data:", ignoreCase = true)) return null
        val comma = uri.indexOf(',')
        if (comma <= 4 || comma > 128 || comma >= uri.length - 1) return null
        val meta = uri.substring(5, comma)
        if (!meta.contains("base64", ignoreCase = true)) return null
        val mime = meta.substringBefore(';').trim().lowercase()
        val declaredExt = mimeToExt(mime) ?: "bin"

        val payloadStart = comma + 1
        val maxAllowedChars = ((maxBytes.toLong() + 2L) / 3L) * 4L + 4L
        var nonWsCount = 0L
        var trailingPad = 0
        var seenPad = false
        for (i in payloadStart until uri.length) {
            val ch = uri[i]
            if (ch.isWhitespace()) continue
            nonWsCount++
            if (nonWsCount > maxAllowedChars) return null
            if (ch == '=') {
                seenPad = true
                trailingPad++
                if (trailingPad > 2) return null
            } else if (seenPad) {
                return null // 非法中间 padding
            }
        }
        if (nonWsCount == 0L) return null
        val mod = (nonWsCount % 4L).toInt()
        if (mod == 1) return null
        val paddedLen = if (mod == 0) nonWsCount else nonWsCount + (4 - mod)
        val effectivePad = trailingPad + (if (mod == 0) 0 else (4 - mod))
        val exactExpectedBytes = (paddedLen / 4L) * 3L - effectivePad.toLong()
        if (exactExpectedBytes <= 0L || exactExpectedBytes > maxBytes.toLong()) return null

        val decoder = Base64.getDecoder()
        val out = ByteArrayOutputStream(minOf(exactExpectedBytes.toInt(), 64 * 1024))
        val chunkBuf = ByteArray(BASE64_CHUNK_CHARS)
        var chunkPos = 0

        try {
            for (i in payloadStart until uri.length) {
                val ch = uri[i]
                if (ch.isWhitespace()) continue
                val mapped: Byte = when (ch) {
                    '-' -> '+'.code.toByte()
                    '_' -> '/'.code.toByte()
                    else -> {
                        if (ch.code > 0x7F) return null
                        ch.code.toByte()
                    }
                }
                chunkBuf[chunkPos++] = mapped
                if (chunkPos == BASE64_CHUNK_CHARS) {
                    val decoded = decoder.decode(chunkBuf)
                    if (out.size() + decoded.size > maxBytes) return null
                    out.write(decoded)
                    chunkPos = 0
                }
            }
            if (chunkPos > 0) {
                val remMod = chunkPos % 4
                val finalLen = if (remMod == 0) chunkPos else chunkPos + (4 - remMod)
                val tail = ByteArray(finalLen)
                System.arraycopy(chunkBuf, 0, tail, 0, chunkPos)
                for (p in chunkPos until finalLen) {
                    tail[p] = '='.code.toByte()
                }
                val decoded = decoder.decode(tail)
                if (out.size() + decoded.size > maxBytes) return null
                out.write(decoded)
            }
        } catch (_: IllegalArgumentException) {
            return null
        }

        val bytes = out.toByteArray()
        if (bytes.isEmpty() || bytes.size > maxBytes) return null
        val sniffed = sniffImageExt(bytes)
        val finalExt = sniffed ?: declaredExt
        val finalMime = if (sniffed != null) extToMime(sniffed) else mime.ifBlank { extToMime(finalExt) }
        return DecodedDataUri(bytes = bytes, mime = finalMime, ext = finalExt)
    }

    /** 根据文件头魔数嗅探真实图片格式（PNG / JPEG / WebP / GIF / BMP / AVIF）。 */
    fun sniffImageExt(bytes: ByteArray, length: Int = bytes.size): String? {
        val len = minOf(bytes.size, length)
        if (len >= 8 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() && bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() && bytes[7] == 0x0A.toByte()
        ) return "png"
        if (len >= 3 &&
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        ) return "jpg"
        if (len >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) return "webp"
        if (len >= 6 &&
            bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == '8'.code.toByte() &&
            (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte()) &&
            bytes[5] == 'a'.code.toByte()
        ) return "gif"
        if (len >= 2 &&
            bytes[0] == 'B'.code.toByte() && bytes[1] == 'M'.code.toByte()
        ) return "bmp"
        if (len >= 12 &&
            bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
            bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte() &&
            bytes[8] == 'a'.code.toByte() && bytes[9] == 'v'.code.toByte() &&
            bytes[10] == 'i'.code.toByte() && (bytes[11] == 'f'.code.toByte() || bytes[11] == 's'.code.toByte())
        ) return "avif"
        return null
    }

    /** 根据文件头魔数嗅探真实音频格式（OGG / WAV / MP3）。 */
    fun sniffAudioExt(bytes: ByteArray, length: Int = bytes.size): String? {
        val len = minOf(bytes.size, length)
        if (len >= 4 &&
            bytes[0] == 'O'.code.toByte() && bytes[1] == 'g'.code.toByte() &&
            bytes[2] == 'g'.code.toByte() && bytes[3] == 'S'.code.toByte()
        ) return "ogg"
        if (len >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'A'.code.toByte() &&
            bytes[10] == 'V'.code.toByte() && bytes[11] == 'E'.code.toByte()
        ) return "wav"
        if (len >= 3 &&
            bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()
        ) return "mp3"
        if (len >= 2 &&
            bytes[0] == 0xFF.toByte() && ((bytes[1].toInt() and 0xE0) == 0xE0)
        ) return "mp3"
        return null
    }

    /** 仅解码边界尺寸（`inJustDecodeBounds = true`），绝不分配像素内存；不等同于全图完整解码验证。 */
    fun isImageBoundsSafe(bytes: ByteArray, ext: String): Boolean {
        val actualExt = sniffImageExt(bytes)
        val isImage = actualExt != null || ext.lowercase() in IMAGE_EXTENSIONS
        if (!isImage) return true
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        return try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            val w = opts.outWidth
            val h = opts.outHeight
            w > 0 && h > 0 &&
                w <= MAX_IMAGE_DIMENSION &&
                h <= MAX_IMAGE_DIMENSION &&
                w.toLong() * h.toLong() <= MAX_IMAGE_PIXELS
        } catch (_: Exception) {
            false
        }
    }

    /** 基于文件仅解码边界尺寸（`inJustDecodeBounds = true`），避免大文件整块进内存。 */
    fun isImageFileBoundsSafe(file: File, ext: String): Boolean {
        if (ext.lowercase() !in IMAGE_EXTENSIONS) return true
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        return try {
            BitmapFactory.decodeFile(file.absolutePath, opts)
            val w = opts.outWidth
            val h = opts.outHeight
            w > 0 && h > 0 &&
                w <= MAX_IMAGE_DIMENSION &&
                h <= MAX_IMAGE_DIMENSION &&
                w.toLong() * h.toLong() <= MAX_IMAGE_PIXELS
        } catch (_: Exception) {
            false
        }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = CharArray(digest.size * 2)
        val digits = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex)
    }

    /**
     * 递归清理 `JsonElement` 中**与 [duplicateDigests] 匹配**的超大 `data:...;base64,...` 重复串：
     * - 未匹配（即扩展内独有的资产）完整保留，绝不误删；
     * - 未发生任何改动时原样返回，不触发无意义重序列化；
     * - 限制递归深度 ≤ [MAX_JSON_RECURSION_DEPTH]。
     */
    fun stripDuplicateDataUris(
        element: JsonElement,
        duplicateDigests: Set<String>,
        thresholdChars: Int = EXTENSIONS_DATA_URI_STRIP_THRESHOLD,
        depth: Int = 0,
    ): JsonElement {
        if (duplicateDigests.isEmpty() || depth > MAX_JSON_RECURSION_DEPTH) return element
        return when (element) {
            is JsonObject -> {
                var changed = false
                val mapped = LinkedHashMap<String, JsonElement>(element.size)
                for ((k, v) in element) {
                    val next = stripDuplicateDataUris(v, duplicateDigests, thresholdChars, depth + 1)
                    if (next !== v) changed = true
                    mapped[k] = next
                }
                if (changed) JsonObject(mapped) else element
            }
            is JsonArray -> {
                var changed = false
                val mapped = ArrayList<JsonElement>(element.size)
                for (item in element) {
                    val next = stripDuplicateDataUris(item, duplicateDigests, thresholdChars, depth + 1)
                    if (next !== item) changed = true
                    mapped.add(next)
                }
                if (changed) JsonArray(mapped) else element
            }
            is JsonPrimitive -> {
                val str = if (element.isString) element.contentOrNull else null
                if (str != null && isOversizedBase64DataUri(str, thresholdChars)) {
                    val decoded = decodeBoundedDataUri(str, MAX_SINGLE_ASSET_BYTES)
                    if (decoded != null && sha256Hex(decoded.bytes) in duplicateDigests) {
                        JsonPrimitive("")
                    } else {
                        element
                    }
                } else {
                    element
                }
            }
        }
    }

    fun isOversizedBase64DataUri(value: String, thresholdChars: Int = EXTENSIONS_DATA_URI_STRIP_THRESHOLD): Boolean {
        if (value.length <= thresholdChars) return false
        if (!value.startsWith("data:", ignoreCase = true)) return false
        val comma = value.indexOf(',')
        if (comma <= 4 || comma > 128) return false
        return value.substring(5, comma).contains("base64", ignoreCase = true)
    }

    /** 未知扩展可能依赖原位置的 data URI；只有原始 JSON 可供导出时才精简派生映射。 */
    fun slimDuplicateAssistantExtensions(
        assistant: Assistant,
        offloadedDigests: Set<String>,
        thresholdChars: Int = EXTENSIONS_DATA_URI_STRIP_THRESHOLD,
    ): Assistant {
        if (offloadedDigests.isEmpty()) return assistant
        val tav = assistant.tavernData ?: return assistant
        if (tav.extensionsRaw.isBlank()) return assistant

        var mapChanged = false
        val cleanedMap = tav.extensions.mapValues { (_, v) ->
            if (v.length <= thresholdChars || !v.contains("data:", ignoreCase = true) || !v.contains(";base64,", ignoreCase = true)) {
                v
            } else if (isOversizedBase64DataUri(v, thresholdChars)) {
                val decoded = decodeBoundedDataUri(v, MAX_SINGLE_ASSET_BYTES)
                if (decoded != null && sha256Hex(decoded.bytes) in offloadedDigests) {
                    mapChanged = true
                    ""
                } else {
                    v
                }
            } else if (v.trimStart().startsWith("{") || v.trimStart().startsWith("[")) {
                try {
                    val parsed = lenientJson.parseToJsonElement(v)
                    val cleaned = stripDuplicateDataUris(parsed, offloadedDigests, thresholdChars)
                    if (cleaned !== parsed) {
                        mapChanged = true
                        cleaned.toString()
                    } else {
                        v
                    }
                } catch (_: Exception) {
                    v
                }
            } else {
                v
            }
        }
        if (!mapChanged) return assistant
        return assistant.copy(tavernData = tav.copy(extensions = cleanedMap))
    }

    internal fun mainAssetIndex(assets: List<TavernAsset>, type: String): Int {
        var first = -1
        for ((index, asset) in assets.withIndex()) {
            if (!asset.type.trim().equals(type, true) || asset.uri.isBlank()) continue
            if (asset.name.trim().equals("main", true)) return index
            if (first < 0) first = index
        }
        return first
    }

    // 导出回填后的 URI 也使用此规则，避免重导时超过落盘数量限制。
    internal class InlineAssetPlan(private val assets: List<TavernAsset>) {
        val icon = mainAssetIndex(assets, "icon")
        private val background = mainAssetIndex(assets, "background")

        fun needsFile(index: Int, uri: String = assets[index].uri): Boolean =
            uri.startsWith("data:", true) && (index == icon || index == background ||
                uri.length > INLINE_DATA_URI_OFFLOAD_THRESHOLD ||
                assets[index].type.trim().lowercase() in setOf("emotion", "expression", "sprite"))
    }

    /**
     * 核心纯目录补偿式落盘（支持 JVM 单元测试传入自定义目录、共享事务、边界校验器、取消探针与移动钩子）：
     * - 若传入外层 [transaction]，新建文件实时登记到 [transaction]，回滚责任归外层统一管理；
     * - 未传入 [transaction] 时，内部创建局部事务并在异常时逆序补偿回滚。
     */
    internal fun offloadDataUriAssetsToDirs(
        assets: List<TavernAsset>,
        stageDir: File,
        targetCharxDir: File,
        targetSpriteDir: File,
        transaction: TavernImportTransaction? = null,
        imageBoundsChecker: (ByteArray, String) -> Boolean = ::isImageBoundsSafe,
        checkActive: () -> Unit = {},
        moveFile: (File, File) -> Unit = ::atomicMoveOrCopy,
        onMainIconBytes: ((ByteArray, String) -> Unit)? = null,
    ): OffloadDirsResult {
        if (assets.isEmpty()) {
            return OffloadDirsResult(assets, emptySet(), emptyList(), emptyList())
        }
        val plan = InlineAssetPlan(assets)
        if (assets.indices.none { plan.needsFile(it) }) {
            return OffloadDirsResult(assets, emptySet(), emptyList(), emptyList())
        }

        ensureDirectory(stageDir)
        val localTx = if (transaction == null) TavernImportTransaction() else null
        val activeTx = transaction ?: localTx!!
        val createdHere = ArrayList<File>()
        var failure: Throwable? = null
        try {
            val usedCharxNames = targetCharxDir.list().orEmpty().mapTo(HashSet()) { it.lowercase() }
            val usedSpriteNames = targetSpriteDir.list().orEmpty().mapTo(HashSet()) { it.lowercase() }
            val stagedCharx = ArrayList<Pair<File, String>>()
            val stagedSprites = ArrayList<Pair<File, String>>()
            val offloadedDigests = HashSet<String>()
            val skippedAssets = ArrayList<String>()

            var offloadedCount = 0
            var totalDecodedBytes = 0L
            var mainIconCaptured = false
            var stageSeq = 0

            val updatedAssets = assets.mapIndexedNotNull { index, asset ->
                checkActive()
                val uri = asset.uri
                if (!plan.needsFile(index)) {
                    return@mapIndexedNotNull asset
                }
                val labelForReport = asset.name.ifBlank { "${asset.type.ifBlank { "asset" }}#$index" }

                if (offloadedCount >= MAX_INLINE_DATA_ASSETS || totalDecodedBytes >= MAX_TOTAL_ASSET_BYTES) {
                    skippedAssets.add(labelForReport)
                    return@mapIndexedNotNull null
                }

                val remaining = (MAX_TOTAL_ASSET_BYTES - totalDecodedBytes)
                    .coerceAtMost(MAX_SINGLE_ASSET_BYTES.toLong())
                    .toInt()
                val decoded = decodeBoundedDataUri(uri, maxBytes = remaining)
                if (decoded == null) {
                    skippedAssets.add(labelForReport)
                    return@mapIndexedNotNull null
                }

                val declaredSafeExt = asset.ext.lowercase()
                    .takeIf { it.isNotBlank() && it.all(Char::isLetterOrDigit) && it.length <= 8 }
                val sniffedExt = sniffImageExt(decoded.bytes)
                val ext = sniffedExt ?: declaredSafeExt ?: decoded.ext

                if (!imageBoundsChecker(decoded.bytes, ext)) {
                    skippedAssets.add(labelForReport)
                    return@mapIndexedNotNull null
                }

                totalDecodedBytes += decoded.bytes.size.toLong()
                offloadedCount++
                offloadedDigests.add(sha256Hex(decoded.bytes))

                val baseStem = SpriteRepository.sanitizeAssetStem(
                    asset.name.substringAfterLast('/').substringBeforeLast('.').ifBlank { asset.name }
                ).ifBlank { "asset_$index" }
                val uniqueCharxName = allocateUniqueFileName(baseStem, ext, usedCharxNames)

                val stagedCharxFile = File(stageDir, "c_${stageSeq++}_$uniqueCharxName")
                stagedCharxFile.writeBytes(decoded.bytes)
                stagedCharx.add(stagedCharxFile to uniqueCharxName)

                if (ext in SpriteRepository.SUPPORTED_EXTENSIONS &&
                    isEmotionOrSpriteAsset(asset.type, asset.name)
                ) {
                    val exprLabel = ExpressionLabels.labelFromFileName(asset.name)
                    val spriteStem = exprLabel ?: baseStem
                    val uniqueSpriteName = allocateUniqueFileName(spriteStem, ext, usedSpriteNames)
                    val stagedSpriteFile = File(stageDir, "s_${stageSeq++}_$uniqueSpriteName")
                    stagedSpriteFile.writeBytes(decoded.bytes)
                    stagedSprites.add(stagedSpriteFile to uniqueSpriteName)
                }

                if (!mainIconCaptured && index == plan.icon && ext in IMAGE_EXTENSIONS && onMainIconBytes != null) {
                    mainIconCaptured = true
                    onMainIconBytes(decoded.bytes, ext)
                }

                asset.copy(
                    uri = "$EMBEDDED_ASSET_PREFIX$uniqueCharxName",
                    ext = ext,
                )
            }

            checkActive()
            if (stagedCharx.isNotEmpty()) {
                ensureDirectory(targetCharxDir)
                for ((stagedFile, fileName) in stagedCharx) {
                    checkActive()
                    val dest = File(targetCharxDir, fileName)
                    moveFile(stagedFile, dest)
                    activeTx.registerFile(dest)
                    createdHere.add(dest)
                }
            }
            if (stagedSprites.isNotEmpty()) {
                ensureDirectory(targetSpriteDir)
                for ((stagedFile, spriteName) in stagedSprites) {
                    checkActive()
                    val dest = File(targetSpriteDir, spriteName)
                    moveFile(stagedFile, dest)
                    activeTx.registerFile(dest)
                    createdHere.add(dest)
                }
            }

            localTx?.commit()
            return OffloadDirsResult(
                assets = updatedAssets,
                offloadedDigests = offloadedDigests,
                skippedAssets = skippedAssets,
                committedFiles = createdHere,
            )
        } catch (t: Throwable) {
            failure = t
            localTx?.rollbackFilesSync(primaryError = t)
            throw t
        } finally {
            cleanupStageDir(stageDir, primaryError = failure)
        }
    }

    /**
     * 导入收尾资产瘦身入口（IO 线程执行，支持接入外层共享 [TavernImportTransaction] 统一回滚）：
     * - 显式主图标与背景优先；ccdefault: 保留 PNG 自身。
     */
    suspend fun offloadAndSlimAssistant(
        context: Context,
        assistant: Assistant,
        filesManager: FilesManager,
        transaction: TavernImportTransaction? = null,
    ): OffloadResult = withContext(Dispatchers.IO) {
        val tav = assistant.tavernData ?: return@withContext OffloadResult(assistant, emptyList())
        if (tav.assets.isEmpty()) return@withContext OffloadResult(assistant, emptyList())

        val charxDir = SpriteRepository.charxAssetDir(context, assistant.id)
        val spriteDir = SpriteRepository.spriteDir(context, assistant.id)
        // 暂存目录放在与 charxDir 同一文件系统（filesDir）下，不落入 charx_assets 扫描子树
        val stageDir = File(context.filesDir, ".stage_inline_${Uuid.random()}")
        val ctx = currentCoroutineContext()
        val localTx = if (transaction == null) TavernImportTransaction() else null
        val activeTx = transaction ?: localTx!!
        val icon = tav.assets.getOrNull(mainAssetIndex(tav.assets, "icon"))
        val needsAvatar = assistant.avatar is Avatar.Dummy || icon?.uri?.startsWith("data:", true) == true
        val needsBackground = assistant.background == null && mainAssetIndex(tav.assets, "background") < 0

        var iconBytesPair: Pair<ByteArray, String>? = null
        var failure: Throwable? = null
        try {
            val dirResult = offloadDataUriAssetsToDirs(
                assets = tav.assets,
                stageDir = stageDir,
                targetCharxDir = charxDir,
                targetSpriteDir = spriteDir,
                transaction = activeTx,
                checkActive = { ctx.ensureActive() },
                onMainIconBytes = if (needsAvatar || needsBackground) {
                    { bytes, ext -> iconBytesPair = bytes to ext }
                } else {
                    null
                },
            )

            ctx.ensureActive()
            var result = if (dirResult.assets != tav.assets) {
                assistant.copy(tavernData = tav.copy(assets = dirResult.assets))
            } else {
                assistant
            }

            // 仅清理与已落盘资产内容完全一致的重复 Base64，保留独有扩展资产
            result = slimDuplicateAssistantExtensions(result, dirResult.offloadedDigests)

            // 只使用本次事务实际发布的图片，不把卡片提供的路径直接交给文件系统。
            val background = dirResult.assets.getOrNull(mainAssetIndex(dirResult.assets, "background"))
            if (background != null && background.uri.startsWith(EMBEDDED_ASSET_PREFIX)) {
                val name = background.uri.removePrefix(EMBEDDED_ASSET_PREFIX)
                activeTx.filesSnapshot.firstOrNull {
                    it.parentFile == charxDir && it.name == name && it.extension in IMAGE_EXTENSIONS
                }?.let { result = result.copy(background = Uri.fromFile(it).toString()) }
            }
            if (icon != null && icon.uri.startsWith("https://", true) && assistant.avatar is Avatar.Dummy) {
                result = result.copy(avatar = Avatar.Image(icon.uri))
            }

            val iconPair = iconBytesPair
            if (iconPair != null && (needsAvatar || needsBackground)) {
                val mime = extToMime(iconPair.second)
                val savedUri = filesManager.createChatFilesByByteArrays(
                    byteArrays = listOf(iconPair.first),
                    displayName = "card_icon.${iconPair.second}",
                    mimeType = mime,
                ).firstOrNull()
                if (savedUri != null) {
                    activeTx.registerChatUri(savedUri)
                    ctx.ensureActive()
                    val savedStr = savedUri.toString()
                    result = result.copy(
                        avatar = if (needsAvatar) Avatar.Image(savedStr) else result.avatar,
                        background = if (needsBackground) savedStr else result.background,
                    )
                }
            }

            localTx?.commit()
            OffloadResult(assistant = result, skippedAssets = dirResult.skippedAssets)
        } catch (t: Throwable) {
            failure = t
            localTx?.rollback(
                primaryError = t,
                deleteChatUri = { uri -> deleteChatUrisChecked(filesManager, listOf(uri)) },
            )
            throw t
        } finally {
            withCleanupIo {
                cleanupStageDir(stageDir, primaryError = failure)
            }
        }
    }

    internal fun isEmotionOrSpriteAsset(type: String, nameOrPath: String): Boolean {
        val lowerType = type.trim().lowercase()
        if (lowerType == "emotion" || lowerType == "expression" || lowerType == "sprite") return true
        if (lowerType == "icon" || lowerType == "user_icon" || lowerType == "background") return false
        val lowerPath = nameOrPath.replace('\\', '/').lowercase()
        val segments = lowerPath.split('/')
        if (segments.any { it in setOf("emotion", "emotions", "expression", "expressions", "sprite", "sprites") }) {
            return true
        }
        val fileName = lowerPath.substringAfterLast('/')
        return ExpressionLabels.labelFromFileName(fileName) != null
    }

    internal fun ensureDirectory(dir: File) {
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) {
            throw IOException("Failed to create directory: ${dir.name}")
        }
    }

    internal fun atomicMoveOrCopy(src: File, dest: File) {
        if (dest.exists()) {
            throw IOException("Refusing to overwrite existing asset ${dest.name}")
        }
        if (src.renameTo(dest)) return
        val parent = dest.parentFile ?: throw IOException("Missing destination directory")
        val tmp = File(parent, ".tmp_${Uuid.random()}_${dest.name}")
        try {
            src.copyTo(tmp, overwrite = true)
            if (!tmp.isFile || tmp.length() != src.length() || !tmp.renameTo(dest)) {
                throw IOException("Failed to move staged asset to ${dest.name}")
            }
            if (src.exists() && !src.delete()) {
                runCatching { Log.w(TAG, "Failed to delete staged source after copy: ${src.name}") }
            }
        } catch (t: Throwable) {
            if (tmp.exists() && !tmp.delete()) {
                t.addSuppressed(IOException("Failed to delete temp file ${tmp.name}"))
            }
            throw t
        }
    }

    internal fun atomicCopyToNew(src: File, dest: File) {
        if (dest.exists()) {
            throw IOException("Refusing to overwrite existing asset ${dest.name}")
        }
        val parent = dest.parentFile ?: throw IOException("Missing destination directory")
        val tmp = File(parent, ".tmp_${Uuid.random()}_${dest.name}")
        try {
            src.copyTo(tmp, overwrite = true)
            if (!tmp.isFile || tmp.length() != src.length() || !tmp.renameTo(dest)) {
                throw IOException("Failed to copy staged asset to ${dest.name}")
            }
        } catch (t: Throwable) {
            if (tmp.exists() && !tmp.delete()) {
                t.addSuppressed(IOException("Failed to delete temp file ${tmp.name}"))
            }
            throw t
        }
    }

    internal fun allocateUniqueFileName(stem: String, ext: String, usedLower: MutableSet<String>): String {
        var candidate = "$stem.$ext"
        var suffix = 1
        while (!usedLower.add(candidate.lowercase())) {
            candidate = "${stem}_${suffix++}.$ext"
        }
        return candidate
    }

    fun mimeToExt(mime: String): String? = when (mime.lowercase()) {
        "image/png" -> "png"
        "image/jpeg", "image/jpg" -> "jpg"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "image/bmp", "image/x-ms-bmp" -> "bmp"
        "image/avif" -> "avif"
        "audio/mpeg", "audio/mp3" -> "mp3"
        "audio/ogg" -> "ogg"
        "audio/wav" -> "wav"
        else -> null
    }

    fun extToMime(ext: String): String = when (ext.lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        "avif" -> "image/avif"
        "mp3" -> "audio/mpeg"
        "ogg" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> "application/octet-stream"
    }
}

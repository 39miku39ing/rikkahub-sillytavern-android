@file:Suppress("unused")

package me.rerere.rikkahub.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import com.drew.imaging.ImageMetadataReader
import com.drew.imaging.png.PngChunkType
import com.drew.metadata.png.PngDirectory
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import android.util.Base64
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.rikkahub.utils.l10n

/**
 * 图片处理工具类
 * 提供图片压缩、旋转修正、二维码解析等功能
 */
object ImageUtils {

    /**
     * 优化的图片加载方法，避免OOM
     * 1. 先获取图片尺寸
     * 2. 计算合适的采样率
     * 3. 加载压缩后的图片
     * 4. 处理图片旋转
     *
     * @param context Android上下文
     * @param uri 图片URI
     * @param maxSize 最大尺寸限制，默认1024px
     * @return 压缩后的Bitmap，失败返回null
     */
    fun loadOptimizedBitmap(
        context: Context,
        uri: Uri,
        maxSize: Int = 1024
    ): Bitmap? {
        return runCatching {
            // 第一步：获取图片的原始尺寸，不加载到内存
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }

            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                BitmapFactory.decodeStream(inputStream, null, options)
            }

            // 计算合适的采样率
            val sampleSize = calculateInSampleSize(options, maxSize, maxSize)

            // 第二步：使用采样率加载压缩后的图片
            val loadOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565 // 使用RGB_565减少内存占用
            }

            val bitmap = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                BitmapFactory.decodeStream(inputStream, null, loadOptions)
            }

            // 第三步：处理图片旋转（如果需要）
            bitmap?.let { correctImageOrientation(context, uri, it) }
        }.onFailure {
            it.printStackTrace()
        }.getOrNull()
    }

    /**
     * 计算合适的采样率
     *
     * @param options BitmapFactory.Options包含原始图片尺寸信息
     * @param reqWidth 目标宽度
     * @param reqHeight 目标高度
     * @return 采样率（2的幂）
     */
    fun calculateInSampleSize(
        options: BitmapFactory.Options,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        val height = options.outHeight
        val width = options.outWidth
        var inSampleSize = 1

        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2

            // 计算最大的inSampleSize值，该值是2的幂，并且保持高度和宽度都大于请求的高度和宽度
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }

        return inSampleSize
    }

    /**
     * 修正图片旋转
     * 根据EXIF信息自动旋转图片到正确方向
     *
     * @param context Android上下文
     * @param uri 图片URI
     * @param bitmap 原始bitmap
     * @return 旋转后的bitmap
     */
    fun correctImageOrientation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        return runCatching {
            val inputStream = context.contentResolver.openInputStream(uri)
            val exif = inputStream?.let { ExifInterface(it) }
            inputStream?.close()

            val orientation = exif?.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            ) ?: ExifInterface.ORIENTATION_NORMAL

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                else -> return bitmap // 不需要旋转
            }

            val rotatedBitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotatedBitmap != bitmap) {
                bitmap.recycle() // 回收原始bitmap
            }
            rotatedBitmap
        }.onFailure {
            it.printStackTrace()
        }.getOrDefault(bitmap)
    }

    /**
     * 判断 uri 指向的图片是否为 HEIF/HEIC 格式
     * 优先使用 ContentResolver 的 MIME 类型，回退到读取文件头魔数嗅探
     */
    fun isHeifImage(context: Context, uri: Uri): Boolean {
        context.contentResolver.getType(uri)?.lowercase()?.let { mime ->
            if (mime.contains("heic") || mime.contains("heif")) return true
        }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val header = ByteArray(12)
                val read = input.read(header)
                if (read < 12) return@use false
                if (header.copyOfRange(4, 8).toString(Charsets.US_ASCII) != "ftyp") return@use false
                header.copyOfRange(8, 12).toString(Charsets.US_ASCII) in HEIF_BRANDS
            } ?: false
        }.getOrDefault(false)
    }

    /**
     * 将 HEIF/HEIC 图片解码后重编码为 JPEG 写入 [target]
     * 用于规避部分组件（如 UCrop）对 HEIF（尤其 HDR HEIF）解码兼容性不佳的问题
     *
     * @return 转换成功返回 true，失败（如系统无法解码 HEIF）返回 false
     */
    fun convertHeifToJpeg(
        context: Context,
        uri: Uri,
        target: File,
        maxSize: Int = 4096,
        quality: Int = 95,
    ): Boolean = runCatching {
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, boundsOptions)
        }
        val loadOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(boundsOptions, maxSize, maxSize)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, loadOptions)
        } ?: return@runCatching false
        // 将 EXIF 旋转烘焙进像素，输出的 JPEG 不再带方向信息，避免下游二次旋转
        val oriented = correctImageOrientation(context, uri, decoded)
        try {
            target.outputStream().use { output ->
                oriented.compress(Bitmap.CompressFormat.JPEG, quality, output)
            }
            true
        } finally {
            recycleBitmapSafely(oriented)
        }
    }.onFailure {
        it.printStackTrace()
    }.getOrDefault(false)

    private val HEIF_BRANDS = setOf(
        "heic", "heix", "heim", "heis",
        "hevc", "hevx", "hevm", "hevs",
        "mif1", "msf1", "heif",
    )

    /**
     * 从图片中解析二维码
     *
     * @param bitmap 要解析的图片
     * @return 二维码内容，解析失败返回null
     */
    fun decodeQRCodeFromBitmap(bitmap: Bitmap): String? {
        return runCatching {
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

            val source = RGBLuminanceSource(width, height, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))

            val reader = MultiFormatReader()
            val result = reader.decode(binaryBitmap)

            result.text
        }.onFailure {
            it.printStackTrace()
        }.getOrNull()
    }

    /**
     * 从URI加载图片并解析二维码（组合方法）
     *
     * @param context Android上下文
     * @param uri 图片URI
     * @param maxSize 最大尺寸限制，默认1024px
     * @return 二维码内容，解析失败返回null
     */
    fun decodeQRCodeFromUri(
        context: Context,
        uri: Uri,
        maxSize: Int = 1024
    ): String? {
        val bitmap = loadOptimizedBitmap(context, uri, maxSize) ?: return null
        return try {
            decodeQRCodeFromBitmap(bitmap)
        } finally {
            bitmap.recycle() // 确保释放内存
        }
    }

    /**
     * 安全地回收Bitmap内存
     *
     * @param bitmap 要回收的bitmap
     */
    fun recycleBitmapSafely(bitmap: Bitmap?) {
        bitmap?.let {
            if (!it.isRecycled) {
                it.recycle()
            }
        }
    }

    /**
     * 获取图片的基本信息（不加载到内存）
     *
     * @param context Android上下文
     * @param uri 图片URI
     * @return ImageInfo包含宽度、高度、MIME类型等信息
     */
    fun getImageInfo(context: Context, uri: Uri): ImageInfo? {
        return runCatching {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }

            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                BitmapFactory.decodeStream(inputStream, null, options)
            }

            if (options.outWidth > 0 && options.outHeight > 0) {
                ImageInfo(
                    width = options.outWidth,
                    height = options.outHeight,
                    mimeType = options.outMimeType
                )
            } else null
        }.onFailure {
            it.printStackTrace()
        }.getOrNull()
    }

    private const val MAX_PNG_SCAN_BYTES = 64L * 1024 * 1024
    private const val MAX_PNG_TEXT_CHUNK_BYTES = 16 * 1024 * 1024
    private const val MAX_PNG_INFLATE_BYTES = 16 * 1024 * 1024
    private val lenientPngCardJson = Json {
        isLenient = true
        ignoreUnknownKeys = true
    }
    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    /**
     * 流式从 PNG [Uri] 中提取酒馆角色卡 JSON 文本（不将整张大图像素读入内存）：
     * - 支持 `tEXt`、`zTXt`（有界 zlib 解压）与 `iTXt`（压缩/非压缩）；
     * - 优先级对齐 SillyTavern 上游：`ccv3` 优先于 `chara`（且仅在候选确为合法 JSON 对象时生效）；
     * - 兼容 V1（无 `spec` 字段）、V2、V3 角色卡，以及标准/URL-safe/缺 padding Base64 与 UTF-8 BOM；
     * - 严格有界：总扫描 ≤64MiB、单文本块 ≤16MiB、累计解压字节 ≤16MiB（失败不回退），杜绝畸形 chunk 负长度越界/死循环与 OOM。
     */
    fun extractTavernCharacterJson(context: Context, uri: Uri): Result<String> = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            extractTavernCharacterJsonFromStream(stream).getOrThrow()
        } ?: error(l10n("无法读取图片文件", "Unable to read image file"))
    }

    /** 直接从 PNG 字节数组提取解码后的角色卡 JSON 文本（URL 下载等已有 ByteArray 场景）。 */
    fun extractTavernCharacterJsonFromBytes(bytes: ByteArray): Result<String> =
        extractTavernCharacterJsonFromStream(ByteArrayInputStream(bytes))

    /** 流式逐块读取 PNG 并直接返回解码后的 JSON 文本（纯 JVM 实现，便于单元测试）。 */
    fun extractTavernCharacterJsonFromStream(rawInput: InputStream): Result<String> = runCatching {
        val input = if (rawInput is BufferedInputStream) rawInput else BufferedInputStream(rawInput, 16 * 1024)
        val header = ByteArray(8)
        if (!readExact(input, header, 8) || !header.contentEquals(PNG_SIGNATURE)) {
            error(l10n("不是有效的 PNG 图片文件", "Not a valid PNG image file"))
        }

        var scannedBytes = 8L
        val remainingInflateBudget = intArrayOf(MAX_PNG_INFLATE_BYTES)
        var charaFallbackJson: String? = null
        val chunkHeader = ByteArray(8)

        while (scannedBytes + 8L <= MAX_PNG_SCAN_BYTES) {
            if (!readExact(input, chunkHeader, 8)) break
            scannedBytes += 8L

            val length = readUInt32BE(chunkHeader, 0)
            val type = String(chunkHeader, 4, 4, StandardCharsets.US_ASCII)

            // 拒绝非法/超大 chunk 长度，防止整数溢出变负或内存爆炸
            if (length < 0L || length > Int.MAX_VALUE.toLong() || scannedBytes + length + 4L > MAX_PNG_SCAN_BYTES) {
                break
            }

            if (type == "IEND") {
                break
            }

            val isTextChunk = (type == "tEXt" || type == "zTXt" || type == "iTXt")
            if (isTextChunk && length in 1L..MAX_PNG_TEXT_CHUNK_BYTES.toLong()) {
                val chunkData = ByteArray(length.toInt())
                if (!readExact(input, chunkData, chunkData.size)) break
                scannedBytes += length
                // 跳过 4 字节 CRC
                if (!skipExact(input, 4L)) break
                scannedBytes += 4L

                // 解压前先过滤非 chara/ccv3 keyword，避免无关大文本块浪费解压预算
                val keywordEnd = chunkData.indexOf(0.toByte())
                if (keywordEnd <= 0) continue
                val keyword = String(chunkData, 0, keywordEnd, StandardCharsets.ISO_8859_1)
                val isCcv3 = keyword.equals("ccv3", ignoreCase = true)
                val isChara = keyword.equals("chara", ignoreCase = true)
                if (!isCcv3 && !isChara) continue

                val rawPayload = runCatching {
                    when (type) {
                        "tEXt" -> parseTextChunkPayload(chunkData, keywordEnd)
                        "zTXt" -> parseZtxtChunkPayload(chunkData, keywordEnd, remainingInflateBudget)
                        "iTXt" -> parseItxtChunkPayload(chunkData, keywordEnd, remainingInflateBudget)
                        else -> null
                    }
                }.getOrNull() ?: continue

                val decodedJson = decodeCardPayloadToJson(rawPayload)
                if (decodedJson != null) {
                    if (isCcv3) {
                        return Result.success(decodedJson)
                    }
                    if (charaFallbackJson == null) {
                        charaFallbackJson = decodedJson
                    }
                }
            } else {
                // 非文本块（如 IDAT 图像数据）直接流式跳过，不分配任何像素内存
                val skipTotal = length + 4L
                if (!skipExact(input, skipTotal)) break
                scannedBytes += skipTotal
            }
        }

        if (charaFallbackJson != null) {
            return Result.success(charaFallbackJson)
        }

        error(l10n("未找到有效的角色卡数据，请确认图片是酒馆角色卡PNG", "No valid character card data found. Make sure the image is a SillyTavern character card PNG."))
    }

    /**
     * 兼容旧调用方：从 PNG [Uri] 提取角色卡元数据并编码为标准 Base64 返回。
     * 新代码请直接调用 [extractTavernCharacterJson] 避免无意义的二次 Base64 编解码。
     */
    fun getTavernCharacterMeta(context: Context, uri: Uri): Result<String> =
        extractTavernCharacterJson(context, uri).map { json ->
            java.util.Base64.getEncoder().encodeToString(json.toByteArray(StandardCharsets.UTF_8))
        }

    /** 兼容旧调用方：从 PNG 字节数组提取角色卡元数据并编码为标准 Base64 返回。 */
    fun getTavernCharacterMetaFromBytes(bytes: ByteArray): Result<String> =
        extractTavernCharacterJsonFromBytes(bytes).map { json ->
            java.util.Base64.getEncoder().encodeToString(json.toByteArray(StandardCharsets.UTF_8))
        }

    private fun parseTextChunkPayload(data: ByteArray, nullIdx: Int): String? {
        if (nullIdx >= data.size - 1) return null
        return String(data, nullIdx + 1, data.size - nullIdx - 1, StandardCharsets.ISO_8859_1)
    }

    private fun parseZtxtChunkPayload(data: ByteArray, nullIdx: Int, remainingBudget: IntArray): String? {
        if (nullIdx + 2 >= data.size) return null
        val compressionMethod = data[nullIdx + 1].toInt() and 0xFF
        if (compressionMethod != 0) return null // PNG 规范仅支持 deflate (0)
        val inflated = inflateBounded(data, nullIdx + 2, data.size - (nullIdx + 2), remainingBudget) ?: return null
        return String(inflated, StandardCharsets.ISO_8859_1)
    }

    /**
     * 解析 PNG iTXt chunk:
     * keyword \0 compressionFlag(1) compressionMethod(1) languageTag \0 translatedKeyword \0 text
     */
    private fun parseItxtChunkPayload(data: ByteArray, keyEnd: Int, remainingBudget: IntArray): String? {
        if (keyEnd + 3 >= data.size) return null
        val compressionFlag = data[keyEnd + 1].toInt() and 0xFF
        val compressionMethod = data[keyEnd + 2].toInt() and 0xFF
        var pos = keyEnd + 3
        // 跳过 languageTag \0
        while (pos < data.size && data[pos] != 0.toByte()) pos++
        if (pos >= data.size) return null
        pos++
        // 跳过 translatedKeyword \0
        while (pos < data.size && data[pos] != 0.toByte()) pos++
        if (pos >= data.size) return null
        pos++
        if (pos >= data.size) return null

        return if (compressionFlag == 1) {
            if (compressionMethod != 0) return null
            val inflated = inflateBounded(data, pos, data.size - pos, remainingBudget) ?: return null
            String(inflated, StandardCharsets.UTF_8)
        } else {
            String(data, pos, data.size - pos, StandardCharsets.UTF_8)
        }
    }

    /**
     * 有界 zlib 解压：按实际产出字节立即扣减共享预算（失败不回退），仅在 `inflater.finished()` 后返回，
     * 截断流/需字典/零产出未完成直接返回 null。
     */
    private fun inflateBounded(src: ByteArray, offset: Int, length: Int, remainingBudget: IntArray): ByteArray? {
        if (length <= 0 || remainingBudget[0] <= 0) return null
        val inflater = Inflater()
        return try {
            inflater.setInput(src, offset, length)
            val out = ByteArrayOutputStream(minOf(length * 2, 64 * 1024))
            val buf = ByteArray(8192)
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n > 0) {
                    if (n > remainingBudget[0]) {
                        remainingBudget[0] = 0
                        return null
                    }
                    remainingBudget[0] -= n
                    out.write(buf, 0, n)
                } else {
                    if (!inflater.finished()) return null
                }
            }
            if (inflater.finished()) out.toByteArray() else null
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    /**
     * 宽容解码酒馆角色卡文本块（支持标准 Base64、URL-safe Base64、缺 padding、换行空白、或直接明文 JSON）：
     * 仅在解析为合法 JsonObject 且包含角色卡特征键时返回，避免损坏的 ccv3 抢占有效 chara。
     */
    internal fun decodeCardPayloadToJson(rawPayload: String): String? {
        val trimmed = rawPayload.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return null

        // 少数工具把明文 JSON 直接写入 iTXt/tEXt
        if (trimmed.startsWith("{") && isValidCardJsonObject(trimmed)) {
            return trimmed
        }

        val cleaned = buildString(trimmed.length) {
            for (ch in trimmed) {
                if (!ch.isWhitespace()) {
                    when (ch) {
                        '-' -> append('+')
                        '_' -> append('/')
                        else -> append(ch)
                    }
                }
            }
        }
        if (cleaned.isEmpty()) return null

        val mod = cleaned.length % 4
        if (mod == 1) return null
        val padded = when (mod) {
            2 -> "$cleaned=="
            3 -> "$cleaned="
            else -> cleaned
        }

        val decodedBytes = runCatching {
            java.util.Base64.getDecoder().decode(padded)
        }.getOrNull() ?: return null

        val jsonStr = String(decodedBytes, StandardCharsets.UTF_8).removePrefix("\uFEFF")
        val braceStart = jsonStr.indexOf('{')
        if (braceStart < 0) return null
        val candidate = jsonStr.substring(braceStart).trimEnd()
        return candidate.takeIf(::isValidCardJsonObject)
    }

    private fun isValidCardJsonObject(text: String): Boolean {
        if (!text.startsWith("{")) return false
        val obj = runCatching { lenientPngCardJson.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: return false

        val rawSpec = obj["spec"]
        val spec = when {
            rawSpec == null || rawSpec is kotlinx.serialization.json.JsonNull -> null
            rawSpec is kotlinx.serialization.json.JsonPrimitive && rawSpec.isString ->
                rawSpec.content.trim().lowercase()
            else -> return false
        }
        return selectCardFields(obj, spec) != null
    }

    /** 图片候选和最终解析必须选中同一层；文件名只能补全已有角色内容的卡。 */
    internal fun selectCardFields(obj: JsonObject, spec: String?): JsonObject? {
        fun hasText(value: JsonElement?): Boolean = value is JsonPrimitive && value.isString && value.content.isNotBlank()
        fun hasBody(target: JsonObject): Boolean {
            val keys = listOf("description", "first_mes", "personality", "scenario", "mes_example",
                "system_prompt", "post_history_instructions")
            if (keys.any { hasText(target[it]) }) return true
            if ((target["alternate_greetings"] as? JsonArray)?.any(::hasText) == true) return true
            val book = target["character_book"] as? JsonObject
                ?: if (spec != "chara_card_v3") target["character_embdings"] as? JsonObject else null
            val entries = when (val raw = book?.get("entries")) {
                is JsonObject -> raw.values
                is JsonArray -> raw
                else -> return false
            }
            return entries.any { hasText((it as? JsonObject)?.get("content")) }
        }
        fun hasName(target: JsonObject) = hasText(target["name"]) || hasText(target["nickname"])
        val nested = obj["data"] as? JsonObject
        return when (spec) {
            "chara_card_v2", "chara_card_v3" -> nested?.takeIf { hasName(it) || hasBody(it) }
            "chara_card_v1", "chara_card" -> obj.takeIf(::hasBody) ?: nested?.takeIf(::hasBody)
                ?: obj.takeIf(::hasName) ?: nested?.takeIf(::hasName)
            null -> nested?.takeIf(::hasBody) ?: obj.takeIf(::hasBody)
                ?: nested?.takeIf(::hasName) ?: obj.takeIf(::hasName)
            else -> null
        }
    }

    private fun readExact(input: InputStream, buf: ByteArray, count: Int): Boolean {
        var readTotal = 0
        while (readTotal < count) {
            val n = input.read(buf, readTotal, count - readTotal)
            if (n <= 0) return false
            readTotal += n
        }
        return true
    }

    private fun skipExact(input: InputStream, count: Long): Boolean {
        var remaining = count
        val scratch = ByteArray(4096)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val n = input.read(scratch, 0, minOf(remaining, scratch.size.toLong()).toInt())
                if (n <= 0) return false
                remaining -= n
            }
        }
        return true
    }

    /** 读取 4 字节无符号大端整数（PNG chunk length），避免高位为 1 时溢出成负数 */
    private fun readUInt32BE(bytes: ByteArray, offset: Int): Long {
        return ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)
    }

    data class ImageInfo(
        val width: Int,
        val height: Int,
        val mimeType: String?
    )
}

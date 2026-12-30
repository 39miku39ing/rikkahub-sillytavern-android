package me.rerere.rikkahub.data.st.preset

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.TavernCharacterData
import me.rerere.rikkahub.utils.ImageUtils

/**
 * 最小等价实现（等待 ui/pages/assistant/detail 正式 parseCardFromUri 交付后替换）：
 * 只做 v1/v2/v3 JSON、PNG 内嵌 chara、charx/byaf 的 card.json 解析。
 *
 * 已知缺口：角色卡头像/背景落盘、内嵌世界书（character_book）转 Lorebook 未移植，books 恒为空。
 */
internal object StCardParseCompat {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    private const val MAX_JSON_BYTES = 16 * 1024 * 1024
    private const val MAX_ZIP_COMPRESSED_BYTES = 64L * 1024 * 1024
    private const val MAX_ZIP_TOTAL_UNCOMPRESSED_BYTES = 128L * 1024 * 1024
    private const val MAX_ZIP_ENTRIES = 512

    fun parseCardFromUri(context: Context, uri: Uri): Pair<Assistant, List<Lorebook>>? {
        val header = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input -> readUpTo(input, 16) }
        }.getOrNull() ?: return null

        val text = when {
            header.size >= 8 && header.copyOfRange(0, 8).contentEquals(PNG_SIGNATURE) -> {
                ImageUtils.extractTavernCharacterJson(context, uri).getOrNull()
            }
            header.size >= 4 && header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte() -> {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { raw ->
                        extractZipCardTextFromStream(raw)
                    }
                }.getOrNull()
            }
            else -> {
                val bytes = readBoundedBytes(context, uri, MAX_JSON_BYTES) ?: return null
                bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
            }
        } ?: return null

        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        val payload = root["data"] as? JsonObject ?: root
        val data = toCharacterData(root, payload)
        val assistant = Assistant(
            name = data.name.ifBlank { "Unnamed" },
            tavernData = data,
        )
        return assistant to emptyList()
    }

    private fun readUpTo(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var total = 0
        while (total < count) {
            val n = input.read(buf, total, count - total)
            if (n <= 0) break
            total += n
        }
        return if (total == count) buf else buf.copyOf(total)
    }

    private fun readBoundedBytes(context: Context, uri: Uri, maxBytes: Int): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                if (out.size() + n > maxBytes) return@use null
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }.getOrNull()

    /** 有界底层输入流：限制 ZIP 压缩流总读取量，超限直接抛 IOException 立即中止。 */
    private class BoundedInputStream(
        input: InputStream,
        private var remaining: Long,
    ) : FilterInputStream(input) {
        override fun read(): Int {
            if (remaining <= 0L) throw IOException("Compressed input exceeds limit")
            val b = super.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (remaining <= 0L) throw IOException("Compressed input exceeds limit")
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = super.read(b, off, toRead)
            if (n > 0) remaining -= n.toLong()
            return n
        }
    }

    /**
     * 流式解析 charx/byaf ZIP 内的 card.json：
     * - 底层压缩流有界（≤64MiB），避免整包缓存在内存；
     * - 所有条目（含跳过的非 JSON 条目）均计入累计解压字节上限（≤128MiB），超限立即中止整个 ZIP。
     */
    internal fun extractZipCardTextFromStream(rawInput: InputStream): String? {
        val bounded = BoundedInputStream(BufferedInputStream(rawInput, 16 * 1024), MAX_ZIP_COMPRESSED_BYTES)
        ZipInputStream(bounded).use { zin ->
            var fallback: String? = null
            var entryCount = 0
            var totalUncompressed = 0L
            val buf = ByteArray(8192)
            var entry = zin.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_ZIP_ENTRIES) return null
                // 无论文件还是目录条目，均主动按累计解压上限读取计数，防止畸形目录条目绕过预算
                val isJsonEntry = !entry.isDirectory && entry.name.lowercase().endsWith(".json")
                val out = if (isJsonEntry) ByteArrayOutputStream() else null
                var entryBytes = 0L
                while (true) {
                    val n = zin.read(buf)
                    if (n <= 0) break
                    entryBytes += n.toLong()
                    totalUncompressed += n.toLong()
                    if (totalUncompressed > MAX_ZIP_TOTAL_UNCOMPRESSED_BYTES) {
                        return null
                    }
                    if (out != null) {
                        if (entryBytes > MAX_JSON_BYTES.toLong()) {
                            return null
                        }
                        out.write(buf, 0, n)
                    }
                }
                if (out != null) {
                    val text = out.toByteArray().toString(Charsets.UTF_8).removePrefix("\uFEFF")
                    val normalized = entry.name.replace('\\', '/').trimStart('/')
                    if (normalized.equals("card.json", ignoreCase = true) ||
                        normalized.substringAfterLast('/').equals("card.json", ignoreCase = true)
                    ) {
                        return text
                    }
                    if (fallback == null && (text.contains("\"spec\"") || text.contains("character_book"))) {
                        fallback = text
                    }
                }
                entry = zin.nextEntry
            }
            return fallback
        }
    }

    private fun toCharacterData(root: JsonObject, payload: JsonObject): TavernCharacterData {
        return TavernCharacterData(
            spec = str(root["spec"]).orEmpty(),
            specVersion = str(root["spec_version"]).orEmpty(),
            name = str(payload["name"]).orEmpty(),
            description = str(payload["description"]).orEmpty(),
            personality = str(payload["personality"]).orEmpty(),
            scenario = str(payload["scenario"]).orEmpty(),
            firstMessage = str(payload["first_mes"]).orEmpty(),
            alternateGreetings = strList(payload["alternate_greetings"]),
            mesExample = str(payload["mes_example"]).orEmpty(),
            systemPrompt = str(payload["system_prompt"]).orEmpty(),
            creator = str(payload["creator"]).orEmpty(),
            creatorNotes = str(payload["creator_notes"]).orEmpty(),
            characterVersion = str(payload["character_version"]).orEmpty(),
            tags = strList(payload["tags"]),
            postHistoryInstructions = str(payload["post_history_instructions"]).orEmpty(),
            extensions = extensionPairs(payload["extensions"]),
            groupOnlyGreetings = strList(payload["group_only_greetings"]),
            nickname = str(payload["nickname"]).orEmpty(),
        )
    }

    private fun str(element: JsonElement?): String? = (element as? JsonPrimitive)?.contentOrNull

    private fun int(element: JsonElement?): Int? = (element as? JsonPrimitive)?.intOrNull

    private fun bool(element: JsonElement?): Boolean? = (element as? JsonPrimitive)?.booleanOrNull

    private fun strList(element: JsonElement?): List<String> =
        (element as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()

    private fun extensionPairs(element: JsonElement?): Map<String, String> {
        val obj = element as? JsonObject ?: return emptyMap()
        return obj.mapNotNull { (key, value) ->
            (value as? JsonPrimitive)?.contentOrNull?.let { key to it }
        }.toMap()
    }
}

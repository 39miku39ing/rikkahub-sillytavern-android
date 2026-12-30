package me.rerere.rikkahub.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.util.Base64
import java.nio.ByteBuffer
import me.rerere.rikkahub.ui.pages.assistant.detail.TavernCardAssetOffloader
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32

/**
 * 角色卡导出工具 — PNG tEXt chunk 嵌入 / JSON 导出
 * 对齐 SillyTavern V3 spec
 */
object CardExporter {
    private const val MIB = 1024 * 1024
    private const val MAX_JSON = 16 * MIB
    private const val MAX_PNG = 64 * MIB
    private val signature = byteArrayOf(0x89.toByte(), 80, 78, 71, 13, 10, 26, 10)

    /**
     * 将角色卡 JSON 嵌入到已有图片的 PNG tEXt chunk 中
     * 支持传入任意格式图片（JPEG/WebP/BMP等），自动转PNG
     */
    fun embedCardToPng(imageUri: Uri, context: Context, cardJson: String): ByteArray? {
        val originalBytes = try {
            context.contentResolver.openInputStream(imageUri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(out.size() + count <= MAX_PNG) { "原图超过 64 MiB，请更换小图" }
                    out.write(buffer, 0, count)
                }
                out.toByteArray()
            }
        } catch (_: java.io.IOException) { null } ?: return null

        // 检查是否为有效 PNG
        val isPng = originalBytes.size >= 8 && signature.indices.all { originalBytes[it] == signature[it] }

        val pngBytes = if (isPng) {
            originalBytes
        } else {
            // 先检查尺寸，避免压缩体积很小的超大头像在转换时耗尽内存。
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(originalBytes, 0, originalBytes.size, bounds)
            require(bounds.outWidth in 1..TavernCardAssetOffloader.MAX_IMAGE_DIMENSION &&
                bounds.outHeight in 1..TavernCardAssetOffloader.MAX_IMAGE_DIMENSION) {
                "头像无法解码或尺寸超过 4096 像素，请更换图片"
            }
            val bitmap = try {
                BitmapFactory.decodeByteArray(originalBytes, 0, originalBytes.size)
            } catch (_: Exception) { null } ?: return null
            val stream = ByteArrayOutputStream()
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) return null
            } finally {
                bitmap.recycle()
            }
            stream.toByteArray()
        }

        return replaceCardChunks(pngBytes, cardJson)
    }

    /**
     * 构建 V3 spec JSON — 对齐 SillyTavern chara_card_v3 官方格式。
     * 传入 [context] 时，对本地落盘的 `embedded://assets/...` 资产按需回填 `data:<mime>;base64,...`
     * 单文件 ≤8MiB，最终 JSON ≤16MiB；无法携带本地资产时终止导出。
     */
    fun buildV3CardJson(
        assistant: me.rerere.rikkahub.data.model.Assistant,
        context: Context? = null,
        onSkippedBackfill: ((Int) -> Unit)? = null,
    ): String {
        val assetDir = context?.let {
            me.rerere.rikkahub.data.st.expressions.SpriteRepository.charxAssetDir(it, assistant.id)
        }
        return buildV3CardJsonFromDir(assistant, assetDir, onSkippedBackfill)
    }

    internal fun buildV3CardJsonFromDir(
        assistant: me.rerere.rikkahub.data.model.Assistant,
        assetDir: File?,
        onSkippedBackfill: ((Int) -> Unit)? = null,
    ): String {
        val tav = assistant.tavernData
        var remainingBackfillBytes = MAX_JSON / 4 * 3
        var fileCount = 0
        val resultJson = buildJsonObject {
            put("spec", "chara_card_v3")
            // 官方 ccv3 与 V3 JSON 导出均强制 3.0，不沿用导入时的旧版本号
            put("spec_version", "3.0")
            putJsonObject("data") {
                put("name", tav?.name ?: assistant.name)
                put("description", tav?.description ?: "")
                put("personality", tav?.personality ?: "")
                put("scenario", tav?.scenario ?: "")
                put("first_mes", tav?.firstMessage ?: "")
                put("mes_example", tav?.mesExample ?: "")
                put("system_prompt", tav?.systemPrompt ?: assistant.systemPrompt)
                put("creator", tav?.creator ?: "")
                put("creator_notes", tav?.creatorNotes ?: "")
                put("character_version", tav?.characterVersion ?: "")
                put("post_history_instructions", tav?.postHistoryInstructions ?: "")
                putJsonArray("tags") { tav?.tags?.forEach { add(it) } }
                putJsonArray("alternate_greetings") { tav?.alternateGreetings?.forEach { add(it) } }
                putJsonArray("group_only_greetings") { tav?.groupOnlyGreetings?.forEach { add(it) } }
                if (tav?.assets?.isNotEmpty() == true) {
                    putJsonArray("assets") {
                        val plan = TavernCardAssetOffloader.InlineAssetPlan(tav.assets)
                        tav.assets.forEachIndexed { index, asset ->
                            val uri = asset.uri.trim()
                            val exportUri = when {
                                TavernCardAssetOffloader.isExternalOrDefaultUri(uri) -> uri
                                uri.startsWith("data:", true) -> {
                                    if (plan.needsFile(index, uri)) {
                                        require(TavernCardAssetOffloader.decodeBoundedDataUri(uri) != null) {
                                            "资产 ${asset.name} 无效或超过 8 MiB，已取消导出"
                                        }
                                    }
                                    uri
                                }
                                else -> {
                                    val file = assetDir?.let { resolveExportAssetFile(it, uri) }
                                    val bytes = file?.let { readExportAsset(it, remainingBackfillBytes) }
                                    if (file == null || bytes == null) {
                                        onSkippedBackfill?.invoke(1)
                                        error("资产 ${asset.name} 缺失、无法读取、超过单文件 8 MiB 或角色卡容量限制，已取消导出")
                                    }
                                    remainingBackfillBytes -= bytes.size
                                    val mime = TavernCardAssetOffloader.extToMime(asset.ext.ifBlank { file.extension })
                                    "data:$mime;base64,${Base64.getEncoder().encodeToString(bytes)}"
                                }
                            }
                            if (plan.needsFile(index, exportUri)) {
                                require(++fileCount <= TavernCardAssetOffloader.MAX_INLINE_DATA_ASSETS) { "需落盘的资产超过 64 个，已取消导出" }
                            }
                            addJsonObject {
                                put("type", asset.type)
                                put("name", asset.name)
                                put("uri", exportUri)
                                put("ext", asset.ext.trim().removePrefix(".").lowercase().ifBlank { "unknown" })
                            }
                        }
                    }
                }
                if (tav?.nickname?.isNotBlank() == true) {
                    put("nickname", tav.nickname)
                }
                if (!tav?.creatorNotesMultilingual.isNullOrBlank()) {
                    put("creator_notes_multilingual", kotlinx.serialization.json.Json.parseToJsonElement(tav!!.creatorNotesMultilingual))
                }
                if (tav?.source?.isNotEmpty() == true) {
                    putJsonArray("source") { tav.source.forEach { add(it) } }
                }
                if (!tav?.creationDate.isNullOrBlank()) {
                    put("creation_date", kotlinx.serialization.json.Json.parseToJsonElement(tav!!.creationDate))
                }
                if (!tav?.modificationDate.isNullOrBlank()) {
                    put("modification_date", kotlinx.serialization.json.Json.parseToJsonElement(tav!!.modificationDate))
                }
                if (!tav?.extensionsRaw.isNullOrBlank()) {
                    // 有原始 JSON 时原样带回（无损）
                    put("extensions", kotlinx.serialization.json.Json.parseToJsonElement(tav!!.extensionsRaw))
                } else {
                    putJsonObject("extensions") {
                        tav?.extensions?.forEach { (k, v) -> put(k, v) }
                    }
                }
                if (tav?.embeddedBook != null) {
                    putJsonObject("character_book") {
                        put("name", tav.embeddedBook.name)
                        put("description", tav.embeddedBook.description)
                        if (!tav.embeddedBook.extensionsRaw.isNullOrBlank()) {
                            put("extensions", kotlinx.serialization.json.Json.parseToJsonElement(tav.embeddedBook.extensionsRaw))
                        } else {
                            putJsonObject("extensions") {
                                tav.embeddedBook.extensions.forEach { (k, v) -> put(k, v) }
                            }
                        }
                        // SillyTavern convertCharacterBook 使用 entries.forEach，内嵌书必须是数组。
                        putJsonArray("entries") {
                            // 先预留所有原始 ID，避免给重复项分配到后续条目的 ID。
                            val reserved = tav.embeddedBook.entries.mapTo(mutableSetOf()) { it.id }
                            val written = mutableSetOf<Int>()
                            var nextId = 0
                            tav.embeddedBook.entries.forEach { entry ->
                                val exportId = if (written.add(entry.id)) entry.id else {
                                    while (nextId in reserved) nextId++
                                    nextId++
                                }
                                addJsonObject {
                                    put("id", exportId)
                                    putJsonArray("keys") { entry.keys.forEach { add(it) } }
                                    putJsonArray("secondary_keys") { entry.secondaryKeys.forEach { add(it) } }
                                    put("content", entry.content)
                                    put("comment", entry.comment)
                                    put("constant", entry.constant)
                                    put("selective", entry.selective)
                                    put("selectiveLogic", entry.selectiveLogic)
                                    // 官方 convertWorldInfoToCharacterBook：顶层 position 只写 before_char/after_char 字符串，
                                    // 具体数字位置（@Depth/EM/AN/outlet）一律走 extensions.position
                                    put("position", if (entry.position == 0) "before_char" else "after_char")
                                    put("order", entry.priority)
                                    // 官方 V2/V3 character_book 规范字段是 insertion_order（world-info.js: order: entry.insertion_order）
                                    put("insertion_order", entry.priority)
                                    put("disable", entry.disable)
                                    put("enabled", !entry.disable)
                                    put("case_sensitive", entry.caseSensitive)
                                    put("caseSensitive", entry.caseSensitive)
                                    put("useRegex", entry.useRegex)
                                    // 官方 V2 规范字段名（convertCharacterBook 不读，但 spec 与第三方工具按此识别）
                                    put("use_regex", entry.useRegex)
                                    if (entry.outletName.isNotBlank()) put("outlet_name", entry.outletName)
                                    put("probability", entry.probability)
                                    put("sticky", entry.sticky)
                                    put("cooldown", entry.cooldown)
                                    put("delay", entry.delay)
                                    put("scan_depth", entry.scanDepth)
                                    put("role", entry.role)
                                    put("group", entry.group)
                                    put("group_weight", entry.groupWeight)
                                    put("group_override", entry.groupOverride)
                                    put("depth", entry.depth)
                                    put("matchWholeWords", entry.matchWholeWords)
                                    put("excludeRecursion", entry.excludeRecursion)
                                    put("preventRecursion", entry.preventRecursion)
                                    put("delayUntilRecursion", entry.delayUntilRecursion)
                                    put("useProbability", entry.useProbability)
                                    // 原始 extensions 未知字段无损保留，官方字段用当前值覆盖（用户修改不丢）
                                    val extMap = if (!entry.extensionsRaw.isNullOrBlank()) {
                                        try {
                                            kotlinx.serialization.json.Json.parseToJsonElement(entry.extensionsRaw)
                                                .jsonObject.toMutableMap()
                                        } catch (_: Exception) { mutableMapOf() }
                                    } else {
                                        mutableMapOf()
                                    }
                                    // 官方 convertCharacterBook 只从 extensions 读取这些字段（顶层写了也会被忽略）
                                    extMap["position"] = JsonPrimitive(entry.position)
                                    if (entry.outletName.isBlank()) extMap.remove("outlet_name")
                                    else extMap["outlet_name"] = JsonPrimitive(entry.outletName)
                                    extMap["depth"] = JsonPrimitive(entry.depth)
                                    extMap["selectiveLogic"] = JsonPrimitive(entry.selectiveLogic)
                                    extMap["role"] = JsonPrimitive(entry.role)
                                    extMap["group"] = JsonPrimitive(entry.group)
                                    extMap["sticky"] = JsonPrimitive(entry.sticky)
                                    extMap["cooldown"] = JsonPrimitive(entry.cooldown)
                                    extMap["delay"] = JsonPrimitive(entry.delay)
                                    extMap["match_whole_words"] = JsonPrimitive(entry.matchWholeWords)
                                    extMap["case_sensitive"] = JsonPrimitive(entry.caseSensitive)
                                    extMap["exclude_recursion"] = JsonPrimitive(entry.excludeRecursion)
                                    extMap["prevent_recursion"] = JsonPrimitive(entry.preventRecursion)
                                    extMap["delay_until_recursion"] = JsonPrimitive(entry.delayUntilRecursion)
                                    if (entry.scanDepth != null) extMap["scan_depth"] = JsonPrimitive(entry.scanDepth!!)
                                    else extMap.remove("scan_depth")
                                    extMap["group_weight"] = JsonPrimitive(entry.groupWeight)
                                    extMap["group_override"] = JsonPrimitive(entry.groupOverride)
                                    extMap["use_group_scoring"] = JsonPrimitive(entry.useGroupScoring)
                                    extMap["group_priority"] = JsonPrimitive(entry.groupPriority)
                                    extMap["match_persona_description"] = JsonPrimitive(entry.matchPersonaDescription)
                                    extMap["match_character_description"] = JsonPrimitive(entry.matchCharacterDescription)
                                    extMap["match_character_personality"] = JsonPrimitive(entry.matchCharacterPersonality)
                                    extMap["match_character_depth_prompt"] = JsonPrimitive(entry.matchCharacterDepthPrompt)
                                    extMap["match_scenario"] = JsonPrimitive(entry.matchScenario)
                                    extMap["match_creator_notes"] = JsonPrimitive(entry.matchCreatorNotes)
                                    extMap["ignore_budget"] = JsonPrimitive(entry.ignoreBudget)
                                    if (entry.inclusionGroup.isBlank()) extMap.remove("inclusion_group")
                                    else extMap["inclusion_group"] = JsonPrimitive(entry.inclusionGroup)
                                    if (entry.automationId.isBlank()) extMap.remove("automation_id")
                                    else extMap["automation_id"] = JsonPrimitive(entry.automationId)
                                    if (entry.displayIndex != 0) extMap["display_index"] = JsonPrimitive(entry.displayIndex)
                                    else extMap.remove("display_index")
                                    if (entry.displayPosition != 0) extMap["display_position"] = JsonPrimitive(entry.displayPosition)
                                    else extMap.remove("display_position")
                                    if (entry.triggers.isNotEmpty()) {
                                        extMap["triggers"] = JsonArray(entry.triggers.map { JsonPrimitive(it) })
                                    } else {
                                        extMap.remove("triggers")
                                    }
                                    // 官方 convertWorldInfoToCharacterBook：probability 与 useProbability 都写进 extensions
                                    extMap["probability"] = JsonPrimitive(entry.probability)
                                    extMap["useProbability"] = JsonPrimitive(entry.useProbability)
                                    // Imported aliases must not override edits when this card is opened again.
                                    extMap.remove("use_probability")
                                    extMap.remove("selective_logic")
                                    extMap.remove("outletName")
                                    extMap.remove("outlet")
                                    extMap.remove("scanDepth")
                                    extMap.remove("automationId")
                                    extMap.remove("inclusionGroup")
                                    extMap.remove("displayIndex")
                                    extMap.remove("displayPosition")
                                    extMap["use_regex"] = JsonPrimitive(entry.useRegex)
                                    put("extensions", JsonObject(extMap))
                                }
                            }
                        }
                    }
                }
            }
        }.toString()
        require(resultJson.length <= MAX_JSON && resultJson.toByteArray().size <= MAX_JSON) { "角色卡 JSON 超过 16 MiB，已取消导出" }
        return resultJson
    }

    private fun resolveExportAssetFile(root: File, uri: String): File? {
        // 两种导入器都发布为扁平的内部 URI。保留文件名中的 #、%XX，不对缺失引用做立绘搜索。
        val prefix = TavernCardAssetOffloader.EMBEDDED_ASSET_PREFIX
        if (!uri.startsWith(prefix, true)) return null
        val name = uri.drop(prefix.length)
        if (name.isBlank() || '/' in name || '\\' in name) return null
        val file = File(root, name)
        return file.takeIf { it.isFile && it.canonicalFile.parentFile == root.canonicalFile }
    }

    internal fun readExportAsset(file: java.io.File, remaining: Int): ByteArray? {
        val maxBytes = minOf(remaining, TavernCardAssetOffloader.MAX_SINGLE_ASSET_BYTES)
        if (maxBytes <= 0) return null
        val len = file.length()
        if (len <= 0L || len > maxBytes.toLong()) return null
        return try {
            file.inputStream().use { input ->
                val out = ByteArrayOutputStream(minOf(len.toInt(), 64 * 1024))
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    if (out.size() + n > maxBytes) return null
                    out.write(buf, 0, n)
                }
                if (out.size().toLong() == len) out.toByteArray() else null
            }
        } catch (_: Exception) {
            null
        }
    }

    // 部分卡在扩展内也存有大 data URI，兼容副本保留结构但不再复制这些二进制数据。
    private fun slimV2(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.mapValues { slimV2(it.value) })
        is JsonArray -> JsonArray(element.map(::slimV2))
        is JsonPrimitive -> if (element.isString &&
            element.content.length > TavernCardAssetOffloader.INLINE_DATA_URI_OFFLOAD_THRESHOLD &&
            element.content.startsWith("data:", ignoreCase = true) &&
            element.content.take(128).contains(";base64,", ignoreCase = true)
        ) JsonPrimitive("") else element
    }

    internal fun replaceCardChunks(png: ByteArray, cardJson: String): ByteArray {
        require(png.size >= 8 && signature.indices.all { png[it] == signature[it] }) { "PNG 签名无效" }
        require(cardJson.length <= MAX_JSON) { "角色卡 JSON 超过 16 MiB" }
        val parsed = Json.parseToJsonElement(cardJson).jsonObject
        fun encode(version: Int, source: JsonObject): ByteArray {
            val bytes = JsonObject(source + mapOf(
                "spec" to JsonPrimitive("chara_card_v$version"),
                "spec_version" to JsonPrimitive("$version.0"),
            )).toString().toByteArray()
            require((bytes.size + 2L) / 3 * 4 + 6 <= 16 * MIB) {
                "角色卡编码后超过 PNG 单块 16 MiB 限制，请导出 JSON"
            }
            return Base64.getEncoder().encode(bytes)
        }
        val v3 = encode(3, parsed)
        // 第一遍计算保留长度，第二遍直接拷贝到最终数组，避免复制整张 PNG。
        fun copyChunks(out: ByteBuffer?): Int {
            var pos = 8
            var kept = 8
            while (pos <= png.size - 12) {
                val len = readInt32BE(png, pos)
                require(len in 0..(png.size - pos - 12)) { "PNG 数据块长度无效" }
                val type = String(png, pos + 4, 4, Charsets.US_ASCII)
                if (type == "IEND") {
                    require(len == 0 && pos == png.size - 12) { "PNG 结束块无效" }
                    return kept
                }
                val card = when (type) {
                    "tEXt", "iTXt", "zTXt" -> {
                        val key = String(png, pos + 8, minOf(len, 6), Charsets.ISO_8859_1)
                        key.startsWith("ccv3\u0000", true) || key.startsWith("chara\u0000", true)
                    }
                    else -> false
                }
                if (!card) {
                    out?.put(png, pos, len + 12)
                    kept += len + 12
                }
                pos += len + 12
            }
            error("PNG 缺少结束块")
        }
        val size = copyChunks(null).toLong() + 12 + 17 + v3.size
        require(size <= MAX_PNG) { "导出 PNG 超过 64 MiB，请更换小图或导出 JSON" }
        // V2 不支持 assets。仅从兼容副本剔除，完整资产始终留在 ccv3。
        val v2Data = JsonObject(parsed.getValue("data").jsonObject - "assets")
        val v2 = encode(2, JsonObject(parsed + ("data" to slimV2(v2Data))))
        val totalSize = size + 18 + v2.size
        require(totalSize <= MAX_PNG) { "双版本 PNG 超过 64 MiB，请更换小图或导出 JSON" }
        val out = ByteBuffer.allocate(totalSize.toInt())
        out.put(signature)
        copyChunks(out)
        fun writeCard(key: String, payload: ByteArray) {
            out.putInt(key.length + 1 + payload.size)
            val start = out.position()
            out.put("tEXt$key\u0000".toByteArray()).put(payload)
            val crc = CRC32().apply { update(out.array(), start, out.position() - start) }
            out.putInt(crc.value.toInt())
        }
        writeCard("chara", v2)
        writeCard("ccv3", v3)
        out.put(png, png.size - 12, 12)
        return out.array()
    }

    private fun readInt32BE(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
               ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
               ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
               (bytes[offset + 3].toInt() and 0xFF)
    }
}

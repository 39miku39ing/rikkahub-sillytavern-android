package me.rerere.rikkahub.ui.pages.assistant.detail

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.model.TavernAsset
import me.rerere.rikkahub.data.st.expressions.ExpressionLabels
import me.rerere.rikkahub.data.st.expressions.SpriteRepository
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

/**
 * CCv3 `.charx`（及带根 `card.json` 的 ZIP 容器）导入器：
 * - 流式有界读取压缩流（≤64MiB）、单条目（≤16MiB）、跨所有条目含目录累计解压（≤128MiB）、条目数（≤512）；
 * - 严格路径规范化与校验：拒绝 `..`、绝对路径/盘符、控制字符/NUL、空段、超深/超长路径、大小写不敏感重复规范路径；
 * - 强制要求根目录 `card.json`；绝不递归解压嵌套压缩包；
 * - 资产流式写暂存目录（白名单图片/音频，单文件 ≤8MiB、总资产 ≤32MiB、≤64 个），
 *   经头部魔数与 `inJustDecodeBounds` 尺寸校验（≤4096×4096 / ≤16MP；尺寸检查不等同于全像素解码验证）；
 * - 单文件暂存发布 + 与 Commit B 共享 [TavernImportTransaction]：
 *   导入失败或取消时，由外层统一在 `NonCancellable + Dispatchers.IO` 中按创建逆序补偿回滚所有新建文件与主图标，并清理暂存目录。
 */
internal object TavernCharxImporter {

    private const val TAG = "TavernCharxImporter"

    const val MAX_ZIP_COMPRESSED_BYTES = 64L * 1024 * 1024
    const val MAX_ZIP_TOTAL_UNCOMPRESSED_BYTES = 128L * 1024 * 1024
    const val MAX_ZIP_ENTRY_UNCOMPRESSED_BYTES = 16L * 1024 * 1024
    const val MAX_CARD_JSON_BYTES = 16 * 1024 * 1024
    const val MAX_ZIP_ENTRIES = 512
    const val MAX_CHARX_ASSETS = 64
    const val MAX_SINGLE_ASSET_BYTES = 8L * 1024 * 1024
    const val MAX_TOTAL_ASSET_BYTES = 32L * 1024 * 1024
    private const val MAX_ENTRY_PATH_LENGTH = 512
    private const val MAX_ENTRY_PATH_DEPTH = 16

    private val WHITELIST_MEDIA_EXTENSIONS =
        TavernCardAssetOffloader.IMAGE_EXTENSIONS + TavernCardAssetOffloader.AUDIO_EXTENSIONS

    internal enum class AssetRole {
        ICON,
        EMOTION,
        BACKGROUND,
        AUDIO,
        OTHER,
    }

    data class StagedCharxAsset(
        val normalizedPath: String,
        val stagedFile: File,
        val ext: String,
        val sizeBytes: Long,
        val isImage: Boolean,
    )

    data class ExtractedCharx(
        val cardJson: String,
        val stagedAssets: List<StagedCharxAsset>,
        val skippedAssets: List<String>,
        val stageDir: File,
    )

    data class CommitCharxResult(
        val assets: List<TavernAsset>,
        val committedFiles: List<File>,
        val mainIconFile: File?,
        val mainIconExt: String?,
        val hasExplicitBackground: Boolean,
        val skippedAssets: List<String>,
    )

    internal data class CharxImportOutcome(
        val result: TavernImportResult,
        val hasFrontend: Boolean,
        val skippedAssets: List<String>,
    )

    /** 有界底层压缩输入流：超限立即抛 IOException，防止超大包耗尽 I/O 与内存。 */
    private class BoundedInputStream(
        input: InputStream,
        private var remaining: Long,
    ) : FilterInputStream(input) {
        override fun read(): Int {
            if (remaining <= 0L) throw IOException("CHARX archive exceeds compressed size limit")
            val b = super.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (remaining <= 0L) throw IOException("CHARX archive exceeds compressed size limit")
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = super.read(b, off, toRead)
            if (n > 0) remaining -= n.toLong()
            return n
        }
    }

    /**
     * 规范化并严格校验 ZIP 条目路径：
     * - 拒绝空串、超长、NUL/控制字符；
     * - 拒绝绝对路径（`/`、`\`、Windows 盘符 `C:`）；
     * - 拒绝路径穿越（`..`）、中间 `.` 段、空段（`//`）、过深目录；
     * - 允许前导 `./`（剥离后参与重复路径检查）；目录条目允许尾部单 `/`。
     *
     * 返回规范路径（统一使用 `/` 分隔）；若为根占位目录（如 `./`）返回空串 `""`。
     */
    internal fun normalizeAndValidateZipEntryPath(rawName: String, isDirectory: Boolean): String {
        if (rawName.isEmpty() || rawName.length > MAX_ENTRY_PATH_LENGTH) {
            throw IOException("Invalid ZIP entry path length")
        }
        for (ch in rawName) {
            if (ch.code < 0x20 || ch.code == 0x7F) {
                throw IOException("Control character in ZIP entry path")
            }
        }
        if (rawName.startsWith('/') || rawName.startsWith('\\')) {
            throw IOException("Absolute path in ZIP entry: $rawName")
        }
        var unified = rawName.replace('\\', '/')
        if (isDirectory && unified.endsWith('/')) {
            unified = unified.dropLast(1)
        }
        while (unified.startsWith("./")) {
            unified = unified.removePrefix("./")
        }
        if (unified == "." || unified.isEmpty()) {
            if (isDirectory) return ""
            throw IOException("Empty ZIP file entry path")
        }
        if (unified.endsWith('/')) {
            throw IOException("Invalid trailing slash in ZIP entry: $rawName")
        }

        val segments = unified.split('/')
        if (segments.size > MAX_ENTRY_PATH_DEPTH) {
            throw IOException("ZIP entry path too deep: $rawName")
        }
        if (segments[0].contains(':')) {
            throw IOException("Drive-qualified path in ZIP entry: $rawName")
        }
        for (seg in segments) {
            if (seg.isEmpty() || seg == "." || seg == "..") {
                throw IOException("Unsafe path segment in ZIP entry: $rawName")
            }
        }
        return segments.joinToString("/")
    }

    /**
     * 阶段 1：流式有界解压 `.charx` 到由调用方提供的 `stageDir`，读取根 `card.json` 并暂存白名单媒体资产。
     * 注意：生产路径由最外层 `withCharxStage` 拥有 `stageDir` 生命周期；此处异常分支亦会主动清理便于独立调用/单测。
     */
    internal fun extractCharxToStage(
        rawInput: InputStream,
        stageDir: File,
        maxCompressedBytes: Long = MAX_ZIP_COMPRESSED_BYTES,
        maxTotalUncompressedBytes: Long = MAX_ZIP_TOTAL_UNCOMPRESSED_BYTES,
        maxEntryUncompressedBytes: Long = MAX_ZIP_ENTRY_UNCOMPRESSED_BYTES,
        maxEntries: Int = MAX_ZIP_ENTRIES,
        maxAssets: Int = MAX_CHARX_ASSETS,
        maxSingleAssetBytes: Long = MAX_SINGLE_ASSET_BYTES,
        maxTotalAssetBytes: Long = MAX_TOTAL_ASSET_BYTES,
        missingCardJsonMessage: String = "Archive is missing root card.json",
        missingCardJsonWithManifestMessage: String =
            "Archive is missing root card.json. If this is a Backyard AI archive (BYAF), please convert it to CHARX or V3 card first.",
        imageBoundsChecker: (File, String) -> Boolean = TavernCardAssetOffloader::isImageFileBoundsSafe,
        checkActive: () -> Unit = {},
    ): ExtractedCharx {
        TavernCardAssetOffloader.ensureDirectory(stageDir)
        try {
            val bounded = BoundedInputStream(BufferedInputStream(rawInput, 16 * 1024), maxCompressedBytes)
            val seenPathsLower = HashSet<String>()
            val stagedAssets = ArrayList<StagedCharxAsset>()
            val skippedAssets = ArrayList<String>()

            var cardJson: String? = null
            var hasRootManifest = false
            var entryCount = 0
            var totalUncompressed = 0L
            var totalAssetBytes = 0L
            var stageSeq = 0
            val buf = ByteArray(8192)

            ZipInputStream(bounded).use { zin ->
                var entry = zin.nextEntry
                while (entry != null) {
                    checkActive()
                    entryCount++
                    if (entryCount > maxEntries) {
                        throw IOException("CHARX archive exceeds maximum entry count ($maxEntries)")
                    }
                    val normalizedPath = normalizeAndValidateZipEntryPath(entry.name, entry.isDirectory)
                    if (normalizedPath.isNotEmpty()) {
                        if (!seenPathsLower.add(normalizedPath.lowercase())) {
                            throw IOException("Duplicate normalized path in CHARX archive: $normalizedPath")
                        }
                    }

                    val isRootCardJson = !entry.isDirectory && normalizedPath.equals("card.json", ignoreCase = true)
                    if (!entry.isDirectory && normalizedPath.equals("manifest.json", ignoreCase = true)) {
                        hasRootManifest = true
                    }
                    val ext = if (!entry.isDirectory) {
                        normalizedPath.substringAfterLast('/').substringAfterLast('.', "").lowercase()
                    } else {
                        ""
                    }
                    val isWhitelistMedia = !entry.isDirectory && ext in WHITELIST_MEDIA_EXTENSIONS

                    when {
                        isRootCardJson -> {
                            val out = ByteArrayOutputStream()
                            var entryBytes = 0L
                            while (true) {
                                checkActive()
                                val n = zin.read(buf)
                                if (n <= 0) break
                                entryBytes += n.toLong()
                                totalUncompressed += n.toLong()
                                if (entryBytes > maxEntryUncompressedBytes || entryBytes > MAX_CARD_JSON_BYTES.toLong()) {
                                    throw IOException("card.json exceeds size limit")
                                }
                                if (totalUncompressed > maxTotalUncompressedBytes) {
                                    throw IOException("CHARX archive exceeds uncompressed size limit")
                                }
                                out.write(buf, 0, n)
                            }
                            cardJson = out.toByteArray().toString(Charsets.UTF_8).removePrefix("\uFEFF")
                        }

                        isWhitelistMedia -> {
                            val canExtract = stagedAssets.size < maxAssets && totalAssetBytes < maxTotalAssetBytes
                            val headerBuf = ByteArray(16)
                            var headerLen = 0
                            var entryBytes = 0L
                            var assetOversized = !canExtract
                            val stagedFile = if (canExtract) File(stageDir, "e_${stageSeq++}.$ext") else null

                            if (stagedFile != null) {
                                FileOutputStream(stagedFile).use { fos ->
                                    while (true) {
                                        checkActive()
                                        val n = zin.read(buf)
                                        if (n <= 0) break
                                        entryBytes += n.toLong()
                                        totalUncompressed += n.toLong()
                                        if (entryBytes > maxEntryUncompressedBytes) {
                                            throw IOException("ZIP entry exceeds size limit: $normalizedPath")
                                        }
                                        if (totalUncompressed > maxTotalUncompressedBytes) {
                                            throw IOException("CHARX archive exceeds uncompressed size limit")
                                        }
                                        if (headerLen < headerBuf.size) {
                                            val copyLen = minOf(headerBuf.size - headerLen, n)
                                            System.arraycopy(buf, 0, headerBuf, headerLen, copyLen)
                                            headerLen += copyLen
                                        }
                                        if (!assetOversized) {
                                            if (entryBytes > maxSingleAssetBytes || totalAssetBytes + entryBytes > maxTotalAssetBytes) {
                                                assetOversized = true
                                            } else {
                                                fos.write(buf, 0, n)
                                            }
                                        }
                                    }
                                }
                            } else {
                                while (true) {
                                    checkActive()
                                    val n = zin.read(buf)
                                    if (n <= 0) break
                                    entryBytes += n.toLong()
                                    totalUncompressed += n.toLong()
                                    if (entryBytes > maxEntryUncompressedBytes) {
                                        throw IOException("ZIP entry exceeds size limit: $normalizedPath")
                                    }
                                    if (totalUncompressed > maxTotalUncompressedBytes) {
                                        throw IOException("CHARX archive exceeds uncompressed size limit")
                                    }
                                }
                            }

                            if (assetOversized || stagedFile == null || entryBytes <= 0L) {
                                deleteTempOrWarn(stagedFile)
                                skippedAssets.add(normalizedPath)
                            } else if (isPkZipMagic(headerBuf, headerLen)) {
                                // 嵌套压缩包伪装成媒体文件，绝不接收
                                deleteTempOrWarn(stagedFile)
                                skippedAssets.add(normalizedPath)
                            } else {
                                val isImageDecl = ext in TavernCardAssetOffloader.IMAGE_EXTENSIONS
                                if (isImageDecl) {
                                    val sniffedImg = TavernCardAssetOffloader.sniffImageExt(headerBuf, headerLen)
                                    if (sniffedImg == null || !imageBoundsChecker(stagedFile, sniffedImg)) {
                                        deleteTempOrWarn(stagedFile)
                                        skippedAssets.add(normalizedPath)
                                    } else {
                                        totalAssetBytes += entryBytes
                                        stagedAssets.add(
                                            StagedCharxAsset(
                                                normalizedPath = normalizedPath,
                                                stagedFile = stagedFile,
                                                ext = sniffedImg,
                                                sizeBytes = entryBytes,
                                                isImage = true,
                                            )
                                        )
                                    }
                                } else {
                                    val sniffedAudio = TavernCardAssetOffloader.sniffAudioExt(headerBuf, headerLen)
                                    if (sniffedAudio == null) {
                                        deleteTempOrWarn(stagedFile)
                                        skippedAssets.add(normalizedPath)
                                    } else {
                                        totalAssetBytes += entryBytes
                                        stagedAssets.add(
                                            StagedCharxAsset(
                                                normalizedPath = normalizedPath,
                                                stagedFile = stagedFile,
                                                ext = sniffedAudio,
                                                sizeBytes = entryBytes,
                                                isImage = false,
                                            )
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            // 所有非白名单条目与目录条目也必须实际排空计入解压预算，防止 ZIP 炸弹与嵌套包绕过
                            var entryBytes = 0L
                            while (true) {
                                checkActive()
                                val n = zin.read(buf)
                                if (n <= 0) break
                                entryBytes += n.toLong()
                                totalUncompressed += n.toLong()
                                if (entryBytes > maxEntryUncompressedBytes) {
                                    throw IOException("ZIP entry exceeds size limit: $normalizedPath")
                                }
                                if (totalUncompressed > maxTotalUncompressedBytes) {
                                    throw IOException("CHARX archive exceeds uncompressed size limit")
                                }
                            }
                        }
                    }

                    entry = zin.nextEntry
                }
            }

            val resolvedCardJson = cardJson
            if (resolvedCardJson.isNullOrBlank()) {
                throw IOException(
                    if (hasRootManifest) missingCardJsonWithManifestMessage else missingCardJsonMessage
                )
            }

            return ExtractedCharx(
                cardJson = resolvedCardJson,
                stagedAssets = stagedAssets,
                skippedAssets = skippedAssets,
                stageDir = stageDir,
            )
        } catch (t: Throwable) {
            cleanupStageDir(stageDir, primaryError = t)
            throw t
        }
    }

    /**
     * 阶段 2：将已校验的暂存资产按业务角色发布到目标 `charx_assets`（及仅针对表情立绘角色额外复制到 `sprites`），
     * 重写 `card.json` 中的包内资产引用为 `embedded://assets/<uniqueName>` 并按明确优先级选出主图标：
     * 1. `assets` 显式 `type=icon, name=main`
     * 2. `assets` 显式声明的其他 `type=icon`
     * 3. 约定 `icon` 路径下的 `main.*`
     * 4. 约定 `icon` 路径下的其他图片
     *
     * 资产落盘实时登记至 [transaction]（未传时内部创建并在异常时逆序补偿回滚）。
     */
    internal fun commitCharxAssetsToDirs(
        extracted: ExtractedCharx,
        cardAssets: List<TavernAsset>,
        targetCharxDir: File,
        targetSpriteDir: File,
        transaction: TavernImportTransaction? = null,
        checkActive: () -> Unit = {},
        moveFile: (File, File) -> Unit = TavernCardAssetOffloader::atomicMoveOrCopy,
        copyFile: (File, File) -> Unit = TavernCardAssetOffloader::atomicCopyToNew,
    ): CommitCharxResult {
        val localTx = if (transaction == null) TavernImportTransaction() else null
        val activeTx = transaction ?: localTx!!
        val createdHere = ArrayList<File>()
        try {
            val byPath = extracted.stagedAssets.associateBy { it.normalizedPath }
            val byPathLower = extracted.stagedAssets.associateBy { it.normalizedPath.lowercase() }
            val skipped = extracted.skippedAssets.toMutableSet()

            val usedCharxNames = targetCharxDir.list().orEmpty().mapTo(HashSet()) { it.lowercase() }
            val usedSpriteNames = targetSpriteDir.list().orEmpty().mapTo(HashSet()) { it.lowercase() }

            data class CommittedPlan(
                val staged: StagedCharxAsset,
                val charxName: String,
                var spriteName: String?,
                var role: AssetRole,
            )
            val planByPath = LinkedHashMap<String, CommittedPlan>()

            fun ensureSpritePlanned(plan: CommittedPlan, preferredName: String?) {
                if (plan.spriteName != null) return
                if (plan.role != AssetRole.EMOTION) return
                if (plan.staged.ext !in SpriteRepository.SUPPORTED_EXTENSIONS) return
                val rawStem = (preferredName?.takeIf { it.isNotBlank() } ?: plan.staged.normalizedPath)
                    .substringAfterLast('/')
                    .substringBeforeLast('.')
                    .ifBlank { plan.staged.normalizedPath.substringAfterLast('/') }
                val baseStem = SpriteRepository.sanitizeAssetStem(rawStem).ifBlank { "asset" }
                val exprLabel = preferredName?.let { ExpressionLabels.labelFromFileName(it) }
                    ?: ExpressionLabels.labelFromFileName(plan.staged.normalizedPath.substringAfterLast('/'))
                val spriteStem = exprLabel ?: baseStem
                plan.spriteName = TavernCardAssetOffloader.allocateUniqueFileName(
                    spriteStem,
                    plan.staged.ext,
                    usedSpriteNames,
                )
            }

            fun planFor(staged: StagedCharxAsset, preferredName: String?, role: AssetRole): CommittedPlan {
                val key = staged.normalizedPath
                planByPath[key]?.let { existing ->
                    // 同一媒体文件被多个业务引用复用：若后续引用显式声明为 EMOTION，则补齐立绘计划
                    if (role == AssetRole.EMOTION && existing.role != AssetRole.EMOTION) {
                        existing.role = AssetRole.EMOTION
                        ensureSpritePlanned(existing, preferredName)
                    }
                    return existing
                }
                val rawStem = (preferredName?.takeIf { it.isNotBlank() } ?: staged.normalizedPath)
                    .substringAfterLast('/')
                    .substringBeforeLast('.')
                    .ifBlank { staged.normalizedPath.substringAfterLast('/') }
                val baseStem = SpriteRepository.sanitizeAssetStem(rawStem).ifBlank { "asset" }
                val charxName = TavernCardAssetOffloader.allocateUniqueFileName(baseStem, staged.ext, usedCharxNames)
                return CommittedPlan(
                    staged = staged,
                    charxName = charxName,
                    spriteName = null,
                    role = role,
                ).also {
                    ensureSpritePlanned(it, preferredName)
                    planByPath[key] = it
                }
            }

            var explicitMainIcon: CommittedPlan? = null
            var explicitIcon: CommittedPlan? = null
            var inferredMainIcon: CommittedPlan? = null
            var inferredIcon: CommittedPlan? = null
            val explicitlyClassifiedPaths = HashSet<String>()
            val explicitRoleTypes = setOf("icon", "user_icon", "background", "emotion", "expression", "sprite")

            val updatedAssets = cardAssets.mapNotNull { asset ->
                checkActive()
                val declaredType = asset.type.trim().lowercase()
                val uri = asset.uri.trim()
                if (uri.startsWith("data:", true) || TavernCardAssetOffloader.isExternalOrDefaultUri(uri)) {
                    return@mapNotNull asset.copy(uri = uri)
                }
                val lookupPath = normalizeCardAssetUriToZipPath(uri)
                val matched = lookupPath?.let { byPath[it] ?: byPathLower[it.lowercase()] }
                if (matched == null) {
                    // 相对路径和两种 embedded 拼法都必须解析到本次暂存的文件。
                    skipped.add(lookupPath ?: uri.ifBlank { asset.name })
                    null
                } else {
                    if (declaredType in explicitRoleTypes) {
                        explicitlyClassifiedPaths.add(matched.normalizedPath)
                    }
                    val role = classifyAssetRole(asset.type, asset.name, matched)
                    val plan = planFor(matched, asset.name, role)
                    // 仅显式 type=icon 声明进入显式主图标候选；路径推断的图标仅能进入 inferred 候选
                    if (matched.isImage && declaredType == "icon") {
                        if (asset.name.trim().equals("main", ignoreCase = true)) {
                            if (explicitMainIcon == null) explicitMainIcon = plan
                        } else if (explicitIcon == null) {
                            explicitIcon = plan
                        }
                    }
                    asset.copy(
                        uri = "${TavernCardAssetOffloader.EMBEDDED_ASSET_PREFIX}${plan.charxName}",
                        ext = matched.ext,
                    )
                }
            }

            val inferredSprites = mutableListOf<TavernAsset>()
            // 未显式声明业务角色的包内合法媒体资产同样落盘至 charx_assets（已显式分类的资产绝不再二次推断覆盖）
            for (staged in extracted.stagedAssets) {
                checkActive()
                val key = staged.normalizedPath
                if (key in explicitlyClassifiedPaths) continue
                val role = classifyAssetRole("", "", staged)
                val alreadyReferenced = key in planByPath
                val plan = planFor(staged, null, role)
                if (!alreadyReferenced && plan.spriteName != null) {
                    inferredSprites += TavernAsset(
                        type = "emotion",
                        name = staged.normalizedPath.substringAfterLast('/').substringBeforeLast('.'),
                        uri = TavernCardAssetOffloader.EMBEDDED_ASSET_PREFIX + plan.charxName,
                        ext = staged.ext,
                    )
                }
                if (staged.isImage && role == AssetRole.ICON) {
                    val stem = staged.normalizedPath.lowercase().substringAfterLast('/').substringBeforeLast('.')
                    if (stem == "main") {
                        if (inferredMainIcon == null) inferredMainIcon = plan
                    } else if (inferredIcon == null) {
                        inferredIcon = plan
                    }
                }
            }

            // 缺失的主图标和背景不能遮蔽有效的候选项。
            val primaryIndex = TavernCardAssetOffloader.mainAssetIndex(updatedAssets, "icon")
            val primary = updatedAssets.getOrNull(primaryIndex)
            val selectedIconPlan = if (primary != null &&
                (primary.uri.startsWith("data:", true) || primary.uri.startsWith("https://", true))
            ) null else explicitMainIcon ?: explicitIcon ?: inferredMainIcon ?: inferredIcon
            // CHARX 的默认头像由包内图片提供，转为独立 JSON 时也需保留。
            val exportableAssets = if (selectedIconPlan != null &&
                (primary == null || primary.uri.equals("ccdefault:", true))
            ) {
                val resolved = (primary ?: TavernAsset(type = "icon", name = "main")).copy(
                    ext = selectedIconPlan.staged.ext,
                    uri = TavernCardAssetOffloader.EMBEDDED_ASSET_PREFIX + selectedIconPlan.charxName,
                )
                if (primary != null) {
                    updatedAssets.toMutableList().apply { this[primaryIndex] = resolved }
                } else {
                    updatedAssets + resolved
                }
            } else updatedAssets
            var mainIconDest: File? = null

            checkActive()
            if (planByPath.isNotEmpty()) {
                TavernCardAssetOffloader.ensureDirectory(targetCharxDir)
                val needsSpriteDir = planByPath.values.any { it.spriteName != null }
                if (needsSpriteDir) TavernCardAssetOffloader.ensureDirectory(targetSpriteDir)

                for (plan in planByPath.values) {
                    checkActive()
                    val spriteName = plan.spriteName
                    if (spriteName != null) {
                        val spriteDest = File(targetSpriteDir, spriteName)
                        copyFile(plan.staged.stagedFile, spriteDest)
                        activeTx.registerFile(spriteDest)
                        createdHere.add(spriteDest)
                    }
                    val charxDest = File(targetCharxDir, plan.charxName)
                    moveFile(plan.staged.stagedFile, charxDest)
                    activeTx.registerFile(charxDest)
                    createdHere.add(charxDest)
                    if (plan === selectedIconPlan) {
                        mainIconDest = charxDest
                    }
                }
            }

            localTx?.commit()
            return CommitCharxResult(
                assets = exportableAssets + inferredSprites,
                committedFiles = createdHere,
                mainIconFile = mainIconDest,
                mainIconExt = selectedIconPlan?.staged?.ext,
                hasExplicitBackground = TavernCardAssetOffloader.mainAssetIndex(updatedAssets, "background") >= 0,
                skippedAssets = skipped.toList(),
            )
        } catch (t: Throwable) {
            localTx?.rollbackFilesSync(primaryError = t)
            throw t
        }
    }

    /**
     * 将已解压到暂存目录的 `.charx` 完成完整导入事务：
     * 解析 `card.json` -> 发布包内资产与主图标 -> Commit B 内嵌 data URI 瘦身 -> 交付 [onDeliver] -> `transaction.commit()`。
     * 交付前取消或交付失败时回滚；一旦开始交付，等待持久化与媒体提交完成。
     */
    suspend fun finishExtractedCharxImport(
        context: Context,
        filesManager: FilesManager,
        extracted: ExtractedCharx,
        transaction: TavernImportTransaction,
        mergeGreetings: Boolean,
        fallbackName: String?,
        worldbookNameFormatter: (String) -> String,
        historyInstructionLabel: String,
        depthPromptLabel: String,
        missingDataMessage: String,
        missingNameMessage: String,
        unsupportedSpecMessage: (String) -> String,
        onDeliver: suspend (TavernImportResult) -> Unit,
    ): CharxImportOutcome {
        val (parsedAssistant, lorebooks, hasFrontend) = withContext(Dispatchers.Default) {
            currentCoroutineContext().ensureActive()
            val (assistant, books) = parseTavernCardJson(
                jsonString = extracted.cardJson,
                backgroundStr = null,
                avatarUri = null,
                mergeGreetings = mergeGreetings,
                fallbackName = fallbackName,
                worldbookNameFormatter = worldbookNameFormatter,
                historyInstructionLabel = historyInstructionLabel,
                depthPromptLabel = depthPromptLabel,
                missingDataMessage = missingDataMessage,
                missingNameMessage = missingNameMessage,
                unsupportedSpecMessage = unsupportedSpecMessage,
            )
            currentCoroutineContext().ensureActive()
            val frontendDetected = detectFrontendCard(assistant, books)
            val adjusted = if (frontendDetected) {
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
            Triple(adjusted, books, frontendDetected)
        }

        val allSkipped = ArrayList<String>()
        val afterCommitAssistant: Assistant = withContext(Dispatchers.IO) {
            val ctx = currentCoroutineContext()
            ctx.ensureActive()
            val charxDir = SpriteRepository.charxAssetDir(context, parsedAssistant.id)
            val spriteDir = SpriteRepository.spriteDir(context, parsedAssistant.id)
            val cardAssets = parsedAssistant.tavernData?.assets.orEmpty()
            val commitResult = commitCharxAssetsToDirs(
                extracted = extracted,
                cardAssets = cardAssets,
                targetCharxDir = charxDir,
                targetSpriteDir = spriteDir,
                transaction = transaction,
                checkActive = { ctx.ensureActive() },
            )
            allSkipped.addAll(commitResult.skippedAssets)

            var updated = if (parsedAssistant.tavernData != null && commitResult.assets != cardAssets) {
                parsedAssistant.copy(
                    tavernData = parsedAssistant.tavernData.copy(assets = commitResult.assets)
                )
            } else {
                parsedAssistant
            }

            // 包内提取出的主图标优先于 card.json 远程头像；仅当角色卡无显式背景时同步设为背景
            val iconFile = commitResult.mainIconFile
            val iconExt = commitResult.mainIconExt
            if (iconFile != null && iconExt != null && iconFile.isFile) {
                ctx.ensureActive()
                val iconBytes = iconFile.readBytes()
                if (iconBytes.isNotEmpty()) {
                    val savedUri = filesManager.createChatFilesByByteArrays(
                        byteArrays = listOf(iconBytes),
                        displayName = "card_icon.$iconExt",
                        mimeType = TavernCardAssetOffloader.extToMime(iconExt),
                    ).firstOrNull()
                    if (savedUri != null) {
                        transaction.registerChatUri(savedUri)
                        ctx.ensureActive()
                        val savedStr = savedUri.toString()
                        updated = updated.copy(
                            avatar = Avatar.Image(savedStr),
                            background = if (updated.background == null && !commitResult.hasExplicitBackground) {
                                savedStr
                            } else {
                                updated.background
                            },
                        )
                    }
                }
            }
            updated
        }

        // 兜底处理 card.json 中可能混杂的 inline data: URI 资产与重复 Base64（共享同一 transaction）
        val offloadResult = TavernCardAssetOffloader.offloadAndSlimAssistant(
            context = context,
            assistant = afterCommitAssistant,
            filesManager = filesManager,
            transaction = transaction,
        )
        allSkipped.addAll(offloadResult.skippedAssets)

        val importResult = TavernImportResult(
            assistant = offloadResult.assistant,
            newLorebooks = lorebooks,
        )
        currentCoroutineContext().ensureActive()
        // 先交付下游再提交事务；下游交付失败由外层 withImportTransaction 统一回滚全部文件且绝不提示成功
        withContext(NonCancellable) {
            onDeliver(importResult)
            transaction.commit()
        }

        return CharxImportOutcome(
            result = importResult,
            hasFrontend = hasFrontend,
            skippedAssets = allSkipped,
        )
    }

    internal fun classifyAssetRole(
        declaredType: String,
        declaredName: String,
        staged: StagedCharxAsset,
    ): AssetRole {
        if (!staged.isImage) return AssetRole.AUDIO
        val lowerType = declaredType.trim().lowercase()
        when (lowerType) {
            "icon" -> return AssetRole.ICON
            "user_icon" -> return AssetRole.OTHER
            "emotion", "expression", "sprite" -> return AssetRole.EMOTION
            "background" -> return AssetRole.BACKGROUND
        }
        val segments = staged.normalizedPath.lowercase().split('/')
        if (segments.any { it in setOf("icon", "icons") }) return AssetRole.ICON
        if (segments.any { it in setOf("background", "backgrounds", "bg") }) return AssetRole.BACKGROUND
        if (segments.any { it in setOf("emotion", "emotions", "expression", "expressions", "sprite", "sprites") }) {
            return AssetRole.EMOTION
        }
        val candidateName = declaredName.takeIf { it.isNotBlank() }
            ?: staged.normalizedPath.substringAfterLast('/')
        if (ExpressionLabels.labelFromFileName(candidateName) != null) {
            return AssetRole.EMOTION
        }
        return AssetRole.OTHER
    }

    /**
     * 将 `card.json` `assets[].uri` 规范化为包内相对路径：
     * - 支持 CCv3 标准 `embeded://`，兼容 `embedded://` 与相对路径；
     * - 使用 RFC 3986 百分号解码（完整保留 `+` 号，不使用表单 `URLDecoder`）；
     * - 外链、`data:`、`ccdefault:` 返回 null。
     */
    internal fun normalizeCardAssetUriToZipPath(rawUri: String): String? {
        val trimmed = rawUri.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("data:", true) || TavernCardAssetOffloader.isExternalOrDefaultUri(trimmed)) return null
        val stripped = when {
            trimmed.startsWith("embeded://", true) -> trimmed.substring("embeded://".length)
            trimmed.startsWith("embedded://", true) -> trimmed.substring("embedded://".length)
            else -> trimmed
        }.substringBefore('?').substringBefore('#')
        val decoded = percentDecodePath(stripped)
            .replace('\\', '/')
            .removePrefix("/")
        return runCatching {
            normalizeAndValidateZipEntryPath(decoded, isDirectory = false)
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    /**
     * RFC 3986 URI path 百分号解码：
     * - 完整保留 `+` 与任意普通字符（含 UTF-16 代理对 / emoji）；
     * - 仅将连续合法 `%XX` 字节序列按 UTF-8 解码，非法 `%` 原样保留。
     */
    internal fun percentDecodePath(input: String): String {
        if ('%' !in input) return input
        val result = StringBuilder(input.length)
        val bytes = ByteArrayOutputStream()
        var i = 0
        while (i < input.length) {
            if (input[i] != '%') {
                result.append(input[i++])
                continue
            }
            bytes.reset()
            while (i + 2 < input.length && input[i] == '%') {
                val hi = hexVal(input[i + 1])
                val lo = hexVal(input[i + 2])
                if (hi < 0 || lo < 0) break
                bytes.write((hi shl 4) or lo)
                i += 3
            }
            if (bytes.size() == 0) {
                result.append(input[i++])
            } else {
                result.append(bytes.toByteArray().toString(StandardCharsets.UTF_8))
            }
        }
        return result.toString()
    }

    private fun hexVal(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'a'..'f' -> ch - 'a' + 10
        in 'A'..'F' -> ch - 'A' + 10
        else -> -1
    }

    private fun deleteTempOrWarn(file: File?) {
        if (file != null && file.exists() && !file.delete()) {
            runCatching { Log.w(TAG, "Failed to delete rejected staged asset: ${file.name}") }
        }
    }

    private fun isPkZipMagic(bytes: ByteArray, length: Int): Boolean =
        length >= 4 &&
            bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() &&
            ((bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()) ||
                (bytes[2] == 0x05.toByte() && bytes[3] == 0x06.toByte()) ||
                (bytes[2] == 0x07.toByte() && bytes[3] == 0x08.toByte()))
}

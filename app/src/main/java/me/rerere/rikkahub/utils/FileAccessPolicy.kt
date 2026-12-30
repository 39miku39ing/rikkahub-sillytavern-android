package me.rerere.rikkahub.utils

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URI

internal enum class FileSource { LOCAL, CONTENT, WEB, UNSUPPORTED }

internal fun classifyFileSource(source: String): FileSource {
    if (source.isBlank() || source.any { it.isISOControl() }) return FileSource.UNSUPPORTED
    if (File(source).isAbsolute) return FileSource.LOCAL
    val uri = try {
        URI(source)
    } catch (_: java.net.URISyntaxException) {
        return FileSource.UNSUPPORTED
    }
    return when (uri.scheme?.lowercase()) {
        "file" -> {
            val path = uri.path ?: return FileSource.UNSUPPORTED
            if (uri.authority == null && path.startsWith('/') && uri.query == null &&
                uri.fragment == null && !path.any { it.isISOControl() }
            ) FileSource.LOCAL else FileSource.UNSUPPORTED
        }
        "content" -> if (uri.rawAuthority.isNullOrBlank()) FileSource.UNSUPPORTED else FileSource.CONTENT
        "http", "https" -> if (uri.host.isNullOrBlank()) FileSource.UNSUPPORTED else FileSource.WEB
        else -> FileSource.UNSUPPORTED
    }
}

internal fun localFileOrNull(source: String): File? {
    if (classifyFileSource(source) != FileSource.LOCAL) return null
    return File(if (source.startsWith('/')) source else URI(source).path)
}

private fun File.isWithin(root: File): Boolean = this == root ||
    path.startsWith(root.path.trimEnd(File.separatorChar) + File.separator)

internal fun isPathWithinAllowedRoots(
    canonicalTarget: File,
    allowedCanonicalRoots: List<File>,
    deniedCanonicalRoots: List<File>,
): Boolean = deniedCanonicalRoots.none { canonicalTarget.isWithin(it) } &&
    allowedCanonicalRoots.any { canonicalTarget.isWithin(it) }

internal fun sensitiveFileRoots(dataDir: File, filesDir: File): List<File> =
    listOf("databases", "shared_prefs", "no_backup", "code_cache", "app_webview")
        .map { dataDir.resolve(it).canonicalFile } + filesDir.resolve("datastore").canonicalFile

internal fun isToolFileAllowed(
    target: File,
    dataDir: File,
    filesDir: File,
    cacheDir: File,
    externalFilesDir: File?,
    publicReadRoots: List<File>,
    share: Boolean,
): Boolean {
    if (!target.isAbsolute) return false
    val files = filesDir.canonicalFile
    val cache = cacheDir.canonicalFile
    val denied = sensitiveFileRoots(dataDir, files)
    val allowed = buildList {
        add(files.resolve("upload"))
        add(files.resolve("workspaces"))
        // Never expose the entire cache (OCR, crash reports, exports, shared_open copies, etc.).
        add(cache.resolve("workspace_share"))
        add(cache.resolve("workspace_export"))
        externalFilesDir?.let { add(it) }
        if (!share) addAll(publicReadRoots)
    }
    // A symlink replacing an allowlisted subdirectory must not expand the allowlist.
    val canonical = target.canonicalFile
    val matchingRoots = allowed.filter { canonical.isWithin(it) && it.canonicalFile == it }
    return isPathWithinAllowedRoots(canonical, matchingRoots, denied)
}

internal const val MAX_SHARED_COPY_BYTES = 50L * 1024 * 1024

internal class SharedCopyTooLarge : java.io.IOException("文件超过 50 MiB 的临时复制上限")

internal fun copyWithinLimit(
    input: InputStream,
    output: OutputStream,
    limit: Long = MAX_SHARED_COPY_BYTES,
    checkActive: () -> Unit = {},
) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var remaining = limit
    while (true) {
        checkActive()
        val read = input.read(buffer)
        if (read == -1) return
        if (read > remaining) throw SharedCopyTooLarge()
        output.write(buffer, 0, read)
        remaining -= read
    }
}

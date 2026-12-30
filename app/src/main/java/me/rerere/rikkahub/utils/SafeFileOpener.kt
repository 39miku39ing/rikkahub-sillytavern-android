package me.rerere.rikkahub.utils

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException

sealed interface OpenFileResult {
    data object Launched : OpenFileResult
    data object NotFound : OpenFileResult
    data object AccessDenied : OpenFileResult
    data object UnsupportedSource : OpenFileResult
    data object NoViewer : OpenFileResult
    data class Failed(val message: String) : OpenFileResult
}

internal fun OpenFileResult.errorMessage(): String? = when (this) {
    OpenFileResult.Launched -> null
    OpenFileResult.NotFound -> "文件不存在或已被移除"
    OpenFileResult.AccessDenied -> "没有读取或分享此文件的权限"
    OpenFileResult.UnsupportedSource -> "不支持此文件来源或路径"
    OpenFileResult.NoViewer -> "未找到可处理此文件的应用"
    is OpenFileResult.Failed -> "文件操作失败：$message"
}

internal inline fun fileActionResult(action: () -> OpenFileResult): OpenFileResult = try {
    action()
} catch (e: CancellationException) {
    throw e
} catch (_: ActivityNotFoundException) {
    OpenFileResult.NoViewer
} catch (_: SecurityException) {
    OpenFileResult.AccessDenied
} catch (_: FileNotFoundException) {
    OpenFileResult.NotFound
} catch (e: Exception) {
    OpenFileResult.Failed(e.message ?: "未知错误")
}

internal fun Context.showFileError(result: OpenFileResult) {
    result.errorMessage()?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
}

/** UI click handlers: keep the operation alive when a menu or dialog closes. */
internal fun Context.launchFileAction(action: suspend () -> OpenFileResult) {
    val owner = getActivity() as? LifecycleOwner ?: ProcessLifecycleOwner.get()
    owner.lifecycleScope.launch { showFileError(fileActionResult { action() }) }
}

internal fun Context.providerUri(file: File): Uri =
    FileProvider.getUriForFile(this, "$packageName.fileprovider", file)

// Only the camera needs write access to the single output URI.
internal class CapturePhoto : ActivityResultContracts.TakePicture() {
    override fun createIntent(context: Context, input: Uri): Intent = super.createIntent(context, input).apply {
        clipData = ClipData.newUri(context.contentResolver, "photo", input)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }
}

private suspend fun Context.readOnlyUri(file: File): Uri {
    try {
        return providerUri(file)
    } catch (_: IllegalArgumentException) {
        // Outside the configured provider roots. Never grant the original file:// URI.
    }
    if (file.length() > MAX_SHARED_COPY_BYTES) throw SharedCopyTooLarge()
    val dir = cacheDir.canonicalFile.resolve("shared_open")
    if (dir.canonicalFile != dir) throw SecurityException()
    if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw java.io.IOException("无法创建共享缓存")
    val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
    dir.listFiles()?.filter { it.isFile && it.name.startsWith("open_") }
        ?.sortedByDescending { it.lastModified() }?.drop(16)
        ?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
    val suffix = file.extension.takeIf { it.isNotEmpty() }?.let { ".$it" }.orEmpty()
    val copy = File.createTempFile("open_", suffix, dir)
    var complete = false
    try {
        val job = currentCoroutineContext()
        file.inputStream().use { input ->
            copy.outputStream().use { output -> copyWithinLimit(input, output) { job.ensureActive() } }
        }
        return providerUri(copy).also { complete = true }
    } finally {
        if (!complete) copy.delete()
    }
}

internal suspend fun Context.openLocalOrRemoteFile(source: String, mime: String? = null): OpenFileResult =
    dispatchFile(source, mime, share = false)

internal suspend fun Context.shareFile(file: File, mime: String? = null, title: String? = null): OpenFileResult =
    dispatchFile(file.absolutePath, mime, share = true, title = title)

internal suspend fun Context.shareFile(source: String, mime: String? = null): OpenFileResult =
    dispatchFile(source, mime, share = true)

internal suspend fun Context.dispatchToolFile(path: String, mime: String?, share: Boolean): OpenFileResult =
    dispatchFile(path, mime, share, tool = true)

@Suppress("DEPRECATION")
private fun Context.allowToolFile(file: File, share: Boolean): Boolean {
    val storage = Environment.getExternalStorageDirectory().canonicalFile
    val publicRoots = listOf(
        Environment.DIRECTORY_DOWNLOADS, Environment.DIRECTORY_DOCUMENTS, Environment.DIRECTORY_PICTURES,
        Environment.DIRECTORY_MOVIES, Environment.DIRECTORY_MUSIC, Environment.DIRECTORY_DCIM,
    ).map { storage.resolve(it) }
    return isToolFileAllowed(file, dataDir, filesDir, cacheDir, getExternalFilesDir(null), publicRoots, share)
}

private suspend fun Context.dispatchFile(
    source: String,
    mime: String?,
    share: Boolean,
    title: String? = null,
    tool: Boolean = false,
): OpenFileResult = fileActionResult {
    withContext(Dispatchers.IO) {
        if (tool && !File(source).isAbsolute) return@withContext OpenFileResult.UnsupportedSource
        val uri = when (classifyFileSource(source)) {
            FileSource.UNSUPPORTED -> return@withContext OpenFileResult.UnsupportedSource
            FileSource.WEB -> {
                if (share) return@withContext OpenFileResult.UnsupportedSource
                val browser = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(source).normalizeScheme(), null)
                    addCategory(Intent.CATEGORY_BROWSABLE)
                }
                return@withContext launchFileIntent(browser)
            }
            FileSource.CONTENT -> {
                val content = Uri.parse(source).normalizeScheme()
                // Opening a descriptor checks effective access, including provider-level permissions.
                contentResolver.openAssetFileDescriptor(content, "r")?.close()
                    ?: return@withContext OpenFileResult.NotFound
                content
            }
            FileSource.LOCAL -> {
                val file = localFileOrNull(source)?.canonicalFile ?: return@withContext OpenFileResult.UnsupportedSource
                if (tool) {
                    if (!allowToolFile(file, share)) return@withContext OpenFileResult.AccessDenied
                } else if (sensitiveFileRoots(dataDir, filesDir).any { file.toPath().startsWith(it.toPath()) }) {
                    return@withContext OpenFileResult.AccessDenied
                }
                if (!file.isFile) return@withContext OpenFileResult.NotFound
                if (!file.canRead()) return@withContext OpenFileResult.AccessDenied
                readOnlyUri(file)
            }
        }
        val type = mime?.takeIf { it.isNotBlank() } ?: contentResolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty())
            ?: "*/*"
        val intent = if (share) {
            Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
        } else {
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
        }
        intent.clipData = ClipData.newUri(contentResolver, uri.lastPathSegment, uri)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        launchFileIntent(if (share) Intent.createChooser(intent, title) else intent)
    }
}

private suspend fun Context.launchFileIntent(intent: Intent): OpenFileResult = withContext(Dispatchers.Main.immediate) {
    if (this@launchFileIntent !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
    OpenFileResult.Launched
}

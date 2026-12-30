package me.rerere.rikkahub.ui.components.ai

import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import me.rerere.rikkahub.utils.CapturePhoto
import me.rerere.rikkahub.utils.OpenFileResult
import me.rerere.rikkahub.utils.fileActionResult
import me.rerere.rikkahub.utils.providerUri
import me.rerere.rikkahub.utils.showFileError
import androidx.core.net.toFile
import androidx.core.net.toUri
import me.rerere.ui.toast.ToastType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.ai.ui.UIMessagePart
import me.rerere.common.android.appTempFolder
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.ui.sketch.SketchDialog
import me.rerere.ui.sketch.SketchResult
import me.rerere.rikkahub.ui.components.ui.permission.PermissionCamera
import me.rerere.rikkahub.ui.components.ui.permission.PermissionManager
import me.rerere.rikkahub.ui.components.ui.permission.rememberPermissionState
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.utils.ImageUtils
import me.rerere.rikkahub.utils.isAllowedFileType
import org.koin.compose.koinInject
import java.io.File
import kotlin.uuid.Uuid

internal data class ChatAttachmentPickerActions(
    val onTakePicture: () -> Unit,
    val onPickImage: () -> Unit,
    val onPickVideo: () -> Unit,
    val onPickAudio: () -> Unit,
    val onPickFile: () -> Unit,
    val onSketch: () -> Unit,
)

@Composable
internal fun rememberChatAttachmentPickerActions(
    inputState: ChatInputState,
    setting: Settings,
    onAttachmentAdded: () -> Unit,
): ChatAttachmentPickerActions = key(inputState) {
    // Each ChatVM owns one input state. Replace both the launchers and their jobs together.
    rememberSessionPicker(inputState, setting, onAttachmentAdded)
}

@Composable
private fun rememberSessionPicker(
    inputState: ChatInputState,
    setting: Settings,
    onAttachmentAdded: () -> Unit,
): ChatAttachmentPickerActions {
    val context = LocalContext.current
    val resources = LocalResources.current
    val toaster = LocalToaster.current
    val filesManager: FilesManager = koinInject()
    val cameraPermission = rememberPermissionState(PermissionCamera)
    PermissionManager(permissionState = cameraPermission)

    val scope = rememberCoroutineScope()
    val notifyAdded by rememberUpdatedState(onAttachmentAdded)

    fun reportFailure(name: String, unsupported: Boolean = false) {
        val message = if (unsupported) R.string.chat_input_unsupported_file_type else R.string.chat_input_file_read_failed
        toaster.show(resources.getString(message, name), type = ToastType.Error)
    }

    fun <T> importAttachments(
        sources: List<T>,
        temporary: File? = null,
        copy: suspend (T) -> Uri?,
        add: (List<Uri>) -> Unit,
    ) {
        if (sources.isEmpty()) return
        val version = inputState.draftVersion
        // Enter the cleanup block before returning ownership of a camera/crop file.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            copyPickerAttachments(
                sources, temporary, copy, filesManager::deleteChatFiles,
                canDeliver = { inputState.draftVersion == version },
            ) { copied, failures ->
                if (copied.isNotEmpty()) add(copied)
                failures.forEach { reportFailure(it.name, it.unsupported) }
                if (copied.isNotEmpty()) notifyAdded()
            }
        }
    }

    fun importMedia(uris: List<Uri>, add: (List<Uri>) -> Unit, temporary: File? = null) {
        importAttachments(uris, temporary, copy = { uri ->
            filesManager.createChatFilesByContents(listOf(uri)).firstOrNull()
                ?: throw PickerFailure(filesManager.getFileNameFromUri(uri) ?: "file")
        }, add = add)
    }

    fun importCrop(uri: Uri) {
        // useCropLauncher deletes this path immediately after this callback. A same-directory
        // rename transfers ownership without copying image bytes on the UI thread.
        val owned = takeCropOutput(uri.toFile())
        if (owned == null) reportFailure("image.png")
        else importMedia(listOf(owned.toUri()), inputState::addImages, owned)
    }

    var cameraOutputUri by remember { mutableStateOf<Uri?>(null) }
    var cameraOutputFile by remember { mutableStateOf<File?>(null) }
    val (_, launchCameraCrop) = useCropLauncher(
        onCroppedImageReady = ::importCrop,
        onCleanup = {
            cameraOutputFile?.delete()
            cameraOutputFile = null
            cameraOutputUri = null
        }
    )
    val cameraLauncher = rememberLauncherForActivityResult(CapturePhoto()) { captureSuccessful ->
        if (captureSuccessful && cameraOutputUri != null) {
            if (setting.displaySetting.skipCropImage) {
                val source = cameraOutputUri!!
                val temporary = cameraOutputFile
                cameraOutputFile = null
                cameraOutputUri = null
                importMedia(listOf(source), inputState::addImages, temporary)
            } else {
                launchCameraCrop(cameraOutputUri!!)
            }
        } else {
            cameraOutputFile?.delete()
            cameraOutputFile = null
            cameraOutputUri = null
        }
    }
    val onTakePicture: () -> Unit = {
        if (cameraPermission.allRequiredPermissionsGranted) {
            val result = fileActionResult {
                val file = context.cacheDir.resolve("camera_${Uuid.random()}.jpg")
                val uri = context.providerUri(file)
                cameraOutputFile = file
                cameraOutputUri = uri
                cameraLauncher.launch(uri)
                OpenFileResult.Launched
            }
            if (result != OpenFileResult.Launched) {
                cameraOutputFile?.delete()
                cameraOutputFile = null
                cameraOutputUri = null
                context.showFileError(result)
            }
        } else {
            cameraPermission.requestPermissions()
        }
    }

    var preCropTempFile by remember { mutableStateOf<File?>(null) }
    var preparingCrop by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            cameraOutputFile?.delete()
            preCropTempFile?.delete()
        }
    }
    val (_, launchImageCrop) = useCropLauncher(
        onCroppedImageReady = ::importCrop,
        onCleanup = {
            preCropTempFile?.delete()
            preCropTempFile = null
            preparingCrop = false
        }
    )
    val imagePickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { selectedUris ->
            if (setting.displaySetting.skipCropImage || selectedUris.size != 1) {
                importMedia(selectedUris, inputState::addImages)
            } else {
                val source = selectedUris.single()
                val version = inputState.draftVersion
                preparingCrop = true
                scope.launch {
                    var pending: File? = null
                    try {
                        val prepared = withContext(Dispatchers.IO) {
                            val file = File(context.appTempFolder, "pick_temp_${Uuid.random()}.jpg")
                            pending = file
                            if (ImageUtils.isHeifImage(context, source)) {
                                check(ImageUtils.convertHeifToJpeg(context, source, file))
                            } else {
                                checkNotNull(context.contentResolver.openInputStream(source)).use { input ->
                                    file.outputStream().use { output -> input.copyTo(output) }
                                }
                            }
                            file
                        }
                        if (inputState.draftVersion != version) {
                            preparingCrop = false
                            return@launch
                        }
                        preCropTempFile = prepared
                        launchImageCrop(prepared.toUri())
                        pending = null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        currentCoroutineContext().ensureActive()
                        Log.w("ImagePickButton", "Failed to prepare crop, using original URI", e)
                        preparingCrop = false
                        preCropTempFile = null
                        if (inputState.draftVersion == version) launchImageCrop(source)
                    } finally {
                        if (pending != null) withContext(NonCancellable + Dispatchers.IO) { pending?.delete() }
                    }
                }
            }
        }

    val videoPickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { selectedUris ->
            importMedia(selectedUris, inputState::addVideos)
        }

    val audioPickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { selectedUris ->
            importMedia(selectedUris, inputState::addAudios)
        }

    val filePickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            val documents = mutableListOf<UIMessagePart.Document>()
            importAttachments(uris, copy = { uri ->
                val fileName = filesManager.getFileNameFromUri(uri) ?: "file"
                val mime = filesManager.getFileMimeType(uri) ?: "text/plain"
                if (!isAllowedFileType(fileName, mime)) throw PickerFailure(fileName, unsupported = true)
                val local = filesManager.createChatFilesByContents(listOf(uri)).firstOrNull()
                    ?: throw PickerFailure(fileName)
                documents += UIMessagePart.Document(url = local.toString(), fileName = fileName, mime = mime)
                local
            }) {
                inputState.addFiles(documents)
            }
        }

    var showSketch by remember { mutableStateOf(false) }
    if (showSketch) {
        SketchDialog(
            onDismiss = { showSketch = false },
            onConfirm = { result ->
                showSketch = false
                importAttachments(listOf(result), copy = filesManager::createChatFileBySketch, add = inputState::addImages)
            },
        )
    }

    return ChatAttachmentPickerActions(
        onTakePicture = onTakePicture,
        onPickImage = { if (!preparingCrop) imagePickerLauncher.launch("image/*") },
        onPickVideo = { videoPickerLauncher.launch("video/*") },
        onPickAudio = { audioPickerLauncher.launch("audio/*") },
        onPickFile = { filePickerLauncher.launch(arrayOf("*/*")) },
        onSketch = { showSketch = true },
    )
}

internal fun takeCropOutput(source: File): File? {
    val owned = File(source.parentFile, "attachment_${Uuid.random()}.png")
    return owned.takeIf { source.renameTo(it) }
}

internal class PickerFailure(val name: String, val unsupported: Boolean = false) : Exception()

internal suspend fun <T, R : Any> copyPickerAttachments(
    sources: List<T>,
    temporary: File?,
    copy: suspend (T) -> R?,
    discard: (List<R>) -> Unit,
    canDeliver: () -> Boolean = { true },
    deliver: (List<R>, List<PickerFailure>) -> Unit,
) {
    // Keep ownership outside withContext: cancellation can discard its return value.
    val copied = mutableListOf<R>()
    val failures = mutableListOf<PickerFailure>()
    var delivered = false
    try {
        withContext(Dispatchers.IO) {
            for (source in sources) {
                ensureActive()
                try {
                    copied += copy(source) ?: throw PickerFailure("file")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures += e as? PickerFailure ?: PickerFailure("file")
                }
            }
        }
        currentCoroutineContext().ensureActive()
        if (!canDeliver()) return
        deliver(copied, failures)
        delivered = true
    } finally {
        if (temporary != null || (!delivered && copied.isNotEmpty())) {
            withContext(NonCancellable + Dispatchers.IO) {
                temporary?.delete()
                if (!delivered && copied.isNotEmpty()) discard(copied)
            }
        }
    }
}

/** 把画板的结果存成聊天附件。 */
internal suspend fun FilesManager.createChatFileBySketch(result: SketchResult): Uri? = withContext(Dispatchers.IO) {
    createChatFilesByByteArrays(
        byteArrays = listOf(result.encode()),
        displayName = "sketch.${result.extension}",
        mimeType = result.mimeType,
    ).firstOrNull()
}

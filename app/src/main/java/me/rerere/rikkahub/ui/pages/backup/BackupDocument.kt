package me.rerere.rikkahub.ui.pages.backup

import java.io.File
import java.io.IOException
import java.io.OutputStream

internal suspend fun writeBackupDocument(
    archive: File,
    openTarget: () -> OutputStream?,
    onSuccess: suspend () -> Unit,
) {
    try {
        val target = openTarget() ?: throw IOException("Cannot open backup destination")
        target.use { output ->
            archive.inputStream().use { it.copyTo(output) }
        }
        // Some document providers report write failures only on close.
        onSuccess()
    } finally {
        archive.delete()
    }
}

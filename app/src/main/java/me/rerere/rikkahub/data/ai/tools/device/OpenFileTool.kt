package me.rerere.rikkahub.data.ai.tools.device

import android.content.Context
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.utils.OpenFileResult
import me.rerere.rikkahub.utils.dispatchToolFile
import me.rerere.rikkahub.utils.errorMessage
import java.io.File

internal suspend fun runFileTool(context: Context, path: String?, share: Boolean, mime: String? = null): List<UIMessagePart> {
    val payload = if (path.isNullOrBlank()) {
        deviceError("Absolute path is required", "code" to "invalid_path")
    } else {
        val result = context.dispatchToolFile(path, mime, share)
        val code = when (result) {
            OpenFileResult.Launched -> null
            OpenFileResult.AccessDenied -> "access_denied"
            OpenFileResult.NotFound -> "not_found"
            OpenFileResult.UnsupportedSource -> "unsupported_source"
            OpenFileResult.NoViewer -> "no_viewer"
            is OpenFileResult.Failed -> "failed"
        }
        if (code != null) {
            deviceError(result.errorMessage() ?: code, "code" to code)
        } else buildJsonObject {
            put("success", true)
            put("path", path)
            if (share) put("size", File(path).length())
            if (mime != null) put("mime", mime)
        }
    }
    return listOf(UIMessagePart.Text(payload.toString()))
}

internal fun buildOpenFileTool(context: Context): Tool = Tool(
    name = "open_file",
    description = "Open a file in the user's OS viewer (Gallery / PDF reader / audio player / text editor). " +
        "Path accepts an absolute file path. Optional mime_type forces a specific viewer when the extension is ambiguous.",
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("path", buildJsonObject {
                    put("type", "string")
                    put("description", "Absolute path to the file")
                })
                put("mime_type", buildJsonObject {
                    put("type", "string")
                    put("description", "Optional MIME type override — defaults to the OS guess from the file extension")
                })
            },
            required = listOf("path")
        )
    },
    execute = { args ->
        val params = args.jsonObject
        runFileTool(
            context, (params["path"] as? JsonPrimitive)?.contentOrNull, share = false,
            mime = (params["mime_type"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() },
        )
    }
)

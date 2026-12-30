package me.rerere.rikkahub.ui.pages.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore

/** Bound to one WebView. The old settings map has no owner IDs and cannot safely seed a chat. */
internal data class WebChatVariables(
    val conversationId: String,
    val assistantId: String,
    val presetName: String?,
) {
    fun snapshot() = buildJsonObject {
        put("local", TavernVariableStore.getChat(conversationId))
        put("global", TavernVariableStore.getGlobal())
    }

    fun character(id: String) = TavernVariableStore.getScoped("webui:character:$id")

    // Visible floor numbers change with hidden history and swipes. Keep WebUI variables separate
    // from both the runtime's full swipe array and the message's MVU snapshot.
    private fun scopedKey(scope: String, visible: (String) -> Boolean): String? {
        val prefix = "webui:$conversationId:$assistantId"
        return when {
            scope == "character" -> "webui:character:$assistantId"
            scope == "preset" -> presetName?.takeIf { it.isNotBlank() }?.let { "webui:preset:$assistantId:$it" }
                ?: "$prefix:preset"
            scope.startsWith("message:") && visible(scope.removePrefix("message:")) -> "$prefix:$scope"
            scope == "script" || scope == "extension" || scope.startsWith("script:") ||
                scope.startsWith("extension:") -> "$prefix:$scope"
            else -> null
        }
    }

    fun read(scope: String, visible: (String) -> Boolean): JsonObject? = when (scope) {
        "chat", "local" -> TavernVariableStore.getChat(conversationId)
        "global" -> TavernVariableStore.getGlobal()
        else -> scopedKey(scope, visible)?.let(TavernVariableStore::getScoped)
    }

    fun replace(payload: String, visible: (String) -> Boolean): Boolean {
        val request = runCatching { Json.parseToJsonElement(payload) }.getOrNull() as? JsonObject ?: return false
        val scope = (request["scope"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return false
        val vars = request["vars"] as? JsonObject ?: return false
        if (vars.size > TavernVariableStore.MAX_KEYS_PER_SCOPE) return false
        if ("base" in request) {
            val base = request["base"] as? JsonObject ?: return false
            return try {
                when (scope) {
                    "chat", "local" -> TavernVariableStore.mergeChat(conversationId, base, vars)
                    "global" -> TavernVariableStore.mergeGlobal(base, vars)
                    else -> TavernVariableStore.mergeScoped(scopedKey(scope, visible) ?: return false, base, vars)
                }
                true
            } catch (_: IllegalArgumentException) {
                false // Concurrent additions can also put the merged scope over the limit.
            }
        }
        when (scope) {
            "chat", "local" -> TavernVariableStore.replaceChat(conversationId, vars)
            "global" -> TavernVariableStore.replaceGlobal(vars)
            else -> TavernVariableStore.replaceScoped(scopedKey(scope, visible) ?: return false, vars)
        }
        return true
    }
}

package me.rerere.rikkahub.data.sync

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.st.runtime.TavernVariableSnapshot
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import java.io.File
import java.security.MessageDigest

/** The runtime snapshot travels with settings, independently of optional attachments and databases. */
internal object TavernVariableBackup {
    const val ARCHIVE_PATH = "st_runtime/vars.json"
    const val PAYLOAD_PATH = "files/$ARCHIVE_PATH"
    const val DIGEST_KEY = "tavernVariablesSha256"
    const val MAX_BYTES = 64L * 1024 * 1024

    class Export(val bytes: ByteArray, val digest: String, val settings: Settings)

    fun prepare(snapshot: String, settings: Settings): Export {
        val bytes = snapshot.encodeToByteArray(throwOnInvalidSequence = true)
        require(bytes.size <= MAX_BYTES) { "Tavern variable snapshot too large" }
        val root = checkedSnapshot { TavernVariableSnapshot.decode(snapshot) }
        return Export(bytes, digest(bytes), projectLegacySettings(root, settings))
    }

    /** A missing snapshot is only valid for a legacy settings backup that never declared one. */
    fun validateStaged(file: File, fields: JsonObject): String? {
        val expected = fields[DIGEST_KEY]
        if (!file.exists()) {
            require(expected == null) { "Missing Tavern variable snapshot" }
            return null
        }
        require(file.isFile && file.length() in 1..MAX_BYTES) { "Invalid Tavern variable snapshot size" }
        val bytes = file.readBytes()
        val actual = digest(bytes)
        require(expected == null || expected == JsonPrimitive(actual)) { "Tavern variable snapshot mismatch" }
        checkedSnapshot { TavernVariableStore.validateSnapshot(bytes.decodeToString(throwOnInvalidSequence = true)) }
        return actual
    }

    /** Check the installed bytes again before committing preferences, including on journal replay. */
    fun verifyInstalled(filesDir: File, fields: JsonObject) {
        val expected = fields[DIGEST_KEY] ?: return
        val file = PendingRestore.resolveInside(filesDir, ARCHIVE_PATH)
        require(file.isFile && file.length() in 1..MAX_BYTES) { "Missing or damaged Tavern variable snapshot" }
        val hash = MessageDigest.getInstance("SHA-256")
        file.forEachBlock(64 * 1024) { buffer, length -> hash.update(buffer, 0, length) }
        require(expected == JsonPrimitive(hash.digest().toHexString())) { "Tavern variable snapshot mismatch" }
    }

    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

    private inline fun <T> checkedSnapshot(decode: () -> T): T = try {
        decode()
    } catch (_: IllegalArgumentException) {
        // Serialization exceptions can include the variable names and a fragment of the input.
        throw IllegalArgumentException("Invalid or unsupported Tavern variable snapshot")
    }

    // Older clients only read the string maps in settings.json. Never write this lossy view back to the store.
    private fun projectLegacySettings(root: TavernVariableSnapshot, settings: Settings): Settings {
        fun project(
            legacy: Map<String, String>,
            initialized: Boolean,
            values: JsonObject?,
            deleted: Set<String>,
        ): Map<String, String> = buildMap {
            if (!initialized) putAll(legacy)
            values?.forEach { (key, value) -> put(key, TavernVariableStore.stringify(value)) }
            deleted.forEach { remove(it) }
        }

        val legacy = settings.macroChatVariables
        return settings.copy(
            macroGlobalVariables = project(
                settings.macroGlobalVariables,
                root.globalInitialized,
                root.global,
                root.deletedGlobalKeys,
            ),
            macroChatVariables = (legacy.keys - root.initializedChats + root.chats.keys).associateWith { id ->
                project(
                    legacy[id].orEmpty(),
                    id in root.initializedChats,
                    root.chats[id],
                    root.deletedChatKeys[id].orEmpty(),
                )
            },
        )
    }
}

package me.rerere.rikkahub.ui.pages.assistant

import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.data.repository.memoryId
import me.rerere.rikkahub.utils.localFileOrNull
import java.io.IOException
import kotlin.uuid.Uuid

class AssistantVM(
    private val settingsStore: SettingsStore,
    private val memoryRepository: MemoryRepository,
    private val conversationRepo: ConversationRepository,
    private val filesManager: FilesManager,
    private val appScope: AppScope,
) : ViewModel() {
    val settings: StateFlow<Settings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, Settings.dummy())

    private val _isImportingCard = MutableStateFlow(false)
    val isImportingCard: StateFlow<Boolean> = _isImportingCard.asStateFlow()

    fun setImportingCard(importing: Boolean) {
        _isImportingCard.value = importing
    }

    fun updateSettings(fn: (Settings) -> Settings) {
        viewModelScope.launch {
            settingsStore.update(fn)
        }
    }

    fun addAssistant(assistant: Assistant) {
        viewModelScope.launch {
            settingsStore.update { it.copy(assistants = it.assistants.plus(assistant)) }
        }
    }

    suspend fun addAssistantWithLorebooks(assistant: Assistant, lorebooks: List<Lorebook>) =
        settingsStore.importAssistant(assistant, lorebooks)

    fun removeAssistant(assistant: Assistant) {
        // 助手移除后用户无法再触发清理，放到应用级作用域里，离开页面也要跑完
        appScope.launch {
            // 同一次更新里按最新列表校验，连续删除不会把最后一个助手也删掉
            var removed: Assistant? = null
            settingsStore.update { settings ->
                val target = settings.assistants.find { it.id == assistant.id }
                if (target == null || settings.assistants.size <= 1) return@update settings
                removed = target
                settings.copy(assistants = settings.assistants.filter { it.id != target.id })
            }
            // 真删掉了才清理关联数据
            val target = removed ?: return@launch
            filesManager.cleanupAssistantFiles(target, settingsStore)
            memoryRepository.deleteFilesOfAssistant(target.id.toString())
            conversationRepo.deleteConversationOfAssistant(target.id)
        }
    }

    fun copyAssistant(assistant: Assistant, copyMemories: Boolean = false) {
        viewModelScope.launch {
            val cloneId = Uuid.random()
            // 确认框打开期间源助手可能已经换图或被删除，不能再引用旧快照的文件。
            settingsStore.update { it.withAssistantClone(assistant.id, cloneId) }
            if (copyMemories && settingsStore.settingsFlow.value.assistants.any { it.id == cloneId }) {
                memoryRepository.copyFiles(
                    fromAssistantId = assistant.id.toString(),
                    toAssistantId = cloneId.toString(),
                )
            }
        }
    }

    fun getMemories(assistant: Assistant) = memoryRepository.getFilesFlow(assistant.memoryId)
}

internal fun Settings.withAssistantClone(sourceId: Uuid, cloneId: Uuid): Settings {
    val source = assistants.find { it.id == sourceId } ?: return this
    val clone = source.copy(
        id = cloneId,
        cardImportedAtMillis = null,
        name = "${source.name} (Clone)",
        avatar = if (source.avatar is Avatar.Image) Avatar.Dummy else source.avatar,
    )
    return copy(assistants = assistants + clone)
}

private fun Assistant.imageSources() = listOfNotNull(background, (avatar as? Avatar.Image)?.url)

// 新旧副本都可能共用同一文件；按实际路径比较，也保护同一张图兼作头像的情况。
internal fun Assistant.unreferencedFiles(current: List<Assistant>): List<String> {
    val candidates = imageSources().filter { it.startsWith("file:") }.distinct()
    if (candidates.isEmpty()) return emptyList()
    val referenced = current.asSequence().flatMap { it.imageSources() }
        .mapNotNull { localFileOrNull(it)?.canonicalFile }.toSet()
    return candidates.filter { uri ->
        val file = localFileOrNull(uri) ?: return@filter false
        file.canonicalFile !in referenced
    }
}

internal suspend fun FilesManager.cleanupAssistantFiles(old: Assistant, store: SettingsStore) {
    withContext(Dispatchers.IO) {
        try {
            val unused = old.unreferencedFiles(store.settingsFlow.value.assistants)
            if (unused.isNotEmpty()) deleteChatFiles(unused.map { it.toUri() })
        } catch (e: IOException) {
            // 无法确认引用关系时保留文件。
            Log.w("AssistantVM", "Failed to resolve assistant image paths", e)
        } catch (e: SecurityException) {
            Log.w("AssistantVM", "Cannot access assistant image files", e)
        }
    }
}

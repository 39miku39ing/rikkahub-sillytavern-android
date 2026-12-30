package me.rerere.rikkahub.service

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.event.AppEvent
import me.rerere.rikkahub.data.service.ProactiveMessageService
import me.rerere.rikkahub.data.event.AppEventBus
import org.koin.java.KoinJavaComponent
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.Job
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.completeWith
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.BuiltInTools
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.provider.Modality
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.canResumeToolExecution
import me.rerere.ai.ui.finishPendingTools
import me.rerere.ai.ui.finishWarning
import me.rerere.ai.ui.isEmptyInputMessage
import me.rerere.common.android.Logging
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID
import me.rerere.rikkahub.CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID
import me.rerere.rikkahub.R
import me.rerere.rikkahub.RouteActivity
import me.rerere.rikkahub.data.ai.GenerationChunk
import me.rerere.rikkahub.data.ai.GenerationLoop
import me.rerere.rikkahub.data.ai.MemoryConsolidationScheduler
import me.rerere.rikkahub.data.ai.TranslationHandler
import me.rerere.rikkahub.data.ai.mcp.McpManager
import me.rerere.rikkahub.data.ai.jev.JevClient
import me.rerere.rikkahub.data.ai.tools.createJudgeTool
import me.rerere.rikkahub.data.ai.prompts.TITLE_MAX_CHARS
import me.rerere.rikkahub.plugin.provider.PluginToolProvider
import me.rerere.rikkahub.data.ai.tools.LocalTools
import me.rerere.rikkahub.data.ai.tools.SubAgentHub
import me.rerere.rikkahub.data.ai.tools.createSubAgentCheckTool
import me.rerere.rikkahub.data.ai.tools.createSubAgentTool
import me.rerere.rikkahub.data.ai.tools.resultText
import me.rerere.rikkahub.data.ai.tools.LocalToolOption
import me.rerere.rikkahub.data.ai.tools.createSearchTools
import me.rerere.rikkahub.data.ai.tools.createWorkspaceTools
import me.rerere.rikkahub.data.ai.tools.createSkillTools
import me.rerere.rikkahub.data.ai.tools.LazyToolGroups
import me.rerere.rikkahub.data.ai.tools.buildLoadToolsTool
import me.rerere.rikkahub.data.ai.tools.createFileTools
import me.rerere.rikkahub.data.ai.tools.buildMemoryTools
import me.rerere.rikkahub.data.ai.tools.createShellTools
import me.rerere.rikkahub.data.ai.tools.createPythonTool
import me.rerere.rikkahub.data.ai.tools.createDatabaseQueryTool
import me.rerere.rikkahub.data.ai.tools.createCalculatorTool
import me.rerere.rikkahub.data.ai.tools.createWebFetchTool
import me.rerere.rikkahub.data.ai.tools.createTaskTools
import me.rerere.rikkahub.data.ai.tools.createConversationTools
import me.rerere.rikkahub.data.ai.tools.ChatToolFactory
import me.rerere.rikkahub.data.ai.tools.InvalidMcpServerNamesException
import me.rerere.rikkahub.data.skills.SkillManager
import me.rerere.rikkahub.data.ai.transformers.Base64ImageToLocalFileTransformer
import me.rerere.rikkahub.data.ai.transformers.CitationMarkerTransformer
import me.rerere.rikkahub.data.ai.tools.createHistoryMessageTool
import me.rerere.rikkahub.data.ai.tools.createLifeCompanionTools
import me.rerere.rikkahub.data.ai.tools.createCoupleSpaceTools
import me.rerere.rikkahub.data.ai.transformers.DocumentAsPromptTransformer
import me.rerere.rikkahub.data.ai.transformers.OcrTransformer
import me.rerere.rikkahub.data.ai.transformers.PlaceholderTransformer
import me.rerere.rikkahub.data.ai.transformers.InputMessageTransformer
import me.rerere.rikkahub.data.ai.transformers.PromptInjectionTransformer
import me.rerere.rikkahub.data.ai.transformers.TemplateTransformer
import me.rerere.rikkahub.data.ai.transformers.OutputTagCleanupTransformer
import me.rerere.rikkahub.data.ai.transformers.ThinkTagTransformer
import me.rerere.rikkahub.data.ai.transformers.TimeReminderTransformer
import me.rerere.rikkahub.data.ai.transformers.WorkspaceReminderTransformer
import me.rerere.rikkahub.data.ai.transformers.AuthorsNoteTransformer
import me.rerere.rikkahub.data.ai.transformers.TavernNativeHudTransformer
import me.rerere.rikkahub.data.ai.transformers.CrossWindowMemoryTransformer
import me.rerere.rikkahub.data.ai.transformers.PreRequestMcpHookTransformer
import me.rerere.rikkahub.data.ai.transformers.SkillAutoTriggerTransformer
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.allRegexesOf
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.datastore.resolveEffectivePersona
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.memory.CrossWindowMemoryStore
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMergedMessageNode
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.bindConfig
import me.rerere.rikkahub.data.model.withTranslation
import me.rerere.rikkahub.data.model.fillModelSnapshots
import me.rerere.rikkahub.data.model.isAwaitingToolApproval
import me.rerere.rikkahub.data.model.getAssistantOf
import me.rerere.rikkahub.data.model.getChatModelOf
import me.rerere.rikkahub.data.model.getStoredAssistantOf
import me.rerere.rikkahub.data.model.localFileUrls
import me.rerere.rikkahub.data.model.replaceRegexes
import me.rerere.rikkahub.data.st.regex.RegexPlacement
import me.rerere.rikkahub.data.st.regex.getStRegexed
import me.rerere.rikkahub.data.st.regex.mergeActiveRegexScripts
import me.rerere.rikkahub.data.st.runtime.TavernRuntimeManager
import me.rerere.ai.provider.ModelType
import me.rerere.rikkahub.data.ai.compressionSummaryOrNull
import me.rerere.rikkahub.data.model.GenerationType
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.model.withAssistantUpdate
import me.rerere.rikkahub.data.model.withoutConversationFields
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.CoupleRepository
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.data.repository.FolderRepository
import me.rerere.rikkahub.data.repository.memoryId
import me.rerere.rikkahub.web.BadRequestException
import me.rerere.rikkahub.web.NotFoundException
import me.rerere.rikkahub.utils.applyPlaceholders
import me.rerere.workspace.WorkspaceShellStatus
import me.rerere.rikkahub.utils.sendNotification
import me.rerere.rikkahub.utils.cancelNotification
import java.time.Instant
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

internal fun backgroundTextGenerationParams(
    model: Model,
    conversationId: Uuid? = null,
    reasoningLevel: ReasoningLevel = ReasoningLevel.AUTO,
): TextGenerationParams = TextGenerationParams(
    model = model,
    reasoningLevel = reasoningLevel,
    customHeaders = model.customHeaders,
    customBody = model.customBodies,
    sessionId = conversationId?.toString(),
)

private const val TAG = "ChatService"

internal fun checkCompressionFinish(finishReason: String?) {
    check(finishReason.finishWarning() == null) { "Incomplete compression response: $finishReason" }
}

internal fun Conversation.prepareEditedParts(
    messageId: Uuid,
    parts: List<UIMessagePart>,
    preprocessUser: (List<UIMessagePart>) -> List<UIMessagePart>,
): List<UIMessagePart> {
    val targetMessage = messageNodes.firstOrNull { it.messages.getOrNull(it.selectIndex)?.id == messageId }?.currentMessage
    return if (targetMessage?.role == MessageRole.USER && !targetMessage.isContextCheckpoint) {
        preprocessUser(parts)
    } else parts
}

internal fun Conversation.withSuggestionsForMessage(messageId: Uuid, suggestions: List<String>): Conversation =
    if (messageNodes.lastOrNull()?.currentMessage?.id == messageId) copy(chatSuggestions = suggestions) else this

internal fun shouldUseExternalWebSearch(assistant: Assistant, model: Model): Boolean {
    return assistant.enableWebSearch && BuiltInTools.Search !in model.tools
}

private val forkTitleSuffixRegex = Regex("""\((\d+)\)$""")

internal fun forkConversationTitle(sourceTitle: String, existingTitles: Set<String>): String {
    // 源标题已带 (N) 后缀时递增序号，避免多次 fork 后叠加成 xxx(1)(1)(1)
    val suffix = forkTitleSuffixRegex.find(sourceTitle)
    val baseTitle = suffix?.let { sourceTitle.removeRange(it.range) } ?: sourceTitle
    val start = suffix?.groupValues?.get(1)?.toIntOrNull()?.plus(1) ?: 1
    return generateSequence(start) { it + 1 }
        .map { "$baseTitle($it)" }
        .first { it !in existingTitles }
}

internal suspend fun ConversationSessionManager.updateLoadedMetadata(
    conversationId: Uuid,
    load: suspend (Uuid) -> Conversation?,
    update: (Conversation) -> Conversation,
    persist: suspend (Conversation) -> Unit,
) {
    withSession(conversationId) { session ->
        session.initialize {
            load(conversationId) ?: throw NotFoundException("Conversation not found")
        }
        session.updateMetadata(update, persist)
    }
}

internal fun ConversationSession.clearFolderIfMatching(folderId: Uuid) {
    updateDraftState { latest ->
        if (latest.folderId == folderId) latest.copy(folderId = null) else latest
    }
}

// GenerationLoop resumes tools from the last message only. Leave the whole turn intact,
// including the interval between the last approval and execution of the approved tools.
private val Conversation.blocksSubAgentDelivery: Boolean
    get() = isAwaitingToolApproval || interruptedReply != null ||
        messageNodes.lastOrNull()?.currentMessage?.getTools()?.any { it.canResumeExecution } == true

internal fun ConversationSession.readySubAgentResults(hub: SubAgentHub): List<SubAgentHub.Run> {
    if (deleted || getJob() != null || messageQueue.state.value.paused) return emptyList()
    val results = hub.recent(id.toString(), limit = Int.MAX_VALUE)
        .filter { !it.picked && it.state != SubAgentHub.State.RUNNING }
    if (results.isEmpty() || state.value.blocksSubAgentDelivery) return emptyList()
    return results.asReversed()
}

internal suspend fun ConversationSession.deliverSubAgentResult(
    run: SubAgentHub.Run,
    load: suspend (Uuid) -> Conversation?,
    saveLocked: suspend (Conversation) -> Boolean,
    generate: () -> Unit,
) {
    getJob()?.join()
    if (deleted || run.picked) return
    // A cold callback has no authority to create a draft or seed it with preset messages.
    initialize { load(id) ?: throw CancellationException("Conversation no longer exists") }
    saveMutex.withLock {
        val latest = state.value
        if (deleted || run.picked || !contentTrusted || latest.messageLoadIncomplete) return@withLock
        // Keep it unpicked in the bounded hub. A successful turn will retry delivery without
        // retaining a session or a suspended coroutine while the user considers approval.
        if (getJob() != null || latest.blocksSubAgentDelivery) return@withLock
        val result = UIMessage(
            role = MessageRole.SYSTEM,
            parts = listOf(UIMessagePart.Text(run.resultText())),
            name = run.assistantName.takeIf { it.isNotBlank() },
        ).toMessageNode()
        if (!saveLocked(latest.copy(messageNodes = latest.messageNodes + result))) return@withLock
        run.picked = true
        synchronized(this) {
            val queue = messageQueue.state.value
            if (!deleted && getJob() == null && !queue.paused && queue.messages.isEmpty() &&
                !state.value.isAwaitingToolApproval
            ) generate()
        }
    }
}

internal fun Assistant.greetingChoices(): List<String> {
    val card = tavernData ?: return emptyList()
    return (listOf(card.firstMessage) + card.alternateGreetings).filter { it.isNotBlank() }
}

internal fun Assistant.initialGreetingId(index: Int, partIndex: Int, awaitingPicker: Boolean): String? {
    if (awaitingPicker || (mergeGreetings && index != 0)) return null
    return "${presetMessages[index].id}:$partIndex"
}

internal fun createForkConversation(
    source: Conversation,
    messageNodes: List<MessageNode>,
    existingTitles: Set<String> = emptySet(),
): Conversation = Conversation(
    id = Uuid.random(),
    assistantId = source.assistantId,
    title = forkConversationTitle(source.title, existingTitles),
    messageNodes = messageNodes,
    customSystemPrompt = source.customSystemPrompt,
    modeInjectionIds = source.modeInjectionIds,
    lorebookIds = source.lorebookIds,
    config = source.config,
    workspaceCwd = source.workspaceCwd,
    folderId = source.folderId,
)

// Keep the callback type out of the primary constructor's PSI: UAST 32.4 treats its
// function-type parameter as a constructor property during release lint analysis.
typealias SignatureRetryAction = (Uuid) -> Unit

data class ChatError(
    val id: Uuid = Uuid.random(),
    val title: String? = null,
    val error: Throwable,
    val conversationId: Uuid? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val solution: ChatErrorSolution? = null,
    val retryWithoutSignatures: SignatureRetryAction? = null,
)

enum class ChatErrorSolution {
    CheckFastModelSettings,
}

private val inputTransformers by lazy {
    listOf(
        TimeReminderTransformer,
        PromptInjectionTransformer,
        AuthorsNoteTransformer,
        TavernNativeHudTransformer,
        PlaceholderTransformer,
        DocumentAsPromptTransformer,
        OcrTransformer,
        SkillAutoTriggerTransformer,
    )
}

private val outputTransformers by lazy {
    listOf(
        // 先清理 setvar 等标记，思考块识别才匹配得上开头
        OutputTagCleanupTransformer,
        CitationMarkerTransformer,
        ThinkTagTransformer,
        Base64ImageToLocalFileTransformer,
    )
}

class ChatService(
    private val context: Application,
    private val appScope: AppScope,
    private val appEventBus: AppEventBus,
    private val settingsStore: SettingsStore,
    private val conversationRepo: ConversationRepository,
    private val memoryRepository: MemoryRepository,
    private val workspaceRepository: WorkspaceRepository,
    private val generationLoop: GenerationLoop,
    private val memoryConsolidationScheduler: MemoryConsolidationScheduler,
    private val translationHandler: TranslationHandler,
    private val templateTransformer: TemplateTransformer,
    private val providerManager: ProviderManager,
    private val chatToolFactory: ChatToolFactory,
    private val localTools: LocalTools,
    val mcpManager: McpManager,
    private val filesManager: FilesManager,
    private val skillManager: SkillManager,
    private val folderRepository: FolderRepository,
    private val crossWindowMemoryTransformer: CrossWindowMemoryTransformer,
    private val crossWindowMemoryStore: CrossWindowMemoryStore,
    private val coupleRepository: CoupleRepository,
    private val pluginToolProvider: PluginToolProvider,
    private val jevClient: JevClient,
) {
    // workspace 系统提示注入 (依赖 workspaceRepository, 故在类内构造)
    private val workspaceReminderTransformer = WorkspaceReminderTransformer(workspaceRepository)

    // 发消息前自动跑一次 MCP 工具并注入当轮上下文（结果不落库）
    private val preRequestMcpHookTransformer = PreRequestMcpHookTransformer(mcpManager)

    // 主线程 Handler：用于把 LifecycleRegistry 的注册/注销强制派发到主线程
    private val mainHandler = Handler(Looper.getMainLooper())

    // 后台子代理：派活即返回，跑完再把结果交回对话
    private val subAgentHub = SubAgentHub()

    private val sessionManager = ConversationSessionManager(
        scope = appScope,
        createInitialConversation = { id ->
            Conversation.ofId(id, assistantId = settingsStore.settingsFlow.value.getCurrentAssistant().id)
        },
        onGenerationFinished = ::onSessionGenerationFinished,
        onSessionRemoved = memoryConsolidationScheduler::onConversationLeft,
    )

    private fun onSessionGenerationFinished(session: ConversationSession, cause: Throwable?) {
        // 取消只来自停止（已自行暂停）或删除，这里再暂停会盖掉停止后用户发送时恢复的队列
        if (cause != null && cause !is CancellationException) session.messageQueue.pause()
        if (session.state.value.currentMessages.any { message ->
                message.parts.any { it is UIMessagePart.Tool && it.isPending }
            }) {
            session.messageQueue.failReplyWaiters(context.getString(R.string.chat_page_voice_tool_approval))
        }
        appScope.launch {
            dispatchNextQueuedMessage(session.id)
            if (cause == null && sessionManager.get(session.id) === session) {
                session.readySubAgentResults(subAgentHub).forEach(::onSubAgentRunFinished)
            }
        }
    }

    private val database: AppDatabase by lazy {
        KoinJavaComponent.get<AppDatabase>(AppDatabase::class.java)
    }

    // 错误状态
    private val _errors = MutableStateFlow<List<ChatError>>(emptyList())
    val errors: StateFlow<List<ChatError>> = _errors.asStateFlow()

    fun addError(
        error: Throwable,
        conversationId: Uuid? = null,
        title: String? = null,
        solution: ChatErrorSolution? = null,
        retryWithoutSignatures: SignatureRetryAction? = null,
    ) {
        if (error is CancellationException) return
        _errors.update {
            it + ChatError(
                title = title, error = error, conversationId = conversationId, solution = solution,
                retryWithoutSignatures = retryWithoutSignatures,
            )
        }
    }

    fun dismissError(id: Uuid) {
        _errors.update { list -> list.filter { it.id != id } }
    }

    fun clearAllErrors() {
        _errors.value = emptyList()
    }

    // 生成完成流
    private val _generationDoneFlow = MutableSharedFlow<Uuid>()
    val generationDoneFlow: SharedFlow<Uuid> = _generationDoneFlow.asSharedFlow()

    // 前台状态管理
    private val _isForeground = MutableStateFlow(false)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()
    private val generationForegroundActive = java.util.concurrent.atomic.AtomicBoolean(false)

    private val lifecycleObserver = LifecycleEventObserver { _, event ->
        when (event) {
            Lifecycle.Event.ON_START -> {
                _isForeground.value = true
                stopGenerationForeground()
            }
            Lifecycle.Event.ON_STOP -> _isForeground.value = false
            else -> {}
        }
    }

    // 注册/注销 ProcessLifecycleOwner 观察者必须在主线程执行（LifecycleRegistry 的硬性约束，
    // 违规会抛 IllegalStateException: Method addObserver must be called on the main thread）。
    // 本类由 Koin 以 single 形式提供，可能被后台线程首次解析（如主动消息前台服务在
    // Dispatchers.IO 上取依赖），因此这里统一派发到主线程，绝不依赖调用方线程。
    private fun registerLifecycleObserver() {
        mainHandler.post {
            runCatching { ProcessLifecycleOwner.get().lifecycle.addObserver(lifecycleObserver) }
                .onFailure { Log.w(TAG, "addObserver failed", it) }
        }
    }

    init {
        registerLifecycleObserver()
        // 酒馆运行时 {{model}} / {{current_model}} 宏的宿主模型来源
        TavernRuntimeManager.generationModelIdsSupplier = {
            val settings = settingsStore.settingsFlow.value
            val out = LinkedHashSet<String>()
            settings.providers.filter { it.enabled }.forEach { provider ->
                provider.models.filter { it.type == ModelType.CHAT }.forEach { model ->
                    val name = model.displayName.ifBlank { model.modelId }
                    if (name.isNotBlank()) out.add(name)
                }
            }
            out.toList()
        }
        TavernRuntimeManager.currentModelIdSupplier = {
            val settings = settingsStore.settingsFlow.value
            settings.findModelById(settings.chatModelId)?.let { it.displayName.ifBlank { it.modelId } }
        }
    }

    fun cleanup() = runCatching {
        // removeObserver 同样限定主线程；先摘链再清理会话，避免主线程回调命中已清空的会话表。
        mainHandler.post {
            runCatching { ProcessLifecycleOwner.get().lifecycle.removeObserver(lifecycleObserver) }
        }
        sessionManager.cleanup()
    }

    // ---- Session 管理 ----

    /**
     * 新建 session 时的初始内容。
     *
     * **必须优先从数据库读**，不能凭空造一个空会话。
     *
     * 原来的写法是 `Conversation.ofId(id, assistantId)`——零条 messageNodes。
     * 内存里没有该会话的 session 时（进程被系统回收后是常态），任何
     * 「取 session 当前状态 -> 再写回数据库」的调用都会拿这个空会话
     * 覆盖掉真实历史。这不是假想：主动消息的异常清理路径就这么干过，
     * 把用户的几千条记录连同记忆一起清零了。
     *
     * 这里改成同步读一次数据库。用 runBlocking 是因为调用方
     * （getConversationFlow / updateConversationState）大量出现在
     * 非挂起上下文里，改成 suspend 会波及几十处调用点；而这一步只在
     * **首次创建 session** 时发生一次，之后都命中 sessions 缓存。
     *
     * 读不到才退回空会话（真·新会话场景）。
     */
    /**
     * 加载会话初始内容，同时告知调用方「这份内容可不可信」。
     *
     * 返回的 Boolean 是**安全关键**，不是可选信息：false 表示数据库读取
     * 失败、当前内容只是兜底空壳，绝不能写回数据库。
     */
    private fun loadInitialConversationTrusted(id: Uuid, fallbackAssistantId: Uuid): Pair<Conversation, Boolean> {
        // 重试而不是立刻退空。
        //
        // 退空会话的代价极高：任何「取 session 状态再写回」的调用都会
        // 把真实历史覆盖掉，并且把它改挂到 fallbackAssistantId 名下。
        // 数据库读失败通常是瞬时竞争，重试一次基本就好。
        repeat(3) { attempt ->
            try {
                val loaded = kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                    conversationRepo.getConversationById(id)
                }
                if (loaded != null) return loaded to true
                // 读到了 null。这是一次**成功的查询**，只是没有这行记录，
                // 所以按「确实是新会话」处理，内容可信。
                return Conversation.ofId(id = id, assistantId = fallbackAssistantId) to true
            } catch (e: Exception) {
                Log.e(TAG, "loadInitialConversation attempt ${attempt + 1} failed for $id", e)
                if (attempt < 2) {
                    runCatching { Thread.sleep(60L * (attempt + 1)) }
                }
            }
        }
        // 三次都读失败 = 数据库出问题了。此时给一个空壳**并标记为不可信**，
        // 让后续所有写回都被拒绝。宁可这一轮什么都不保存，也不能拿空壳
        // 去覆盖真实历史。
        Log.e(
            TAG,
            "loadInitialConversation failed 3x for $id; session content marked UNTRUSTED. " +
                "All saves for this session will be refused until it reloads.",
        )
        return Conversation.ofId(id = id, assistantId = fallbackAssistantId) to false
    }

    // ---- 引用管理 ----

    fun addConversationReference(conversationId: Uuid) {
        sessionManager.acquire(conversationId)
    }

    fun removeConversationReference(conversationId: Uuid) {
        sessionManager.release(conversationId)
    }

    private fun launchWithConversationReference(
        conversationId: Uuid,
        block: suspend () -> Unit
    ): Job = appScope.launch {
        addConversationReference(conversationId)
        try {
            block()
        } finally {
            removeConversationReference(conversationId)
        }
    }

    // ---- 对话状态访问 ----

    fun getConversationFlow(conversationId: Uuid): StateFlow<Conversation> {
        val session = sessionManager.getOrCreate(conversationId)
        // 上次建 session 时数据库读失败过，内容不可信。这里顺手重试一次，
        // 成功后把真实内容填回去并恢复可信标记。
        //
        // 没有这段，一次瞬时读失败会让这个会话**永久拒绝保存**——不会
        // 丢数据，但用户会发现改动存不上，那是另一种坏体验。
        if (!session.contentTrusted) {
            appScope.launch(Dispatchers.IO) {
                runCatching {
                    conversationRepo.getConversationById(conversationId)
                }.getOrNull()?.let { fresh ->
                    // 期间可能已经有别的写入，别把更新的状态盖掉
                    if (!session.contentTrusted) {
                        Log.i(TAG, "rehydrate session $conversationId after recovery")
                        session.rehydrate(fresh)
                    }
                }
            }
        }
        return session.state
    }

    /**
     * 该对话当前是否有前台生成在跑。
     *
     * 给后台任务（主动消息）用的**只读**查询。它不创建 session、不注册
     * job、不改任何状态——后台任务要的只是「现在能不能安全地写这个对话」，
     * 借用 session 那套机制反而会引入空会话、job 泄漏、idle 回收等一堆问题。
     */
    fun isGenerating(conversationId: Uuid): Boolean {
        return sessionManager.get(conversationId)?.isGenerating == true
    }

    internal fun existingSession(id: Uuid): ConversationSession? = sessionManager.get(id)

    /**
     * 外部（主动消息等后台任务）写库后，把新内容同步进已打开的 session。
     *
     * 页面读的是内存 session，只更新数据库不会让聊天窗口刷新，表现为
     * 「日志显示已发送，窗口里看不到」。这里只同步已存在且空闲的 session，
     * 不凭空创建，也不碰正在生成的会话。
     */
    fun publishConversationUpdate(conversation: Conversation) {
        val session = sessionManager.get(conversation.id) ?: return
        if (session.isGenerating) return
        synchronized(session) { session.publishCommitted(conversation) }
    }

    fun getGenerationJobStateFlow(conversationId: Uuid): Flow<Job?> {
        return sessionManager.getConversationJobs()
            .map { it[conversationId] }
            .distinctUntilChanged()
    }

    fun getProcessingStatusFlow(conversationId: Uuid): StateFlow<String?> {
        return sessionManager.getOrCreate(conversationId).processingStatus
    }

    fun getConversationJobs(): Flow<Map<Uuid, Job?>> = sessionManager.getConversationJobs()

    private fun launchGenerationJob(
        conversationId: Uuid,
        keepAliveInBackground: Boolean = true,
        block: suspend () -> Unit,
    ): Job {
        if (!keepAliveInBackground) return appScope.launch(start = CoroutineStart.LAZY) { block() }

        return appScope.launch(start = CoroutineStart.LAZY) {
            val generationId = Uuid.random()
            val foregroundStarted = ChatGenerationForegroundService.acquire(
                context = context,
                generationId = generationId,
                conversationId = conversationId,
            )
            try {
                block()
            } finally {
                if (foregroundStarted) {
                    ChatGenerationForegroundService.release(context, generationId)
                }
            }
        }
    }

    // ---- 初始化对话 ----

    /** 群聊已经按成员选好了开场白，不再执行当前单聊助手的开场白宏。 */
    suspend fun initializeGroupConversation(draft: Conversation) {
        sessionManager.withSession(draft.id) { session ->
            session.initialize { loadConversation(draft.id) ?: draft }
            session.saveMutex.withLock {
                saveConversationLocked(draft.id, session.state.value, session, insertOnly = true)
            }
        }
    }

    suspend fun selectDraftGreeting(id: Uuid, expectedNodes: List<MessageNode>, text: String) {
        val session = sessionManager.get(id) ?: return
        val settings = settingsStore.awaitLoaded()
        val assistant = settings.getAssistantById(session.state.value.assistantId) ?: return
        val preset = assistant.presetMessages.firstOrNull { it.role == MessageRole.ASSISTANT && it.toText() == text }
        if (preset == null && text !in assistant.greetingChoices()) return
        session.resolveDraftGreeting(expectedNodes) {
            val processed = PlaceholderTransformer.substituteGreetingMacros(
                context, settings, assistant, text, id, "selection:${java.util.UUID.nameUUIDFromBytes(text.toByteArray())}",
            )
            preset?.copy(parts = listOf(UIMessagePart.Text(processed))) ?: UIMessage.assistant(processed)
        }
    }

    suspend fun initializeConversation(conversationId: Uuid) {
        sessionManager.withSession(conversationId) { session ->
            ensureInitialized(session)
            settingsStore.selectAssistant(session.state.value.assistantId)

        }
    }

    private suspend fun ensureInitialized(session: ConversationSession) {
        session.initialize {
            loadConversation(session.id) ?: run {
                // 新建对话, 并添加预设消息
                val settings = settingsStore.awaitLoaded()
                val assistant = settings.getCurrentAssistant()
                val awaitingPicker = assistant.greetingChoices().size > 1
                // 开场白不经过生成管线，插入前先替换宏（{{user}}/{{char}} 等），否则界面显示原文
                val presetMessages = assistant.presetMessages.mapIndexed { index, msg ->
                    // 多开场白选择前仅预览，确认或关闭选择器时再提交选中的一条。
                    msg.copy(parts = msg.parts.mapIndexed { partIndex, part ->
                        if (part is UIMessagePart.Text) {
                            part.copy(
                                text = PlaceholderTransformer.substituteGreetingMacros(
                                    context = context,
                                    settings = settings,
                                    assistant = assistant,
                                    text = part.text,
                                    conversationId = session.id,
                                    greetingId = assistant.initialGreetingId(index, partIndex, awaitingPicker),
                                )
                            )
                        } else {
                            part
                        }
                    })
                }
                val conversation = Conversation.ofId(
                    id = session.id,
                    assistantId = assistant.id,
                    newConversation = true
                )
                val draftFolderId = session.state.value.folderId
                // 合并开场白：几条开场白是同一条消息的多个 swipe，而不是几条独立消息
                if (assistant.mergeGreetings && presetMessages.size > 1) {
                    conversation.copy(
                        messageNodes = listOf(presetMessages.toMergedMessageNode()),
                        folderId = draftFolderId,
                    )
                } else {
                    conversation.copy(folderId = draftFolderId).updateCurrentMessages(presetMessages)
                }
            }
        }
    }

    // 引入会话配置之前创建的会话没有固定配置，加载时按助手当前的值补上，之后不再随助手变化。
    private suspend fun loadConversation(conversationId: Uuid): Conversation? {
        val conversation = conversationRepo.getConversationById(conversationId) ?: return null
        // settingsFlow 在启动初期还是占位值，固定配置必须基于真实设置
        val bound = conversation.bindConfig(settingsStore.awaitLoaded())
        if (bound !== conversation) conversationRepo.updateConversationConfig(bound)
        return bound
    }

    // ---- 发送消息 ----

    fun getMessageQueueFlow(conversationId: Uuid): StateFlow<MessageQueueState> =
        sessionManager.getOrCreate(conversationId).messageQueue.state

    fun removeQueuedMessage(conversationId: Uuid, messageId: Uuid) {
        sessionManager.get(conversationId)?.messageQueue?.remove(messageId)?.let(::cleanupQueuedAttachments)
        dispatchNextQueuedMessage(conversationId)
    }

    fun beginEditQueuedMessage(conversationId: Uuid, messageId: Uuid): QueuedMessage? =
        sessionManager.get(conversationId)?.messageQueue?.beginEdit(messageId)

    fun finishEditQueuedMessage(
        conversationId: Uuid,
        messageId: Uuid,
        parts: List<UIMessagePart>? = null
    ) {
        sessionManager.get(conversationId)?.messageQueue?.finishEdit(messageId, parts)
            ?.let(::cleanupQueuedAttachments)
        dispatchNextQueuedMessage(conversationId)
    }

    private fun cleanupQueuedAttachments(previous: QueuedMessage) {
        val candidates = previous.parts.localFileUrls()
        if (candidates.isEmpty()) return
        appScope.launch {
            try {
                // 未打开的会话及未选中的分支也可能引用同一附件。
                val persistedReferences =
                    candidates.filter { conversationRepo.hasFileReference(it) }.toSet()
                // 数据库查询挂起期间队列可能已推进，删除前重新读取内存引用。
                val currentSessions = sessionManager.snapshot()
                val unusedFiles = unreferencedQueuedAttachmentUrls(
                    previous = previous,
                    conversations = currentSessions.map { it.state.value },
                    pendingMessages = currentSessions.flatMap {
                        it.messageQueue.state.value.messages + listOfNotNull(it.submittingMessage)
                    },
                ) - persistedReferences
                if (unusedFiles.isNotEmpty()) {
                    filesManager.deleteChatFiles(unusedFiles.map { it.toUri() })
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // 无法确认引用时保留文件，避免误删。
                Log.w(TAG, "Failed to clean queued attachments", e)
            }
        }
    }

    fun resumeMessageQueue(conversationId: Uuid) {
        sessionManager.get(conversationId)?.messageQueue?.resume()
        dispatchNextQueuedMessage(conversationId)
    }

    fun sendMessage(conversationId: Uuid, content: List<UIMessagePart>, answer: Boolean = true) {
        if (content.isEmptyInputMessage()) return
        val session = sessionManager.getOrCreate(conversationId)
        synchronized(session) {
            if (session.deleted) return
            if (session.messageQueue.state.value.messages.isEmpty()) session.messageQueue.resume()
            session.messageQueue.enqueue(content, answer)
            dispatchNextQueuedMessage(conversationId)
        }
    }

    /** Enqueue immediately; the result belongs to this item even after edits or later turns. */
    fun enqueueVoiceMessage(conversationId: Uuid, text: String): Deferred<String?> {
        val session = sessionManager.getOrCreate(conversationId)
        val reply = CompletableDeferred<String?>()
        synchronized(session) {
            if (session.deleted) return reply.apply { complete(null) }
            check(text.isNotBlank()) { context.getString(R.string.chat_page_voice_empty) }
            check(!session.messageQueue.state.value.paused || session.messageQueue.state.value.messages.isEmpty()) {
                context.getString(R.string.chat_page_voice_resume_queue)
            }
            check(session.state.value.currentMessages.none { message ->
                message.parts.any { it is UIMessagePart.Tool && it.isPending }
            }) { context.getString(R.string.chat_page_voice_tools_before_resume) }
            if (session.messageQueue.state.value.messages.isEmpty()) session.messageQueue.resume()
            session.messageQueue.enqueue(listOf(UIMessagePart.Text(text)), reply = reply)
            dispatchNextQueuedMessage(conversationId)
        }
        return reply
    }

    private fun dispatchNextQueuedMessage(conversationId: Uuid): Job? {
        val session = sessionManager.get(conversationId) ?: return null
        synchronized(session) {
            // A pending tool approval is still part of the current turn.
            if (session.getJob() != null || session.state.value.currentMessages.any { message ->
                    message.parts.any { it is UIMessagePart.Tool && it.isPending }
                }) return null
            val next = session.messageQueue.takeNext() ?: return null
            session.submittingMessage = next
            return sendQueuedMessage(session, next)
        }
    }

    private fun sendQueuedMessage(session: ConversationSession, queued: QueuedMessage): Job {
        val conversationId = session.id
        val content = queued.parts
        val answer = queued.answer
        val job = launchGenerationJob(
            conversationId = conversationId,
            keepAliveInBackground = answer,
        ) {
            try {
                ensureInitialized(session)
                check(!session.state.value.messageLoadIncomplete) { context.getString(R.string.chat_history_incomplete) }
                finishInterruptedPendingTools(conversationId)

                val settings = settingsStore.awaitLoaded()

                // 用户发消息即视为"回复"：重置主动消息计时器（异步执行，不阻塞发送主流程）
                if (settings.proactiveMessageSetting.enabled) {
                    appScope.launch {
                        runCatching {
                            ProactiveMessageService.resetTimer(context, settings.proactiveMessageSetting.normalized())
                        }
                    }
                }
                val currentConversation = session.saveMutex.withLock {
                    if (session.deleted) throw CancellationException("Conversation deleted")
                    val current = session.state.value
                    check(!current.messageLoadIncomplete) { context.getString(R.string.chat_history_incomplete) }
                    val assistant = settings.getAssistantById(current.assistantId) ?: settings.getCurrentAssistant()
                    val processed = preprocessUserInputParts(content, assistant, settings, current.modeInjectionIds, current.lorebookIds)
                    val message = UIMessage(role = MessageRole.USER, parts = processed).toMessageNode()
                    val updated = current.copy(messageNodes = current.messageNodes + message)
                    val saved = saveConversationLocked(conversationId, updated, session, submission = queued)
                    check(saved) { context.getString(R.string.chat_history_incomplete) }
                    current
                }

                // 开始补全
                if (answer) {
                    handleMessageComplete(conversationId)
                }

                queued.reply?.completeWith(runCatching {
                    val messages = session.state.value.currentMessages
                    check(!session.messageQueue.state.value.paused) { context.getString(R.string.chat_page_voice_generation_failed) }
                    check(messages.none { message -> message.parts.any { it is UIMessagePart.Tool && it.isPending } }) {
                        context.getString(R.string.chat_page_voice_tool_approval)
                    }
                    val previousIds = currentConversation.currentMessages.map { it.id }.toSet()
                    messages.filter { it.id !in previousIds && it.role == MessageRole.ASSISTANT }
                        .joinToString("\n") { it.toText() }
                })
                // Voice owns playback, including when its observer has already left the page.
                // The ordinary autoplay collector must not read a late voice reply again.
                if (queued.reply == null) _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                queued.reply?.completeExceptionally(e)
                e.printStackTrace()
                if (e is CancellationException) throw e
                session.messageQueue.pause()
                addError(e, conversationId, title = context.getString(R.string.error_title_send_message))
            }
        }
        job.invokeOnCompletion { cause ->
            if (cause != null) queued.reply?.completeExceptionally(cause)
            session.finishSubmission(queued)
        }
        session.setJob(job)
        return job
    }

    /**
     * 插入指定角色消息（不触发生成）
     *
     * 用于 /sys（系统消息）和 /sendas（以助手身份发言）等官方斜杠命令
     */
    fun insertMessage(
        conversationId: Uuid,
        role: MessageRole,
        content: List<UIMessagePart>,
        name: String? = null,
        at: Int? = null,
    ) {
        if (content.isEmptyInputMessage()) return

        val session = sessionManager.getOrCreate(conversationId)
        val previousJob = session.getJob()
        previousJob?.cancel()

        val job = appScope.launch {
            try {
                previousJob?.join()
                finishInterruptedPendingTools(conversationId)

                val settings = settingsStore.awaitLoaded()
                mutateMessages(conversationId) { currentConversation ->
                // 官方：/send 应用 USER_INPUT 正则，/sendas 应用 SLASH_COMMAND 正则（本地无 SLASH_COMMAND placement，映射 ASSISTANT scope），/sys 不应用
                val scope = when (role) {
                    MessageRole.USER -> AssistantAffectScope.USER
                    MessageRole.ASSISTANT -> AssistantAffectScope.ASSISTANT
                    else -> null
                }
                val processedContent = if (scope != null) {
                    val assistant = settings.getAssistantById(currentConversation.assistantId)
                        ?: settings.getCurrentAssistant()
                    // 按插入位置换算官方深度语义（1 = 最新一条）
                    val insertDepth = if (at == null) {
                        1
                    } else {
                        val index = when {
                            at < 0 -> (currentConversation.messageNodes.size + at).coerceIn(0, currentConversation.messageNodes.size)
                            else -> at.coerceIn(0, currentConversation.messageNodes.size)
                        }
                        currentConversation.messageNodes.size + 1 - index
                    }
                    // Global rules already run in allRegexesOf below. Only add preset/card scripts here.
                    val activeScripts = mergeActiveRegexScripts(settings, assistant, currentConversation.modeInjectionIds,
                        global = emptyList(), conversationLorebookIds = currentConversation.lorebookIds)
                    content.map { part ->
                        if (part is UIMessagePart.Text) {
                            // 助手正文保留原文；普通输出规则只在请求和显示副本执行。
                            val afterLegacy = if (scope == AssistantAffectScope.USER) part.text.replaceRegexes(
                                settings.allRegexesOf(assistant, currentConversation.modeInjectionIds, currentConversation.lorebookIds),
                                scope, visual = false, depth = insertDepth,
                            ) else part.text
                            part.copy(
                                text = afterLegacy.getStRegexed(
                                    scripts = activeScripts,
                                    placement = if (scope == AssistantAffectScope.USER) RegexPlacement.USER_INPUT else RegexPlacement.SLASH_COMMAND,
                                    isPrompt = false,
                                    depth = insertDepth,
                                )
                            )
                        } else {
                            part
                        }
                    }
                } else {
                    content
                }
                val node = UIMessage(
                    role = role,
                    parts = processedContent,
                    name = name,
                ).toMessageNode()
                val messageNodes = if (at == null) {
                    currentConversation.messageNodes + node
                } else {
                    // 官方 at 语义：非负按索引插入，负数从末尾往前（-1 = 最后一条之前），越界安全截断
                    val index = when {
                        at < 0 -> (currentConversation.messageNodes.size + at).coerceIn(0, currentConversation.messageNodes.size)
                        else -> at.coerceIn(0, currentConversation.messageNodes.size)
                    }
                    currentConversation.messageNodes.toMutableList().apply { add(index, node) }
                }
                currentConversation.copy(messageNodes = messageNodes)
                }
                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                e.printStackTrace()
                addError(e, conversationId, title = context.getString(R.string.error_title_send_message))
            }
        }
        session.setJob(job)
    }

    /**
     * 触发一次 AI 回复（/trigger，不添加新消息）
     */
    fun triggerGeneration(conversationId: Uuid, generationType: GenerationType = GenerationType.NORMAL) {
        val session = sessionManager.getOrCreate(conversationId)
        val previousJob = session.getJob()
        previousJob?.cancel()

        val job = appScope.launch {
            try {
                previousJob?.join()
                ensureInitialized(session)
                finishInterruptedPendingTools(conversationId)
                handleMessageComplete(conversationId, generationType = generationType)
                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                e.printStackTrace()
                addError(e, conversationId, title = context.getString(R.string.error_title_send_message))
            }
        }
        session.setJob(job)
    }

    /** 后台子代理跑完：等本次生成让出对话，把结果作为系统消息写回，并让助手接着说。 */
    private fun onSubAgentRunFinished(run: SubAgentHub.Run) {
        if (run.picked) return
        val conversationId = runCatching { Uuid.parse(run.conversationId) }.getOrNull() ?: return
        sessionManager.launchWithSession(conversationId) { session ->
            try {
                session.deliverSubAgentResult(
                    run = run,
                    load = ::loadConversation,
                    saveLocked = { saveConversationLocked(conversationId, it, session, existingOnly = true) },
                    generate = {
                        if (sessionManager.get(conversationId) === session) triggerGeneration(conversationId)
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addError(e, conversationId, title = context.getString(R.string.error_title_send_message))
            }
        }
    }

    /**
     * 生成系统旁白并插入聊天（/sysgen，不触发普通回复）
     *
     * 参考官方 /sysgen：按提示词让模型写一条系统叙述消息，
     * 生成结果以 SYSTEM 角色插入对话历史（AI 下次回复可见）。
     */
    fun generateSystemNarration(conversationId: Uuid, prompt: String, name: String? = null, at: Int? = null, trim: Boolean = false) {
        if (prompt.isBlank()) return

        val session = sessionManager.getOrCreate(conversationId)
        val previousJob = session.getJob()
        previousJob?.cancel()

        val job = appScope.launch {
            try {
                previousJob?.join()
                finishInterruptedPendingTools(conversationId)

                val currentConversation = session.state.value
                if (currentConversation.currentMessages.isEmpty()) {
                    addError(
                        IllegalStateException(context.getString(R.string.slash_error_sysgen_no_messages)),
                        conversationId,
                        title = context.getString(R.string.error_title_send_message),
                    )
                    return@launch
                }

                session.processingStatus.value = context.getString(R.string.slash_sysgen_status)

                val settings = settingsStore.settingsFlow.first()
                val assistant = settings.getAssistantById(currentConversation.assistantId)
                    ?: settings.getCurrentAssistant()
                val model = settings.findModelById(assistant.chatModelId ?: settings.chatModelId)
                val provider = model?.findProvider(settings.providers)
                if (model == null || provider == null) {
                    addError(
                        IllegalStateException(context.getString(R.string.slash_error_no_model)),
                        conversationId,
                        title = context.getString(R.string.error_title_send_message),
                    )
                    return@launch
                }

                val providerHandler = providerManager.getProviderByType(provider)
                val history = currentConversation.currentMessages.takeLast(12)
                val narratorSystem = UIMessage.system(
                    "You are the system narrator of a roleplay story. " +
                        "Read the chat history, then write a short narration according to the user's instruction. " +
                        "Output ONLY the narration text itself, without quotes, prefixes, or explanations."
                )
                val result = providerHandler.generateText(
                    providerSetting = provider,
                    messages = listOf(narratorSystem) + history + UIMessage.user(prompt),
                    params = backgroundTextGenerationParams(model, conversationId),
                )
                // 官方 /sysgen trim=true：先按最后一个句子边界裁剪（trimToEndSentence），再走 getRegexedString(message, SLASH_COMMAND)
                val rawNarration = result.message.toText()
                val trimmed = if (trim) trimToEndSentence(rawNarration) else rawNarration.trim()
                val narration = trimmed
                    .replaceRegexes(settings.allRegexesOf(assistant, currentConversation.modeInjectionIds, currentConversation.lorebookIds), AssistantAffectScope.ASSISTANT, visual = false, depth = 1)
                    .getStRegexed(
                        scripts = mergeActiveRegexScripts(settings, assistant, currentConversation.modeInjectionIds,
                            global = emptyList(), conversationLorebookIds = currentConversation.lorebookIds),
                        placement = RegexPlacement.SLASH_COMMAND,
                        isPrompt = false,
                        depth = 1,
                    )
                if (narration.isBlank()) {
                    addError(
                        IllegalStateException(context.getString(R.string.slash_error_sysgen_empty)),
                        conversationId,
                        title = context.getString(R.string.error_title_send_message),
                    )
                    return@launch
                }

                // 以 SYSTEM 角色插入对话历史（不触发回复），支持官方 name= 与 at=
                val latest = getConversationFlow(conversationId).value
                val node = UIMessage(
                    role = MessageRole.SYSTEM,
                    parts = listOf(UIMessagePart.Text(narration)),
                    name = name,
                ).toMessageNode()
                val messageNodes = if (at == null) {
                    latest.messageNodes + node
                } else {
                    val index = when {
                        at < 0 -> (latest.messageNodes.size + at).coerceIn(0, latest.messageNodes.size)
                        else -> at.coerceIn(0, latest.messageNodes.size)
                    }
                    latest.messageNodes.toMutableList().apply { add(index, node) }
                }
                saveConversation(
                    conversationId,
                    latest.copy(messageNodes = messageNodes),
                )
            } catch (e: Exception) {
                e.printStackTrace()
                addError(e, conversationId, title = context.getString(R.string.error_title_send_message))
            } finally {
                session.processingStatus.value = null
                _generationDoneFlow.emit(conversationId)
            }
        }
        session.setJob(job)
    }

    /**
     * 官方 utils.js trimToEndSentence：从尾部向前找最后一个标点/emoji 作为句子边界，
     * 标点前是空白则连标点一起裁掉，否则保留标点；找不到边界时整体 trimEnd。
     */
    private fun trimToEndSentence(input: String): String {
        if (input.isEmpty()) return ""
        val punctuation = setOf('.', '!', '?', '*', '"', ')', '}', '`', ']', '$', '。', '！', '？', '”', '）', '】', '’', '」', '_')
            .map { it.code }
        val cps = input.codePoints().toArray()
        var last = -1
        for (i in cps.indices.reversed()) {
            val cp = cps[i]
            val emoji = isEmojiCodePoint(cp)
            if (cp in punctuation || emoji) {
                last = if (!emoji && i > 0 && Character.isWhitespace(cps[i - 1])) i - 1 else i
                break
            }
        }
        if (last == -1) return input.trimEnd()
        return String(cps, 0, last + 1).trimEnd()
    }

    // 近似官方 \p{Emoji_Presentation}|\p{Extended_Pictographic}：覆盖常用 emoji 区段
    private fun isEmojiCodePoint(cp: Int): Boolean {
        return cp == 0xFE0F || cp in 0x1F300..0x1F5FF || cp in 0x1F600..0x1F64F ||
            cp in 0x1F680..0x1F6FF || cp in 0x1F700..0x1F77F || cp in 0x1F900..0x1F9FF ||
            cp in 0x1FA70..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF
    }

    private fun preprocessUserInputParts(
        parts: List<UIMessagePart>,
        assistant: Assistant,
        settings: Settings,
        conversationModeInjectionIds: Set<Uuid> = emptySet(),
        conversationLorebookIds: Set<Uuid> = emptySet(),
    ): List<UIMessagePart> {
        // 提示词层只吃非 promptOnly 脚本；markdownOnly 规则留给显示层（isMarkdown=false 天然不生效）
        val activeStRegex = mergeActiveRegexScripts(settings, assistant, conversationModeInjectionIds,
            global = emptyList(), conversationLorebookIds = conversationLorebookIds)
            .filter { !it.promptOnly }
        return parts.map { part ->
            when (part) {
                is UIMessagePart.Text -> {
                    val afterLegacy = part.text.replaceRegexes(
                        regexes = settings.allRegexesOf(assistant, conversationModeInjectionIds, conversationLorebookIds),
                        scope = AssistantAffectScope.USER,
                        visual = false,
                        // 用户输入即将作为最新消息发出，官方深度语义 1 = 最新
                        depth = 1
                    )
                    part.copy(
                        text = afterLegacy.getStRegexed(
                            scripts = activeStRegex,
                            placement = RegexPlacement.USER_INPUT,
                            isPrompt = false,
                            depth = 1,
                        )
                    )
                }

                else -> part
            }
        }
    }

    // ---- 重新生成消息 ----

    fun regenerateAtMessage(
        conversationId: Uuid,
        message: UIMessage,
        regenerateAssistantMsg: Boolean = true
    ) = synchronized(sessionManager.getOrCreate(conversationId)) {
        val session = sessionManager.getOrCreate(conversationId)
        val previousJob = session.getJob()

        val job = launchGenerationJob(
            conversationId = conversationId,
            keepAliveInBackground = message.role == MessageRole.USER || regenerateAssistantMsg,
        ) {
            try {
                previousJob?.join()
                val conversation = session.state.value

                if (message.role == MessageRole.USER) {
                    // 重发用户消息 = 截断它之后的一切再重新答一次。截断后节点数变少，
                    // 必须传 allowShrink，否则保存被「节点数不得变少」防线静默拒绝。
                    // 先定位，找不到必须放弃，不能当成截断到第 0 条清空对话（issue #7）。
                    val node = conversation.getMessageNodeByMessage(message)
                    val indexAt = if (node == null) -1 else conversation.messageNodes.indexOf(node)
                    if (indexAt == -1) {
                        Log.e(
                            TAG,
                            "regenerateAtMessage: target message not found in conversation " +
                                "$conversationId; aborting instead of truncating to nothing.",
                        )
                        return@launchGenerationJob
                    }
                    // 紧随的旧回复保留为可切换版本，新回复以分支追加而非覆盖
                    val replyNode = conversation.messageNodes.getOrNull(indexAt + 1)
                        ?.takeIf { it.messages.lastOrNull()?.role == MessageRole.ASSISTANT }
                    if (replyNode != null) {
                        val newConversation = conversation.copy(
                            messageNodes = conversation.messageNodes.subList(0, indexAt + 2)
                        )
                        saveConversation(conversationId, newConversation, allowShrink = true)
                        handleMessageComplete(
                            conversationId,
                            messageRange = 0..<(indexAt + 1),
                            generationType = GenerationType.REGENERATE,
                        )
                    } else {
                        val newConversation = conversation.copy(
                            messageNodes = conversation.messageNodes.subList(0, indexAt + 1)
                        )
                        saveConversation(conversationId, newConversation, allowShrink = true)
                        handleMessageComplete(conversationId, generationType = GenerationType.REGENERATE)
                    }
                } else {
                    if (regenerateAssistantMsg) {
                        val node = conversation.getMessageNodeByMessage(message)
                        val nodeIndex = conversation.messageNodes.indexOf(node)
                        handleMessageComplete(conversationId, messageRange = 0..<nodeIndex, generationType = GenerationType.REGENERATE)
                    } else {
                        saveConversation(conversationId, conversation)
                    }
                }

                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                session.messageQueue.pause()
                addError(e, conversationId, title = context.getString(R.string.error_title_regenerate_message))
            }
        }

        session.setJob(job)
    }

    fun recoverToolGeneration(conversationId: Uuid, replyId: Uuid, retry: Boolean) {
        val session = sessionManager.get(conversationId) ?: return
        synchronized(session) {
            if (session.deleted || session.getJob() != null || session.state.value.interruptedReply?.id != replyId) return
            session.setJob(launchGenerationJob(conversationId) {
                try {
                    val inputSize = session.saveMutex.withLock {
                        val current = session.state.value
                        if (session.deleted || sessionManager.get(conversationId) !== session ||
                            current.interruptedReply?.id != replyId || !session.contentTrusted || current.messageLoadIncomplete
                        ) return@launchGenerationJob
                        if (!finishInterruptedPendingToolsLocked(session)) return@launchGenerationJob
                        current.messageNodes.lastIndex
                    }
                    handleMessageComplete(
                        conversationId,
                        messageRange = if (retry) 0..<inputSize else null,
                        generationType = if (retry) GenerationType.REGENERATE else GenerationType.NORMAL,
                        recoveryReplyId = replyId,
                    )
                    _generationDoneFlow.emit(conversationId)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    session.messageQueue.pause()
                    addError(e, conversationId, title = context.getString(R.string.error_title_regenerate_message))
                }
            })
        }
    }

    // ---- 处理工具调用审批 ----

    fun handleToolApproval(
        conversationId: Uuid,
        toolCallId: String,
        approved: Boolean,
        reason: String = "",
        answer: String? = null,
    ) = synchronized(sessionManager.getOrCreate(conversationId)) {
        val session = sessionManager.getOrCreate(conversationId)
        val previousJob = session.getJob()

        val hasOtherPendingTools = session.state.value.messageNodes.any { node ->
            node.currentMessage.parts.any { part ->
                part is UIMessagePart.Tool && part.isPending && part.toolCallId != toolCallId
            }
        }

        val job = launchGenerationJob(
            conversationId = conversationId,
            keepAliveInBackground = !hasOtherPendingTools,
        ) {
            try {
                afterPreviousGeneration(previousJob) {
                    val newApprovalState = when {
                        answer != null -> ToolApprovalState.Answered(answer)
                        approved -> ToolApprovalState.Approved
                        else -> ToolApprovalState.Denied(reason)
                    }

                    val hasPendingTools = session.saveMutex.withLock {
                        val conversation = session.state.value
                        val node = conversation.messageNodes.lastOrNull { candidate ->
                            candidate.currentMessage.getTools().any { it.toolCallId == toolCallId && it.isPending }
                        } ?: return@afterPreviousGeneration
                        val reply = node.currentMessage
                        val parts = reply.parts.map { part ->
                            if (part is UIMessagePart.Tool && part.toolCallId == toolCallId && part.isPending) {
                                part.copy(approvalState = newApprovalState)
                            } else part
                        }
                        // Cover process death between the last approval and starting the tool loop.
                        val updated = conversation.upsertMessage(node.id, reply.copy(
                            parts = parts,
                            generationInterrupted = parts.none { it is UIMessagePart.Tool && it.isPending },
                        ))
                        val saved = session.saveCheckpointLocked(conversationRepo, updated, reply.id) {
                            sessionManager.get(conversationId) === session
                        }
                        if (!saved) return@afterPreviousGeneration
                        updated.currentMessages.any { message -> message.getTools().any { it.isPending } }
                    }

                    // Only continue generation when all pending tools are handled
                    if (!hasPendingTools) {
                        handleMessageComplete(conversationId)
                    }

                    _generationDoneFlow.emit(conversationId)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                session.messageQueue.pause()
                addError(e, conversationId, title = context.getString(R.string.error_title_tool_approval))
            }
        }

        session.setJob(job, cancelPrevious = false)
    }

    // ---- 继续上一条回复（官方 /continue） ----

    /**
     * 官方 /continue：续写最后一条助手消息（追加到原消息，不新开一条）
     */
    fun continueGeneration(conversationId: Uuid, extraPrompt: String? = null) {
        val session = sessionManager.getOrCreate(conversationId)
        val requestedTail = session.state.value.messageNodes.lastOrNull()
        val previousJob = session.getJob()
        previousJob?.cancel()

        val job = appScope.launch(start = CoroutineStart.LAZY) {
            try {
                previousJob?.join()
                ensureInitialized(session)
                finishInterruptedPendingTools(conversationId)

                val settings = settingsStore.awaitLoaded()
                val conversation = session.state.value
                val nodes = conversation.messageNodes
                val targetNode = nodes.lastOrNull()
                if (requestedTail != null && (targetNode == null || targetNode.id != requestedTail.id ||
                        targetNode.currentMessage.id != requestedTail.currentMessage.id)
                ) return@launch
                // 官方（script.js Generate continue 分支）：最后一条不是助手消息时退化为正常回复，
                // 在用户最新消息后生成回复，用户发言不会从上下文丢失
                if (targetNode?.currentMessage?.role != MessageRole.ASSISTANT) {
                    handleMessageComplete(conversationId, generationType = GenerationType.NORMAL)
                    _generationDoneFlow.emit(conversationId)
                    return@launch
                }
                val assistant = settings.getAssistantOf(conversation)
                val lastText = targetNode.currentMessage.toText()
                // 官方语义：把最后一条助手消息作为“预填”，模型接着它继续写。
                // 可选参数作为预填的追加文本（quiet_prompt），由模型继续接写，而不是当作指令。
                val prompt = buildString {
                    append(lastText)
                    extraPrompt?.trim()?.takeIf { it.isNotBlank() }?.let {
                        appendLine()
                        append(it)
                    }
                }
                var continuationReason: String? = null
                prepareGenerationRow(session)
                val continuation = generateForAssistant(
                    assistant = assistant,
                    settings = settings,
                    prompt = prompt,
                    promptRole = MessageRole.ASSISTANT,
                    history = nodes.dropLast(1).map { node ->
                        UIMessage(
                            role = node.role,
                            parts = listOf(UIMessagePart.Text(
                                node.messages.getOrNull(node.selectIndex)?.toText().orEmpty()
                            )),
                        )
                    },
                    conversationId = conversationId,
                    generationType = GenerationType.CONTINUE,
                    onFinishReason = { continuationReason = it },
                )
                if (continuation.isBlank()) return@launch

                val saved = session.commitContinuation(targetNode, continuation, continuationReason) { updated ->
                    saveConversationLocked(conversationId, updated, session, existingOnly = true)
                }
                if (saved) _generationDoneFlow.emit(conversationId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                addError(e, conversationId, title = context.getString(R.string.error_title_send_message))
            }
        }
        session.setJob(job)
    }

    // ---- 生成你的发言草稿（官方 /impersonate） ----

    /**
     * 官方 /impersonate：让 AI 站在 {{user}} 的视角生成“你下一条要说的话”，
     * 结果通过 onDraft 交回（本地填入输入框），不保存进聊天、不自动发送。
     * extraInstruction 作为补充系统提示词（官方 quiet_prompt）。
     */
    fun impersonateDraft(conversationId: Uuid, extraInstruction: String?, onDraft: (String) -> Unit) {
        val session = sessionManager.getOrCreate(conversationId)
        val previousJob = session.getJob()
        previousJob?.cancel()

        val job = appScope.launch {
            try {
                previousJob?.join()
                finishInterruptedPendingTools(conversationId)

                val settings = settingsStore.settingsFlow.first()
                val conversation = getConversationFlow(conversationId).value
                val assistant = settings.getAssistantById(conversation.assistantId)
                    ?: settings.getCurrentAssistant()
                // 官方 name1：激活人设名优先，其次临时用户名
                val userName = settings.resolveEffectivePersona(assistant.id)?.name?.takeIf { it.isNotBlank() }
                    ?: settings.displaySetting.userNickname.ifBlank { "User" }
                val history = conversation.messageNodes.map { node ->
                    UIMessage(
                        role = node.role,
                        parts = listOf(UIMessagePart.Text(
                            node.messages.getOrNull(node.selectIndex)?.toText().orEmpty()
                        )),
                    )
                }
                // 官方 /impersonate：prompt 作为 quiet_prompt（quietToLoud=true）追加到历史最后一行
                // （script.js modifyLastPromptLine，非 instruct 模式 \n${prompt}），无额外系统指令；
                // 提示词末尾加 "name1:" 引导，模型续写即用户发言（non-instruct impersonation line）
                val effectiveHistory = history.toMutableList()
                val instruction = extraInstruction?.trim()?.takeIf { it.isNotBlank() }
                if (instruction != null && effectiveHistory.isNotEmpty()) {
                    val last = effectiveHistory.last()
                    val lastText = last.parts.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }
                    effectiveHistory[effectiveHistory.size - 1] = last.copy(
                        parts = listOf(UIMessagePart.Text("$lastText\n$instruction"))
                    )
                }
                val draftHistory = effectiveHistory + UIMessage(
                    role = MessageRole.ASSISTANT,
                    parts = listOf(UIMessagePart.Text("$userName:")),
                )
                val draft = generateForAssistant(
                    assistant = assistant,
                    settings = settings,
                    prompt = "",
                    promptRole = MessageRole.USER,
                    history = draftHistory,
                    conversationId = conversationId,
                    generationType = GenerationType.IMPERSONATE,
                    // 官方 onProgressStreaming：结果流式写入输入框（sendTextarea.value = processedText）
                    onChunk = { text, _ ->
                        onDraft(text)
                    },
                )
                if (draft.isBlank()) return@launch
                onDraft(draft.trim())
                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                e.printStackTrace()
                addError(e, conversationId, title = context.getString(R.string.error_title_send_message))
            }
        }
        session.setJob(job)
    }

    // ---- 安静生成（官方 /gen） ----

    /**
     * 官方 /gen 的 as= 参数：generateCallback 中 `as = args?.as || 'system'`，
     * 只有 char 特殊（quietToLoud=true），其余一律按系统指令处理。
     */
    enum class QuietPromptAs {
        /** as=system / 缺省：prompt 作为系统指令注入 */
        SYSTEM,

        /** as=char：quietToLoud，prompt 以角色发言注入（名字用角色名） */
        CHAR,
    }

    /**
     * 官方 /gen 参数集（generateCallback）：lock/trim/as/length/name + 本地适配。
     */
    data class GenArgs(
        val prompt: String,
        val asRole: QuietPromptAs = QuietPromptAs.SYSTEM,
        val lock: Boolean = false,
        val length: Int = 0,
        val name: String? = null,
        val trim: Boolean = false,
    )

    /**
     * 官方 /gen：安静生成（quiet generation）。
     * 输入/输出都不写入聊天历史，结果通过 onDraft 交回（本地填入输入框，
     * trim=true 替换、否则追加到命令文本后，对齐官方 setInputText / setInputTextAfterPrompt）。
     */
    fun quietGenerate(
        conversationId: Uuid,
        args: GenArgs,
        onDraft: (String) -> Unit,
    ) {
        if (args.prompt.isBlank()) return

        val session = sessionManager.getOrCreate(conversationId)
        val previousJob = session.getJob()
        previousJob?.cancel()

        val job = appScope.launch {
            try {
                previousJob?.join()
                finishInterruptedPendingTools(conversationId)

                val settings = settingsStore.settingsFlow.first()
                val conversation = getConversationFlow(conversationId).value
                val assistant = settings.getAssistantById(conversation.assistantId)
                    ?: settings.getCurrentAssistant()

                // 官方 lock=true：生成期间禁用发送按钮防递归；本地生成期间 UI 已有 loading 保护，
                // 且 /gen 不写入聊天，lock 无需特殊处理，保留参数兼容。
                val history = conversation.messageNodes.map { node ->
                    UIMessage(
                        role = node.role,
                        parts = listOf(UIMessagePart.Text(
                            node.messages.getOrNull(node.selectIndex)?.toText().orEmpty()
                        )),
                    )
                }
                // 官方 as=char（quietToLoud）：prompt 以角色发言注入，instruct 模式名字用 name2；
                // name= 优先，其次角色卡名（本地单角色，官方 name= 是多角色选卡）
                val charName = if (args.asRole == QuietPromptAs.CHAR) {
                    args.name?.takeIf { it.isNotBlank() }
                        ?: (assistant.tavernData?.name?.takeIf { it.isNotBlank() } ?: assistant.name)
                } else {
                    null
                }
                val effectivePrompt = if (!charName.isNullOrBlank()) {
                    "$charName: ${args.prompt}"
                } else {
                    args.prompt
                }
                val promptRole = when (args.asRole) {
                    QuietPromptAs.SYSTEM -> MessageRole.SYSTEM
                    QuietPromptAs.CHAR -> MessageRole.ASSISTANT
                }
                val result = generateForAssistant(
                    assistant = assistant,
                    settings = settings,
                    prompt = effectivePrompt,
                    promptRole = promptRole,
                    history = history,
                    conversationId = conversationId,
                    generationType = GenerationType.QUIET,
                    // 官方 length=：TempResponseLength 临时设置模型响应长度（max_tokens），非拼 prompt
                    maxTokensOverride = args.length.takeIf { it > 0 },
                )
                // 官方 trim=true：trimToEndSentence 按最后一个句子边界裁剪
                val finalText = if (args.trim) trimToEndSentence(result.trim()) else result.trim()
                if (finalText.isBlank()) return@launch
                onDraft(finalText)
                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                e.printStackTrace()
                addError(e, conversationId, title = context.getString(R.string.error_title_send_message))
            }
        }
        session.setJob(job)
    }

    private fun signatureRetryAction(
        conversationId: Uuid,
        original: Conversation,
        modelId: Uuid,
        providerId: Uuid,
        type: GoogleSignature,
        messageRange: ClosedRange<Int>?,
        generationType: GenerationType,
    ): SignatureRetryAction? {
        val failed = sessionManager.get(conversationId)?.state?.value ?: return null
        val inputSize = messageRange?.endInclusive?.plus(1) ?: original.messageNodes.size
        if (inputSize !in 1..minOf(original.messageNodes.size, failed.messageNodes.size)) return null
        for (index in 0 until inputSize) {
            if (original.messageNodes[index].currentMessage.id != failed.messageNodes[index].currentMessage.id) return null
        }
        if (failed.withoutGoogleSignatures(type, messageRange) == null) return null
        val selectedIds = failed.currentMessages.map { it.id }
        return retry@{ errorId ->
            val session = sessionManager.get(conversationId) ?: return@retry
            synchronized(session) {
                if (session.deleted || session.getJob() != null ||
                    errors.value.none { it.id == errorId && it.conversationId == conversationId }
                ) return@retry
                dismissError(errorId)
                session.setJob(launchGenerationJob(conversationId) {
                    try {
                        val settings = settingsStore.awaitLoaded()
                        session.saveMutex.withLock {
                            val latest = session.state.value
                            val model = settings.getChatModelOf(latest)
                            val provider = model?.findProvider(settings.providers) as? ProviderSetting.Google
                            check(!session.deleted && sessionManager.get(conversationId) === session &&
                                session.contentTrusted && model?.id == modelId && provider != null && provider.id == providerId &&
                                provider.signatureType() == type && latest.currentMessages.map { it.id } == selectedIds
                            ) { "会话或模型已变更，未清理签名或重试。" }
                            val cleaned = checkNotNull(latest.withoutGoogleSignatures(type, messageRange)) {
                                "没有可安全清理的思考签名，未重试。"
                            }
                            check(saveConversationLocked(conversationId, cleaned, session, existingOnly = true)) {
                                "未能保存签名清理结果，未重试。"
                            }
                        }
                        handleMessageComplete(conversationId, messageRange, generationType)
                        _generationDoneFlow.emit(conversationId)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        session.messageQueue.pause()
                        addError(e, conversationId, title = context.getString(R.string.error_title_generation))
                    }
                })
            }
        }
    }

    // ---- 处理消息补全 ----

    private suspend fun prepareGenerationRow(session: ConversationSession) {
        if (!session.state.value.newConversation) return
        val settings = settingsStore.awaitLoaded()
        session.insertGenerationDraftIfMissing(
            isCurrent = { sessionManager.get(session.id) === session },
            exists = conversationRepo::existsConversationById,
            insert = { draft ->
                val bound = draft.bindConfig(settings).fillModelSnapshots(settings)
                conversationRepo.insertConversation(bound)
                bound
            },
        )
    }

    private suspend fun handleMessageComplete(
        conversationId: Uuid,
        messageRange: ClosedRange<Int>? = null,
        generationType: GenerationType = GenerationType.NORMAL,
        recoveryReplyId: Uuid? = null,
    ) {
        val settings = settingsStore.awaitLoaded()
        val initialConversation = getConversationFlow(conversationId).value
        // 模型、思考级别、搜索、工具等以会话上固定的配置为准
        val assistant = settings.getAssistantOf(initialConversation)
        val model = settings.getChatModelOf(initialConversation)
            ?: throw IllegalStateException("No chat model selected")

        val senderName = if (assistant.useAssistantAvatar) {
            assistant.name.ifEmpty { context.getString(R.string.assistant_page_default_assistant) }
        } else {
            model.displayName
        }
        val useExternalWebSearch = shouldUseExternalWebSearch(assistant, model)

        var endEventSent = false
        runCatching {

            // reset suggestions
            updateConversation(conversationId, initialConversation.copy(chatSuggestions = emptyList()))

            // memory tool
            // 酒馆模式且不保留工具：请求里没有任何工具，能力告警与 MCP 校验都不适用
            val tavernToolFree = settings.huadengSettings.enableTavernMode &&
                !settings.huadengSettings.tavernModeKeepTools
            if (!tavernToolFree && !model.abilities.contains(ModelAbility.TOOL)) {
                if (useExternalWebSearch || mcpManager.getAllAvailableTools(assistant).isNotEmpty()) {
                    addError(
                        IllegalStateException(context.getString(R.string.tools_warning)),
                        conversationId,
                        title = context.getString(R.string.error_title_tool_unavailable)
                    )
                }
            }

            // check invalid messages
            checkInvalidMessages(conversationId)
            val conversation = getConversationFlow(conversationId).value
            if (recoveryReplyId != null && (conversation.interruptedReply?.id != recoveryReplyId ||
                    messageRange != null && messageRange.endInclusive + 1 != conversation.messageNodes.lastIndex)
            ) return

            // 预构建工具列表只为提前校验（非法 MCP 服务名在此抛错暂停队列）；
            // 实际请求的工具列表在生成时另行构建，此处的结果不使用。
            // 酒馆模式不注册 MCP 工具，该校验跳过，否则纯净模式会被 MCP 配置拖停队列
            if (!settings.huadengSettings.enableTavernMode) try {
                chatToolFactory.createTools(
                    settings = settings,
                    assistant = assistant,
                    model = model,
                    workspaceCwd = conversation.workspaceCwd,
                )
            } catch (error: InvalidMcpServerNamesException) {
                sessionManager.get(conversationId)?.messageQueue?.pause()
                addError(
                    error = IllegalStateException(
                        context.getString(
                            R.string.error_mcp_invalid_server_name,
                            error.names.joinToString(", "),
                        )
                    ),
                    conversationId = conversationId,
                )
                return
            }

            // start generating
            val session = sessionManager.getOrCreate(conversationId)
            // 空 /trigger 和 /continue 没有首次用户消息，工具检查点和收尾仍需已有会话行。
            prepareGenerationRow(session)

            // ── 上下文滚动压缩（移植自 Rikkahub-Revised）：达到阈值时先生成/刷新摘要 ──
            val generationMessages = conversation.currentMessages.let {
                if (messageRange != null) {
                    it.subList(messageRange.start, messageRange.endInclusive + 1)
                } else {
                    it
                }
            }
            // 自动上下文压缩已全部停用：宁可超出模型上限，也不在用户不知情时改写历史。
            // 只看用户手动压缩留下的检查点，请求窗口从它开始。

            // 如果不在前台，提前启动前台 Service：异步启动 + 失败兜底，绝不让 Service 启动阻塞/中断生成
            if (!isForeground.value && settings.displaySetting.enableNotificationOnMessageGeneration) {
                appScope.launch {
                    runCatching { startGenerationForeground(senderName, conversationId.toString()) }
                }
            }

            // 监听前后台切换：切后台 600ms 后才启动 FG Service 保活（防短暂切走造成反复启停），
            // 启动失败不影响生成（Android 12+ 后台启动限制等）
            val fgJob: Job? = if (settings.displaySetting.enableNotificationOnMessageGeneration) {
                appScope.launch {
                    isForeground.drop(1).debounce(600).collect { foreground ->
                        if (!foreground) {
                            runCatching { startGenerationForeground(senderName, conversationId.toString()) }
                        } else {
                            stopGenerationForeground()
                        }
                    }
                }
            } else null

            // Track message.id -> nodeId so concurrent edits/branch switches never overwrite the wrong node.
            val targets = GenerationTargets(conversation, generationMessages.size)
            generationLoop.generateText(
                conversationId = conversationId,
                settings = settings,
                model = model,
                generationType = generationType,
                processingStatus = session.processingStatus,
                messages = generationMessages,
                assistant = assistant,
                maxSteps = assistant.totalStepsLimit,
                onMessages = { chunk ->
                    session.acceptGenerationChunk(targets, chunk) { checkpoint ->
                        session.saveCheckpointLocked(conversationRepo, checkpoint, chunk.messages.last().id) {
                            sessionManager.get(conversationId) === session
                        }
                    }
                    chunk.messages.lastOrNull()?.let { lastMessage ->
                        appEventBus.tryEmit(AppEvent.ChatGenerationUpdate(conversationId, lastMessage, senderName))
                    }
                },
                conversationSystemPrompt = conversation.customSystemPrompt,
                conversationModeInjectionIds = conversation.modeInjectionIds,
                conversationLorebookIds = conversation.lorebookIds,
                workspaceCwd = conversation.workspaceCwd,
                memories = memoryRepository.getFiles(assistant.memoryId),
                inputTransformers = buildGenerationInputTransformers(assistant, settings),
                outputTransformers = outputTransformers,
                tools = buildGenerationTools(
                    conversation = conversation,
                    assistant = assistant,
                    settings = settings,
                    model = model,
                    useExternalWebSearch = useExternalWebSearch,
                ),
            ).onCompletion { cause ->
                // 取消前台服务；通知由 ChatNotificationManager 通过 AppEventBus 消费
                fgJob?.cancel()
                stopGenerationForeground()

                // 停止、取消或异常中断也必须通过 NonCancellable 持久化已收到的半条回复
                val updatedConversation = if (targets.deferFinalSave) session.state.value else session.finishGeneration { completed ->
                    saveConversationLocked(conversationId, completed, session, existingOnly = true)
                }

                // A cancelled collector still needs to clear its live notification.
                val preview = if (targets.deferFinalSave || currentCoroutineContext()[Job]?.isCancelled == true) null
                    else targets.completionPreview(updatedConversation, cause)
                withContext(NonCancellable) {
                    appEventBus.emit(AppEvent.ChatGenerationEnded(conversationId, senderName, preview))
                    endEventSent = true
                }
            }.collect()
        }.onFailure {
            // 兜底取消 Live Update 通知（生成开始前失败时 onCompletion 不会执行）
            if (!endEventSent) withContext(NonCancellable) {
                appEventBus.emit(AppEvent.ChatGenerationEnded(conversationId, senderName, null))
            }
            if (it is CancellationException) throw it
            sessionManager.get(conversationId)?.messageQueue?.pause()

            // 取消前台服务
            stopGenerationForeground()

            it.printStackTrace()
            // 组装请求时一次性分配上百 MB（多张大图 base64）会 OOM，它不是 Exception，要给明确提示
            val error = if (it is OutOfMemoryError) {
                IllegalStateException(
                    "Out of memory while building the request. The conversation likely contains too many " +
                        "or too large images; remove some of them or start a new conversation.",
                    it
                )
            } else it
            val retry = if (error.isCorruptedThoughtSignature()) {
                (model.findProvider(settings.providers) as? ProviderSetting.Google)?.let { provider ->
                    signatureRetryAction(
                        conversationId, initialConversation, model.id, provider.id, provider.signatureType(),
                        messageRange, generationType,
                    )
                }
            } else null
            addError(
                error, conversationId, title = context.getString(R.string.error_title_generation),
                retryWithoutSignatures = retry,
            )
            Logging.log(TAG, "handleMessageComplete: $it")
            Logging.log(TAG, it.stackTraceToString())
        }.onSuccess {
            val finalConversation = getConversationFlow(conversationId).value
            if (finalConversation.interruptedReply != null || finalConversation.isAwaitingToolApproval) return@onSuccess

            launchWithConversationReference(conversationId) {
                generateTitle(conversationId, finalConversation)
            }
            launchWithConversationReference(conversationId) {
                generateSuggestion(conversationId, finalConversation)
            }
            // 跨窗口生活流：fire-and-forget 记录本轮可见正文，超阈值时后台压缩旧前缀
            if (assistant.enableCrossWindowMemory) {
                launchWithConversationReference(conversationId) {
                    recordCrossWindowMemory(conversationId, assistant)
                }
            }
            if (assistant.enableMemory) memoryConsolidationScheduler.onTurnFinished(finalConversation)
        }
    }

    // ---- 检查无效消息 ----

    private fun checkInvalidMessages(conversationId: Uuid) {
        val conversation = getConversationFlow(conversationId).value
        var messagesNodes = conversation.messageNodes

        // 移除无效 tool (未执行的 Tool)
        messagesNodes = messagesNodes.mapIndexed { _, node ->
            // Check for Tool type with non-executed tools
            val hasPendingTools = node.currentMessage.getTools().any { !it.isExecuted }

            if (hasPendingTools) {
                // Keep messages that are ready to resume, such as approved/denied/answered tools.
                val hasResumableTool = node.currentMessage.getTools().any {
                    !it.isExecuted && it.approvalState.canResumeToolExecution()
                }
                if (hasResumableTool) {
                    return@mapIndexed node
                }

                // If all tools are executed, it's valid
                val allToolsExecuted = node.currentMessage.getTools().all { it.isExecuted }
                if (allToolsExecuted && node.currentMessage.getTools().isNotEmpty()) {
                    return@mapIndexed node
                }

                // Remove messages that still have unresolved tool approvals.
                return@mapIndexed node.copy(
                    messages = node.messages.filter { it.id != node.currentMessage.id },
                    selectIndex = node.selectIndex - 1
                )
            }
            node
        }

        // 更新index
        messagesNodes = messagesNodes.map { node ->
            if (node.messages.isNotEmpty() && node.selectIndex !in node.messages.indices) {
                node.copy(selectIndex = 0)
            } else {
                node
            }
        }

        // 移除无效消息
        messagesNodes = messagesNodes.filter { it.messages.isNotEmpty() }

        updateConversation(conversationId, conversation.copy(messageNodes = messagesNodes))
    }

    private fun cancelToolByUser(tool: UIMessagePart.Tool): UIMessagePart.Tool {
        return tool.copy(
            output = listOf(
                UIMessagePart.Text(
                    """{"status":"cancelled","error":"Generation cancelled by user before tool execution completed."}"""
                )
            )
        )
    }

    /**
     * 生成路径共用的工具装配：聊天页与主动消息走同一份实现，
     * 工具面对齐后请求前缀才有机会命中同一份缓存。
     */
    private suspend fun buildGenerationTools(
        conversation: Conversation,
        assistant: Assistant,
        settings: Settings,
        model: Model,
        useExternalWebSearch: Boolean,
        conversationId: Uuid = conversation.id,
    ): List<Tool> {
        // ── 生活 / 情侣空间工具 ──
        // 清爽简洁模式开启时不注册娱乐类工具
        // 生活空间 6 个工具：助手开启“生活空间”开关时加入
        val lifeCompanionTools = if (assistant.localTools.contains(LocalToolOption.LifeCompanion) &&
            !settings.huadengSettings.enableCleanMode
        ) {
            runCatching {
                createLifeCompanionTools(context, coupleRepository, assistant.id.toString())
            }.getOrDefault(emptyList())
        } else emptyList()
        // 情侣空间 4 个工具：助手开启“情侣空间”开关、非清爽模式，且情侣空间已绑定且绑定角色是当前助手时加入
        val coupleSpaceTools = if (settings.huadengSettings.enableCleanMode ||
            !assistant.localTools.contains(LocalToolOption.CoupleSpace)
        ) {
            emptyList()
        } else runCatching {
            val relationship = coupleRepository.relationship.first()
            if (relationship != null && relationship.assistantId == assistant.id.toString()) {
                createCoupleSpaceTools(coupleRepository, relationship.assistantId)
            } else {
                emptyList()
            }
        }.getOrDefault(emptyList())
        return buildList {
            // ── 酒馆模式：只保留最小可用工具面 ──
            // 实现见 buildTavernModeTools：插件工具保留（用户主动安装的能力，
            // 与 App 自带工作流性质不同），其余只留文件/搜索/抓取/计算器，
            // 且受「允许调用工具」开关控制。记忆、技能、MCP、任务、
            // 生活/情侣空间等一律不注册。
            if (settings.huadengSettings.enableTavernMode) {
                addAll(buildTavernModeTools(assistant, settings, useExternalWebSearch))
                return@buildList
            }
            // 记忆工具：会和记忆库内容一起进请求，缺了它模型只能说自己没有写记忆的工具
            if (assistant.enableMemory) {
                addAll(buildMemoryTools(memoryRepository, assistant.memoryId))
            }
            if (assistant.localTools.contains(LocalToolOption.FileTools)) {
                addAll(createFileTools(context = context))
            }
            if (useExternalWebSearch) {
                addAll(createSearchTools(settings))
            }
            if (assistant.enableRecentChatsReference) {
                addAll(createConversationTools(conversationRepo, assistant.id))
            }
            // 华灯：瞬态内容裁剪的配套取回工具——占位说明里带消息 ID，AI 按需取回原文。
            // 模型支持视觉时回灌真实图片，否则回灌 OCR 文本
            if (settings.huadengSettings.enableTransientContentPrune) {
                add(
                    createHistoryMessageTool(
                        conversationRepo = conversationRepo,
                        conversationId = conversation.id,
                        supportsImageInput = model.inputModalities.contains(Modality.IMAGE),
                    )
                )
            }
            addAll(createWorkspaceToolsIfReady(assistant.workspaceId?.toString(), conversation.workspaceCwd))
            addAll(localTools.getTools(assistant.localTools))
            LazyToolGroups.register(localTools.getToolGroups(assistant.localTools))
            add(buildLoadToolsTool(conversation.id.toString()))
            if (assistant.localTools.contains(LocalToolOption.ShellTools)) {
                addAll(createShellTools())
            }
            if (assistant.localTools.contains(LocalToolOption.PythonEngine)) {
                add(
                    createPythonTool(
                        context = context,
                        timeoutSec = assistant.toolExecTimeout,
                        includeLibraryHints = settings.huadengSettings.enablePythonLibraryHints,
                    )
                )
            }
            if (assistant.localTools.contains(LocalToolOption.DatabaseQuery)) {
                add(createDatabaseQueryTool(database))
            }
            if (assistant.localTools.contains(LocalToolOption.Calculator)) {
                add(createCalculatorTool(context))
            }
            if (settings.huadengSettings.jevJudgeTool) {
                add(createJudgeTool(jevClient))
            }
            if (assistant.localTools.contains(LocalToolOption.SubAgent)) {
                add(
                    createSubAgentTool(
                        hub = subAgentHub,
                        scope = appScope,
                        conversationId = conversationId.toString(),
                        onFinished = ::onSubAgentRunFinished,
                        generationLoop = generationLoop,
                        settings = settings,
                        assistant = assistant,
                        model = model,
                        memories = memoryRepository.getFiles(assistant.memoryId),
                        inputTransformers = inputTransformers,
                        outputTransformers = outputTransformers,
                        localTools = localTools,
                    )
                )
                add(createSubAgentCheckTool(subAgentHub, conversationId.toString()))
            }
            add(createWebFetchTool())
            if (assistant.localTools.contains(LocalToolOption.TaskTools)) {
                addAll(createTaskTools())
            }
            if (assistant.enabledSkills.isNotEmpty()) {
                addAll(
                    createSkillTools(
                        enabledSkills = assistant.enabledSkills,
                        allSkills = skillManager.listSkills(),
                        skillManager = skillManager,
                    )
                )
            }
            // 生活空间 / 情侣空间工具
            addAll(lifeCompanionTools)
            addAll(coupleSpaceTools)
            // 插件工具（自动放行）
            addAll(pluginToolProvider.getTools(assistant.id))
            // 对齐上游：MCP 工具名带服务器名前缀，且校验服务器名（仅字母数字），非法名直接报错返回
            mcpManager.getAllAvailableTools(assistant).also { allTools ->
                val invalidNames = allTools
                    .map { it.second }
                    .distinct()
                    .filter { name -> name.isEmpty() || !name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' } }
                if (invalidNames.isNotEmpty()) {
                    addError(
                        error = IllegalStateException(
                            context.getString(
                                R.string.error_mcp_invalid_server_name,
                                invalidNames.joinToString(", ")
                            )
                        ),
                        conversationId = conversationId,
                    )
                    return emptyList()
                }
            }.forEach { (serverId, serverName, tool) ->
                add(
                    Tool(
                        name = "mcp__${serverName}__${tool.name}",
                        description = tool.description ?: "",
                        parameters = { tool.inputSchema },
                        needsApproval = { tool.needsApproval },
                        execute = {
                            mcpManager.callTool(serverId, tool.name, it.jsonObject)
                        },
                    )
                )
            }
        }
    }

    /**
     * 主动消息生成：与前台聊天共用同一份装配（system、工具面、转换器、sessionId）。
     *
     * 前缀一致才能命中提示词缓存；变动的触发说明由调用方作为最后一条 user 消息追加。
     * （主动消息跑在 WorkManager 里，不进入 session，所以只读不写。）
     */
    fun generateProactiveMessage(
        conversation: Conversation,
        messages: List<UIMessage>,
        maxSteps: Int = 8,
    ): Flow<GenerationChunk> {
        return flow {
            val settings = settingsStore.awaitLoaded()
            val assistant = settings.getAssistantOf(conversation)
            val model = settings.findModelById(settings.proactiveMessageModelId)
                ?: settings.getChatModelOf(conversation)
                ?: error("No chat model selected")
            val useExternalWebSearch = shouldUseExternalWebSearch(assistant, model)
            // 工具集必须与前台完全一致，否则 tools 段一变，上游前缀缓存整段失效；
            // ask_user 由 GenerationLoop 的 headless 分支负责拒绝并让模型继续。
            val tools = buildGenerationTools(
                conversation = conversation,
                assistant = assistant,
                settings = settings,
                model = model,
                useExternalWebSearch = useExternalWebSearch,
            )
            emitAll(
                generationLoop.generateText(
                    conversationId = conversation.id,
                    settings = settings,
                    model = model,
                    messages = messages,
                    assistant = assistant,
                    maxSteps = maxSteps,
                    conversationSystemPrompt = conversation.customSystemPrompt,
                    conversationModeInjectionIds = conversation.modeInjectionIds,
                    conversationLorebookIds = conversation.lorebookIds,
                    workspaceCwd = conversation.workspaceCwd,
                    memories = memoryRepository.getFiles(assistant.memoryId),
                    inputTransformers = buildGenerationInputTransformers(assistant, settings),
                    outputTransformers = outputTransformers,
                    tools = tools,
                    headless = true,
                )
            )
        }
    }

    /**
     * 生成路径共用的输入转换器装配（酒馆模式的裁剪口径也在这里，只此一份）。
     */
    private fun buildGenerationInputTransformers(
        assistant: Assistant,
        settings: Settings,
    ): List<InputMessageTransformer> = buildList {
        // 酒馆模式对齐原版酒馆的上下文构成；必须 addAll 打底再删减，
        // 手写白名单会静默漏掉文档/占位符等基础转换器
        addAll(inputTransformers)
        // PromptInjection/AuthorsNote 已在基础列表里，再 add 一次会让世界书、
        // 注入文档、作者笔记在同一个请求里拼两遍（实测 B 文档出现两份）
        add(templateTransformer)
        // 预请求 MCP Hook：开关关闭时内部直接短路
        add(preRequestMcpHookTransformer)

        if (settings.huadengSettings.enableTavernMode) {
            // 用户手动上传的文档和写的占位符照常处理，只去掉自动注入类
            removeAll { it === OcrTransformer }
            removeAll { it === SkillAutoTriggerTransformer }
            removeAll { it === TimeReminderTransformer }
        } else {
            add(workspaceReminderTransformer)
            // 跨窗口生活流：注入到最新 user 消息之前（不进 system，保前缀缓存）
            if (assistant.enableCrossWindowMemory) {
                add(crossWindowMemoryTransformer)
            }
        }
    }

    private suspend fun finishInterruptedPendingTools(conversationId: Uuid) {
        val session = sessionManager.get(conversationId) ?: return
        session.saveMutex.withLock { finishInterruptedPendingToolsLocked(session) }
    }

    private suspend fun finishInterruptedPendingToolsLocked(session: ConversationSession): Boolean {
        val currentConversation = session.state.value
        val lastNode = currentConversation.messageNodes.lastOrNull() ?: return true
        val lastMessage = lastNode.currentMessage
        val updatedMessage = if (lastMessage.generationInterrupted) lastMessage.closeUnknownToolCalls()
            else lastMessage.finishPendingTools(::cancelToolByUser)
        if (updatedMessage == lastMessage) {
            return true
        }

        val updatedConversation = currentConversation.copy(
            messageNodes = currentConversation.messageNodes.dropLast(1) + lastNode.copy(
                messages = lastNode.messages.map { message ->
                    if (message.id == lastMessage.id) updatedMessage else message
                }
            )
        )
        return session.saveCheckpointLocked(conversationRepo, updatedConversation, lastMessage.id) {
            sessionManager.get(session.id) === session
        }
    }

    // ---- 跨窗口生活流 ----

    /**
     * 生成完成后把本轮 user/assistant 的可见正文写入跨窗口生活流（按 messageId 幂等），
     * 若累计字符超过阈值则认领旧前缀并后台压缩为摘要（不阻塞后续生成）。
     */
    private suspend fun recordCrossWindowMemory(conversationId: Uuid, assistant: Assistant) {
        runCatching {
            // 直接读取刚保存完成的会话：再读 flow 会与保存路径竞态，可能记录到旧一轮的文本
            val conversation = conversationRepo.getConversationById(conversationId)
                ?: getConversationFlow(conversationId).value
            val assistantId = assistant.id.toString()
            val conversationKey = conversationId.toString()
            val messages = conversation.currentMessages

            messages.lastOrNull { it.role == MessageRole.USER }?.let { userMessage ->
                val text = userMessage.toText().trim()
                if (text.isNotBlank()) {
                    crossWindowMemoryStore.append(assistantId, conversationKey, userMessage.id.toString(), "user", text)
                }
            }
            messages.lastOrNull { it.role == MessageRole.ASSISTANT }?.let { assistantMessage ->
                val text = assistantMessage.toText().trim()
                if (text.isNotBlank()) {
                    crossWindowMemoryStore.append(assistantId, conversationKey, assistantMessage.id.toString(), "assistant", text)
                }
            }

            if (assistant.enableCrossWindowMemoryCompression) {
                launchCrossWindowCompression(assistant)
            }
        }.onFailure {
            Logging.log(TAG, "recordCrossWindowMemory: $it")
        }
    }

    private fun launchCrossWindowCompression(assistant: Assistant) {
        val work = crossWindowMemoryStore.claimCompression(
            assistantId = assistant.id.toString(),
            thresholdChars = assistant.crossWindowMemoryCompressionThresholdChars,
            tailEntries = assistant.crossWindowMemoryTailEntries,
        ) ?: return

        appScope.launch(Dispatchers.IO) {
            runCatching {
                val settings = settingsStore.settingsFlow.first()
                val compressionModel = settings.findModelById(settings.compressModelId)
                    ?: assistant.chatModelId?.let { settings.findModelById(it) }
                    ?: error("No model available for cross-window memory compression")
                val compressionProvider = compressionModel.findProvider(settings.providers)
                    ?: error("Compression provider not found")
                val prompt = buildString {
                    appendLine("Compress this continuous relationship context into a concise factual memory.")
                    appendLine("Keep decisions, commitments, preferences, emotions, and unresolved threads.")
                    appendLine("Use the source language. Do not mention compression, logs, tools, reasoning, or chat windows.")
                    appendLine("Output only the memory summary.")
                    appendLine()
                    append(work.plainText())
                }
                val result = providerManager.getProviderByType(compressionProvider).generateText(
                    providerSetting = compressionProvider,
                    messages = listOf(UIMessage.user(prompt)),
                    params = backgroundTextGenerationParams(compressionModel, reasoningLevel = ReasoningLevel.OFF),
                )
                checkCompressionFinish(result.finishReason)
                result.message.toText().trim().takeIf { it.isNotBlank() }
                    ?: error("Compression model returned no visible text")
            }.onSuccess { summary ->
                crossWindowMemoryStore.completeCompression(work, summary)
                Logging.log(TAG, "Cross-window memory compressed through ${work.throughEntryId}")
            }.onFailure { error ->
                crossWindowMemoryStore.failCompression(work)
                Logging.log(TAG, "Cross-window memory compression failed; raw tail remains available: $error")
            }
        }
    }

    // ---- 生成标题 ----

    suspend fun generateTitle(
        conversationId: Uuid,
        conversation: Conversation,
        force: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val shouldGenerate = when {
            force -> true
            conversation.title.isBlank() -> true
            else -> false
        }
        if (!shouldGenerate) return@withContext

        val settings = settingsStore.awaitLoaded()
        // 关掉自动生成后只跳过对话结束时的自动调用，手动重新生成照常执行
        if (!force && !settings.enableAutoTitle) return@withContext

        runCatching {
            // 标题用哪个模型，按这个顺序挑：用户指定的标题模型 → 快速模型 → 当前对话模型。
            // 新用户往往只配了对话模型，回退到它避免刚进门就报「快速模型未找到」。
            val conversationModel = settings.assistants
                .find { it.id == conversation.assistantId }
                ?.chatModelId
                ?.let { settings.findModelById(it) }
                ?: settings.findModelById(settings.chatModelId)

            val model = settings.findModelById(settings.titleModelId)
                ?: settings.findModelById(settings.fastModelId)
                ?: conversationModel
                ?: throw IllegalStateException(context.getString(R.string.error_fast_model_not_found))
            val provider = model.findProvider(settings.providers)
                ?: throw IllegalStateException(context.getString(R.string.error_fast_model_provider_not_found))

            val providerHandler = providerManager.getProviderByType(provider)
            val result = providerHandler.generateText(
                providerSetting = provider,
                messages = listOf(
                    UIMessage.user(
                        prompt = settings.titlePrompt.applyPlaceholders(
                            "locale" to Locale.getDefault().displayName,
                            "maxChars" to TITLE_MAX_CHARS.toString(),
                            "content" to conversation.currentMessages
                                .takeLast(4).joinToString("\n\n") { it.summaryAsText() })
                    ),
                ),
                // 标题原来跟着 fastModelReasoningLevel 走，遇到会思考的模型会花上百个 token
                // 在"数一下几个字"上，纯浪费。标题就是个起名任务，用自己的等级（默认 OFF）。
                params = backgroundTextGenerationParams(model, conversationId, settings.titleReasoningLevel),
            )

            // 后台任务返回时可能已开始下一轮，或原会话已被删除。只更新标题列。
            if (!conversationRepo.existsConversationById(conversationId)) return@runCatching
            val title = result.message.toText().trim()
            updateConversationMetadata(
                conversationId = conversationId,
                update = { current ->
                    if (current.title == conversation.title) current.copy(title = title) else current
                },
                persist = { if (it.title == title) conversationRepo.updateTitle(conversationId, title) },
            )
        }.onFailure {
            it.printStackTrace()
            addError(
                error = it,
                conversationId = conversationId,
                title = context.getString(R.string.error_title_generate_title),
                solution = ChatErrorSolution.CheckFastModelSettings,
            )
        }
    }

    // ---- 生成建议 ----

    suspend fun generateSuggestion(
        conversationId: Uuid,
        conversation: Conversation,
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val settings = settingsStore.awaitLoaded()
            if (!settings.enableSuggestion) return@runCatching
            val model = settings.findModelById(settings.fastModelId)
                ?: return@runCatching
            val provider = model.findProvider(settings.providers) ?: return@runCatching

            val sourceMessageId = conversation.currentMessages.lastOrNull()?.id ?: return@runCatching
            sessionManager.get(conversationId)?.updateDraftState {
                it.withSuggestionsForMessage(sourceMessageId, emptyList())
            }

            val providerHandler = providerManager.getProviderByType(provider)
            val result = providerHandler.generateText(
                providerSetting = provider,
                messages = listOf(
                    UIMessage.user(
                        settings.suggestionPrompt.applyPlaceholders(
                            "locale" to Locale.getDefault().displayName,
                            "content" to conversation.currentMessages
                                .takeLast(8).joinToString("\n\n") { it.summaryAsText() }),
                    )
                ),
                params = backgroundTextGenerationParams(model, conversationId, settings.fastModelReasoningLevel),
            )
            val suggestions =
                result.message.toText().split("\n").map { it.trim() }
                    .filter { it.isNotBlank() }

            if (!conversationRepo.existsConversationById(conversationId)) return@runCatching
            updateConversationMetadata(
                conversationId = conversationId,
                update = { it.withSuggestionsForMessage(sourceMessageId, suggestions.take(10)) },
                persist = {
                    if (it.messageNodes.lastOrNull()?.currentMessage?.id == sourceMessageId) {
                        conversationRepo.updateChatSuggestions(conversationId, it.chatSuggestions)
                    }
                },
            )
        }.onFailure {
            it.printStackTrace()
        }
    }

    /**
     * 为指定 Assistant 生成回复（群聊用），支持流式回调
     */
    /**
     * 酒馆模式下的最小可用工具面。
     *
     * 目的：工具仍然能用（模型知道有它、能调），但不注册会往上下文里塞工作流产物的
     * 工具（技能、任务、MCP、数据库、生活/情侣空间等一律不注册），也不发送工具系统提示词。
     * 记忆工具按助手自己的记忆开关保留：关掉它就再也写不进记忆，与「酒馆模式只裁剪
     * App 工作流」的初衷相悖——用户要的是纯净上下文，不是失去记忆能力。
     *
     * 抽出来是因为此前这段逻辑只存在于 handleMessageComplete 里，
     * 而 generateForAssistant 是完全独立的另一条生成路径（群聊、QUIET、
     * 聊天列表入口都走它），没有这份裁剪——于是酒馆模式下记忆工具照样
     * 被注册，助手会自行读写记忆。两条路径共用同一份实现，避免再次分叉。
     *
     * @param useExternalWebSearch 是否使用 App 自带的联网搜索。
     *        统一由 shouldUseExternalWebSearch 计算，不要分别判断
     *        assistant.enableWebSearch，否则两条路径口径会不一致。
     */
    private suspend fun buildTavernModeTools(
        assistant: Assistant,
        settings: Settings,
        useExternalWebSearch: Boolean,
    ): List<Tool> = buildList {
        // 关闭「保留工具」后退化为纯文本模型，请求中不含任何工具（插件工具一并去掉）
        if (!settings.huadengSettings.tavernModeKeepTools) return@buildList

        // 插件工具保留：插件是用户主动安装的能力（可携带自己的提示词与工具），
        // 属于用户明确要用的东西，与 App 自带工作流不同，酒馆模式下不裁剪
        addAll(pluginToolProvider.getTools(assistant.id))

        // 记忆：助手开着就有，酒馆模式不额外剥夺
        if (assistant.enableMemory) {
            addAll(buildMemoryTools(memoryRepository, assistant.memoryId))
        }

        // 只留与聊天/创作直接相关、且不注入额外上下文的基础工具
        if (assistant.localTools.contains(LocalToolOption.FileTools)) {
            addAll(createFileTools(context = context))
        }
        // 联网搜索：仅在启用且模型本身没内置搜索时注册
        if (useExternalWebSearch) {
            addAll(createSearchTools(settings))
            // 网页抓取与搜索配套：没有搜索时不单独给抓取，
            // 否则模型会拿到一个它无从获取 URL 的工具。
            add(createWebFetchTool())
        }
        if (assistant.localTools.contains(LocalToolOption.Calculator)) {
            add(createCalculatorTool(context))
        }
    }

    suspend fun generateForAssistant(
        assistant: Assistant,
        settings: Settings,
        prompt: String,
        history: List<UIMessage>,
        conversationId: Uuid? = null,
        generationType: GenerationType = GenerationType.NORMAL,
        promptRole: MessageRole = MessageRole.USER,
        extraSystemMessages: List<UIMessage> = emptyList(),
        maxTokensOverride: Int? = null,
        onFinishReason: ((String?) -> Unit)? = null,
        onChunk: ((String, List<UIMessagePart>?) -> Unit)? = null,
    ): String {
        val model = settings.findModelById(assistant.chatModelId ?: settings.chatModelId)
            ?: error("No model configured for assistant '${assistant.name}'")

        val messages = history + extraSystemMessages + if (prompt.isBlank()) {
            emptyList()
        } else {
            listOf(UIMessage(
                role = promptRole,
                parts = listOf(UIMessagePart.Text(prompt)),
            ))
        }
        var result = ""
        var finishReason: String? = null

        // MCP 工具：对齐上游校验服务器名（仅字母数字），非法名直接报错返回。
        // 酒馆模式不注册 MCP 工具，跳过校验
        val mcpTools = mcpManager.getAllAvailableTools(assistant)
        if (!settings.huadengSettings.enableTavernMode) {
            val invalidMcpNames = mcpTools
                .map { it.second }
                .distinct()
                .filter { name -> name.isEmpty() || !name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' } }
            if (invalidMcpNames.isNotEmpty()) {
                addError(
                    error = IllegalStateException(
                        context.getString(
                            R.string.error_mcp_invalid_server_name,
                            invalidMcpNames.joinToString(", ")
                        )
                    ),
                    conversationId = conversationId,
                )
                return ""
            }
        }

        // 会话级绑定：只有传了会话 id 才按会话读取，否则留空走角色卡
        val boundConversation = conversationId?.let { conversationRepo.getConversationById(it) }
        generationLoop.generateText(
            settings = settings,
            model = model,
            messages = messages,
            assistant = assistant,
            generationType = generationType,
            conversationId = conversationId,
            conversationModeInjectionIds = boundConversation?.modeInjectionIds ?: emptySet(),
            conversationLorebookIds = boundConversation?.lorebookIds ?: emptySet(),
            memories = memoryRepository.getFiles(assistant.memoryId),
            tools = buildList {
                // 酒馆模式：与 handleMessageComplete 走同一份裁剪实现。
                // 此前本路径完全没有酒馆判断，会注册全套工具：
                // 记忆工具（模型自行读写记忆）、技能、任务、MCP、数据库等，
                // 与「酒馆模式 = 纯净请求」的定位冲突。
                if (settings.huadengSettings.enableTavernMode) {
                    addAll(
                        buildTavernModeTools(
                            assistant,
                            settings,
                            shouldUseExternalWebSearch(assistant, model),
                        )
                    )
                    return@buildList
                }
                if (assistant.enableMemory) {
                    addAll(buildMemoryTools(memoryRepository, assistant.memoryId))
                }
                if (assistant.localTools.contains(LocalToolOption.FileTools)) {
                    addAll(createFileTools(context = context))
                }
                if (assistant.enableWebSearch) {
                    addAll(createSearchTools(settings))
                }
                addAll(localTools.getTools(assistant.localTools))
                LazyToolGroups.register(localTools.getToolGroups(assistant.localTools))
                add(buildLoadToolsTool(conversationId.toString()))
                if (assistant.localTools.contains(LocalToolOption.ShellTools)) {
                    addAll(createShellTools())
                }
                if (assistant.localTools.contains(LocalToolOption.DatabaseQuery)) {
                    add(createDatabaseQueryTool(database))
                }
                if (assistant.localTools.contains(LocalToolOption.Calculator)) {
                    add(createCalculatorTool(context))
                }
                if (settings.huadengSettings.jevJudgeTool) {
                    add(createJudgeTool(jevClient))
                }
                add(createWebFetchTool())
                if (assistant.localTools.contains(LocalToolOption.TaskTools)) {
                    addAll(createTaskTools())
                }
                if (assistant.enabledSkills.isNotEmpty()) {
                    addAll(
                        createSkillTools(
                            enabledSkills = assistant.enabledSkills,
                            allSkills = skillManager.listSkills(),
                            skillManager = skillManager,
                        )
                    )
                }
                // 插件工具（QuickJS 沙箱）
                addAll(pluginToolProvider.getTools(assistant.id))
                mcpTools.forEach { (serverId, serverName, tool) ->
                    add(
                        Tool(
                            name = "mcp__${serverName}__${tool.name}",
                            description = tool.description ?: "",
                            parameters = { tool.inputSchema },
                            needsApproval = { tool.needsApproval },
                            execute = {
                                mcpManager.callTool(serverId, tool.name, it.jsonObject)
                            },
                        )
                    )
                }
            },
            inputTransformers = buildList {
                // 同上：addAll 打底再按酒馆模式删减；注入/作者笔记不重复注册
                addAll(inputTransformers)

                add(templateTransformer)
                // 预请求 MCP Hook：开关关闭时内部直接短路
                add(preRequestMcpHookTransformer)

                if (settings.huadengSettings.enableTavernMode) {
                    removeAll { it === OcrTransformer }
                    removeAll { it === SkillAutoTriggerTransformer }
                    removeAll { it === TimeReminderTransformer }
                }
            },
            outputTransformers = outputTransformers,
            // 官方 /gen length=：临时覆盖响应长度（TempResponseLength 语义），用完即弃
            maxTokensOverride = maxTokensOverride,
        ).collect { chunk ->
            when (chunk) {
                is GenerationChunk.Messages -> {
                    val lastMsg = chunk.messages.lastOrNull()
                    val text = lastMsg?.toText() ?: ""
                    result = text
                    finishReason = lastMsg?.finishReason
                    onChunk?.invoke(text, lastMsg?.parts)
                }
            }
        }

        onFinishReason?.invoke(finishReason)
        return result
    }

    // ---- 压缩对话历史 ----

    suspend fun compressConversation(
        conversationId: Uuid,
        conversation: Conversation,
        additionalPrompt: String,
        targetTokens: Int,
        keepRecentMessages: Int = 32,
        createBackup: Boolean = true,
    ): Result<Unit> = runCatching {
        val changed = context.getString(R.string.chat_page_compress_conversation_changed)
        val session = checkNotNull(sessionManager.get(conversationId)) { changed }
        val requestContext = currentCoroutineContext()
        fun validateSession() {
            // A cancellation during backup can still roll back the transaction before commit.
            requestContext.ensureActive()
            check(!session.isGenerating) { context.getString(R.string.chat_page_compress_blocked_generating) }
            check(
                !session.deleted && session.contentTrusted && sessionManager.get(conversationId) === session &&
                    session.state.value.matchesCompressionSource(conversation)
            ) { changed }
        }
        validateSession()
        check(conversationRepo.getMessageNodeCount(conversationId) == conversation.messageNodes.size) { changed }

        val settings = settingsStore.awaitLoaded()
        val model = settings.findModelById(settings.compressModelId)
            ?: settings.getChatModelOf(conversation)
            ?: throw IllegalStateException("No model available for compression")
        val provider = model.findProvider(settings.providers)
            ?: throw IllegalStateException("Provider not found")

        val providerHandler = providerManager.getProviderByType(provider)

        val nodes = conversation.messageNodes
        val range = checkNotNull(nodes.compressionRange(keepRecentMessages)) {
            context.getString(R.string.chat_page_compress_not_enough_messages)
        }
        val selected = nodes.subList(range.first, range.last + 1)
        // 生成循环只从最后一条消息恢复工具调用，待处理的工具被压到检查点之前就再也不会执行。
        check(selected.none { node ->
            node.currentMessage.getTools().any { it.isPending || it.canResumeExecution }
        }) { context.getString(R.string.chat_page_compress_pending_tools) }

        val summary = withContext(Dispatchers.Default) {
            val template = settings.compressPrompt
            require("{content}" in template) { "Compression prompt must contain {content}" }
            summarizeHistory(
                nodes = selected,
                window = model.contextWindowTokens?.takeIf { it > 0 } ?: model.contextLength.takeIf { it > 0 },
                targetTokens = targetTokens,
                prompt = { content, target ->
                    template.applyPlaceholders(
                        "target_tokens" to target.toString(),
                        "locale" to Locale.getDefault().displayName,
                        "additional_context" to if (additionalPrompt.isNotBlank()) {
                            "Additional instructions from user: $additionalPrompt"
                        } else "",
                        "content" to content,
                    )
                },
            ) { prompt ->
                validateSession()
                val result = providerHandler.generateText(
                    providerSetting = provider,
                    messages = listOf(UIMessage.user(prompt)),
                    params = backgroundTextGenerationParams(model, conversationId),
                )
                checkCompressionFinish(result.finishReason)
                result.message.compressionSummaryOrNull()
                    ?: error(context.getString(R.string.chat_page_compress_tool_call_response))
            }
        }

        session.saveMutex.withLock {
            validateSession()
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable + Dispatchers.IO) {
                val updated = conversation.withCompressionCheckpoint(range, summary)
                val backup = database.commitCompression(
                    conversationRepo, conversation, updated, range, changed,
                    backupLabel = if (createBackup) context.getString(R.string.chat_page_compress_backup_title) else null,
                    validateSession = ::validateSession,
                )
                synchronized(session) {
                    val latest = session.state.value
                    if (latest.matchesCompressionSource(conversation)) {
                        session.publishCommitted(latest.copy(messageNodes = updated.messageNodes, chatSuggestions = emptyList()))
                    }
                }
                // FTS uses its own IO dispatcher and must run outside the Room write transaction.
                val index = MessageFtsManager(database)
                for (chat in listOfNotNull(updated, backup)) {
                    runCatching { index.indexConversation(chat) }
                        .onFailure { Log.w(TAG, "Failed to refresh search after compression", it) }
                }
                Unit
            }
        }
    }

    // 通知已迁移至 ChatNotificationManager（通过 AppEventBus 通信）

    private suspend fun createWorkspaceToolsIfReady(workspaceId: String?, cwd: String? = null): List<Tool> {
        if (workspaceId.isNullOrBlank()) return emptyList()
        val workspace = workspaceRepository.getById(workspaceId) ?: return emptyList()
        if (workspace.shellStatus != WorkspaceShellStatus.READY.name) {
            Log.d(
                TAG,
                "createWorkspaceToolsIfReady: skip workspace tools, workspace=$workspaceId, status=${workspace.shellStatus}"
            )
            return emptyList()
        }
        return createWorkspaceTools(workspaceId, workspaceRepository, cwd)
    }

    // 通知已迁移至 ChatNotificationManager（通过 AppEventBus 通信）

    // region Foreground Service — 后台生成时保持进程存活

    private fun startGenerationForeground(title: String, conversationId: String) {
        val intent = Intent(context, GenerationForegroundService::class.java).apply {
            action = GenerationForegroundService.ACTION_START
            putExtra(GenerationForegroundService.EXTRA_TITLE, title)
            putExtra(GenerationForegroundService.EXTRA_CONVERSATION_ID, conversationId)
        }
        generationForegroundActive.set(true)
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (t: Throwable) {
            generationForegroundActive.set(false)
            throw t
        }
    }

    private fun updateGenerationForeground(text: String) {
        if (!generationForegroundActive.get() && !GenerationForegroundService.isRunning.get()) return
        val intent = Intent(context, GenerationForegroundService::class.java).apply {
            action = GenerationForegroundService.ACTION_UPDATE
            putExtra(GenerationForegroundService.EXTRA_TEXT, text.take(200))
        }
        runCatching { context.startService(intent) }
    }

    private fun stopGenerationForeground() {
        val wasActive = generationForegroundActive.getAndSet(false)
        if (!wasActive && !GenerationForegroundService.isRunning.get()) return
        runCatching {
            context.stopService(Intent(context, GenerationForegroundService::class.java))
        }
    }

    // endregion

    private fun getPendingIntent(context: Context, conversationId: Uuid): PendingIntent {
        val intent = Intent(context, RouteActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("conversationId", conversationId.toString())
        }
        return PendingIntent.getActivity(
            context,
            conversationId.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    // ---- 聊天页配置 ----

    /**
     * 聊天页对助手的修改：会话持有的字段只改当前会话，其余写回助手设置。
     *
     * @param update 接收会话视角下的助手，返回修改后的助手
     */
    suspend fun updateChatAssistant(conversationId: Uuid, update: (Assistant) -> Assistant) {
        sessionManager.withSession(conversationId) { session ->
            ensureInitialized(session)
            val settings = settingsStore.awaitLoaded()
            val conversation = session.state.value
            val stored = settings.getStoredAssistantOf(conversation)
            val updated = update(settings.getAssistantOf(conversation))
            val assistant = updated.withoutConversationFields(conversation, stored).let {
                // 会话级绑定关闭时注入与世界书仍然写回助手，所有会话共用
                if (settings.huadengSettings.enableConversationPromptBinding) it
                else it.copy(modeInjectionIds = updated.modeInjectionIds, lorebookIds = updated.lorebookIds)
            }
            session.updateMetadata(
                update = { it.withAssistantUpdate(updated, settings) },
                persist = conversationRepo::updateConversationConfig,
            )
            if (assistant != stored) {
                settingsStore.update { latest ->
                    latest.copy(assistants = latest.assistants.map { if (it.id == assistant.id) assistant else it })
                }
            }
        }
    }

    /**
     * 切换搜索方式，传 null 的一项保持不变。
     * 模型内置搜索在会话开始前是模型自身的开关，开始后固定在会话上。
     */
    suspend fun updateChatSearch(
        conversationId: Uuid,
        enableWebSearch: Boolean? = null,
        builtInSearch: Boolean? = null,
    ) {
        sessionManager.withSession(conversationId) { session ->
            ensureInitialized(session)
            val conversation = session.state.value
            if (conversation.config != null) {
                session.updateMetadata(
                    update = {
                        it.copy(
                            config = it.config?.let { config ->
                                config.copy(
                                    enableWebSearch = enableWebSearch ?: config.enableWebSearch,
                                    builtInSearch = builtInSearch ?: config.builtInSearch,
                                )
                            }
                        )
                    },
                    persist = conversationRepo::updateConversationConfig,
                )
                return@withSession
            }
            settingsStore.update { settings ->
                val assistant = settings.getAssistantOf(conversation)
                val model = settings.getChatModelOf(conversation)
                settings.copy(
                    assistants = if (enableWebSearch == null) {
                        settings.assistants
                    } else {
                        settings.assistants.map {
                            if (it.id == assistant.id) it.copy(enableWebSearch = enableWebSearch) else it
                        }
                    },
                    providers = if (builtInSearch == null || model == null) {
                        settings.providers
                    } else {
                        settings.providers.map { provider ->
                            provider.editModel(
                                model.copy(
                                    tools = if (builtInSearch) {
                                        model.tools + BuiltInTools.Search
                                    } else {
                                        model.tools - BuiltInTools.Search
                                    }
                                )
                            )
                        }
                    },
                )
            }
        }
    }

    // ---- 对话状态更新 ----

    private fun updateConversation(
        conversationId: Uuid,
        conversation: Conversation,
        /**
         * 这份内容是否可信（可安全落库）。
         *
         * 默认 false——**保守方向**。绝大多数调用方（流式更新、UI 编辑）
         * 传的是「基于内存状态的增量修改」，本身不该用来立信。
         *
         * 只有明确从数据库读出完整内容、或用户主动操作的入口才传 true。
         * 这个参数不是可有可无的元数据：一个会话若被错误地标记为不可信，
         * 它会**永久拒绝保存**，用户看到消息在界面上、重启后全没了——
         * 那和清空数据是同一种伤害，只是方向相反。
         */
        trusted: Boolean = false,
    ) {
        if (conversation.id != conversationId) return
        val session = sessionManager.getOrCreate(conversationId)
        // 附件清理只应在「可信的完整内容」上做。
        // 拿一份过时/残缺的列表去比差集，差集里全是用户真实还在用的附件，
        // 而 checkFilesDelete 会**物理删除**它们。这是附件丢失的唯一上游。
        if (trusted) {
            checkFilesDelete(conversation, session.state.value)
        }
        session.updateConversation(conversation)
        if (trusted) {
            session.contentTrusted = true
        }
    }

    /**
     * 就地更新会话状态。
     *
     * 注意 [getConversationFlow] 在内存里没有该会话时会**从数据库加载**
     * （见 loadInitialConversation），所以这里拿到的不会是凭空造的空会话。
     * 这一点对主动消息尤其关键：它全程在后台跑，session 常常是新建的，
     * 如果这里拿到空会话，后续一次保存就会把整个对话清空、并把归属
     * 改写成「当时的当前助手」。
     */
    fun updateConversationState(conversationId: Uuid, update: (Conversation) -> Conversation) {
        val current = getConversationFlow(conversationId).value
        updateConversation(conversationId, update(current))
    }

    private suspend fun updateConversationMetadata(
        conversationId: Uuid,
        update: (Conversation) -> Conversation,
        persist: suspend (Conversation) -> Unit,
    ) {
        sessionManager.updateLoadedMetadata(conversationId, ::loadConversation, update, persist)
    }

    suspend fun updateConversationTitle(conversationId: Uuid, title: String) {
        updateConversationMetadata(
            conversationId = conversationId,
            update = { it.copy(title = title) },
            persist = { conversationRepo.updateTitle(conversationId, it.title) },
        )
    }

    suspend fun toggleConversationPinned(conversationId: Uuid) {
        updateConversationMetadata(
            conversationId = conversationId,
            update = { it.copy(isPinned = !it.isPinned) },
            persist = { conversationRepo.updatePinStatus(conversationId, it.isPinned) },
        )
    }

    /** 会话内切换工作目录（不影响助手的默认工作区） */
    suspend fun updateWorkspaceCwd(conversationId: Uuid, workspaceCwd: String?) {
        updateConversationMetadata(
            conversationId = conversationId,
            update = { it.copy(workspaceCwd = workspaceCwd) },
            persist = { conversationRepo.updateConversationConfig(it) },
        )
    }

    /** 会话级绑定：单独指定这个对话使用的模式注入与世界书 */
    suspend fun updateConversationInjections(
        conversationId: Uuid,
        modeInjectionIds: Set<Uuid>,
        lorebookIds: Set<Uuid>,
    ) {
        updateConversationMetadata(
            conversationId = conversationId,
            update = { it.copy(modeInjectionIds = modeInjectionIds, lorebookIds = lorebookIds) },
            persist = { conversationRepo.updateConversationConfig(it) },
        )
    }

    suspend fun moveConversationToAssistant(conversationId: Uuid, assistantId: Uuid) {
        updateConversationMetadata(
            conversationId = conversationId,
            // 文件夹属于助手，移动后清除原助手的文件夹归属。
            update = { it.copy(assistantId = assistantId, folderId = null) },
            persist = { conversationRepo.updateConversationAssistant(conversationId, it.assistantId) },
        )
    }

    /**
     * 还没开始的新会话跟随抽屉里选中的文件夹，首次落库时归入；已经落库的会话不受影响，
     * 移动走 [moveConversationToFolder]。文件夹必须属于该会话的助手，否则不归入。
     */
    suspend fun updateDraftConversationFolder(conversationId: Uuid, folderId: Uuid?) {
        val folder = folderId?.let { folderRepository.getFolderById(it) }
        if (conversationRepo.getConversationById(conversationId) != null) return
        // 走 updateDraftState：普通状态更新会把未初始化的会话标记成已初始化，开场白插不进来
        sessionManager.getOrCreate(conversationId).updateDraftState { latest ->
            val target = folder?.takeIf { it.assistantId == latest.assistantId }?.id
            if (latest.folderId == target) latest else latest.copy(folderId = target)
        }
    }

    /**
     * 移动会话到文件夹（上游 2.5.1 语义；folderId 为 null 表示移出到未归类）。
     * 等待冷加载完成后再改归属，避免把占位会话标记为已初始化。
     */
    suspend fun moveConversationToFolder(conversationId: Uuid, folderId: Uuid?) {
        updateConversationMetadata(
            conversationId = conversationId,
            update = { it.copy(folderId = folderId) },
            persist = { conversationRepo.updateConversationFolderId(conversationId, it.folderId) },
        )
    }

    /**
     * 文件夹内是否存在正在生成回复的会话（对齐上游行为）。
     * 仅活跃 session 可能在生成；内存态 folderId 为权威。
     */
    fun hasGeneratingConversationInFolder(folderId: Uuid): Boolean {
        return sessionManager.snapshot().any { it.isGenerating && it.state.value.folderId == folderId }
    }

    /**
     * 数据库删除文件夹成功后，把内存中归属该文件夹的活跃 session folderId 置空，
     * 避免后续整对象保存写回一个已被删除的 folder_id（对齐上游 deleteFolder 语义）。
     */
    fun clearFolderFromSessions(folderId: Uuid) {
        sessionManager.snapshot().forEach { it.clearFolderIfMatching(folderId) }
    }

    /**
     * 清理「已从会话中移除」的附件文件。
     *
     * **这会物理删除磁盘文件，且不可恢复。** 所以判据必须保守到近乎偏执：
     * 宁可留着几个已经没人引用的文件（占点空间而已），也不能因为一次
     * 不完整的保存就把用户还在用的附件删掉。
     *
     * 原来的实现只做「旧有新无」的差集就算删除。问题是调用方传进来的
     * 列表未必完整——列表视图用的轻量对象（messageNodes 恒为空）、
     * 分页中间态、以及任何只改了 title/pin 的保存，都会让差集里塞满
     * 用户其实还在用的文件，然后被 file.delete() 真删掉
     * （FilesManager.kt:211-213）。这是附件丢失的唯一上游。
     *
     * 现在加两道闸：
     *   1. 新列表为空 -> 直接不做任何判断。空列表说明这份数据不完整，
     *      不构成「用户删掉了所有附件」的证据。
     *   2. 差集过大（超过旧文件数的一半）-> 大概率是数据不完整而非真删除，
     *      放弃本次清理。
     *
     * 代价是某些真实删除会留下一两个孤儿文件，由后续的存储清理任务回收。
     * 这个方向的保守是刻意的。
     */
    private fun checkFilesDelete(newConversation: Conversation, oldConversation: Conversation) {
        val session = sessionManager.get(newConversation.id)
        val queuedFiles = (session?.messageQueue?.state?.value?.messages.orEmpty() +
                listOfNotNull(session?.submittingMessage))
            .flatMap { it.parts }.localFileUrls().map { it.toUri() }
        val newFiles = newConversation.files + queuedFiles
        val oldFiles = oldConversation.files

        if (oldFiles.isEmpty()) return

        // 闸门 1：新列表完全为空，不足以判定「附件都被删了」
        if (newFiles.isEmpty()) {
            Log.w(
                TAG,
                "checkFilesDelete: skipped — new file list is empty while old has " +
                    "${oldFiles.size}; refusing to treat that as a deletion.",
            )
            return
        }

        val deletedFiles = oldFiles.filter { file -> newFiles.none { it == file } }

        // 闸门 2：差集过大，更像是数据不完整
        if (deletedFiles.size * 2 > oldFiles.size) {
            Log.w(
                TAG,
                "checkFilesDelete: skipped — would delete ${deletedFiles.size}/${oldFiles.size} " +
                    "files, which looks like an incomplete conversation object rather than " +
                    "an intentional removal.",
            )
            return
        }

        if (deletedFiles.isNotEmpty()) {
            appScope.launch(Dispatchers.IO) {
                val unused = deletedFiles.distinct().filterNot { conversationRepo.hasFileReference(it.toString()) }
                if (unused.isNotEmpty()) filesManager.deleteChatFiles(unused)
            }
        }
    }

    suspend fun saveConversation(
        conversationId: Uuid,
        conversation: Conversation,
        /**
         * 明确表示「这次保存会让消息变少是故意的」。
         *
         * 只有用户主动删消息 / 切分支这类操作才该传 true。默认 false 会让
         * 任何「节点数变少」的保存被拒绝——包括那种因为拿了轻量对象
         * （messageNodes 为空）而导致的静默截断。
         */
        allowShrink: Boolean = false,
    ) {
        val session = sessionManager.get(conversationId)
        if (session != null) {
            session.saveMutex.withLock { saveConversationLocked(conversationId, conversation, session, allowShrink) }
        } else {
            saveConversationLocked(conversationId, conversation, null, allowShrink)
        }
    }

    private suspend fun saveConversationLocked(
        conversationId: Uuid,
        conversation: Conversation,
        session: ConversationSession?,
        allowShrink: Boolean = false,
        existingOnly: Boolean = false,
        insertOnly: Boolean = false,
        submission: QueuedMessage? = null,
    ): Boolean {
        // 防线 0（最强）：session 内容不可信就一律不写。
        //
        // 上面两道基于内容的检查有个共同盲区——它们只比对「有没有内容」
        // 和「归属变没变」。而真实的故障路径是这样的：
        //
        //   1. DB 读取失败，session 用空壳建起来
        //   2. 主动消息往这个空壳 append 了一条 AI 消息（必须 append 才能发）
        //   3. 此时 messageNodes 有 1 条、assistantId 也可能恰好相同
        //   4. 两道检查全部通过 -> 用这 1 条覆盖掉库里的几千条历史
        //
        // 所以判据必须是「这份状态从哪来」，而不是「它长什么样」。
        // contentTrusted 为 false 等于「我不敢确定这就是数据库里的内容」，
        // 那就什么都不写。拒绝保存的代价是这一轮消息可能没落库（下次
        // 正常聊天会带上），远小于整段历史被抹掉。
        if (session != null && (session.deleted || sessionManager.get(conversationId) !== session)) return false
        if (conversation.messageLoadIncomplete || session?.state?.value?.messageLoadIncomplete == true) {
            addError(IllegalStateException(context.getString(R.string.chat_history_incomplete)), conversationId)
            return false
        }
        if (session != null && !session.contentTrusted) {
            Log.e(
                TAG,
                "Refusing to save conversation $conversationId: session content is UNTRUSTED " +
                    "(it was created from a failed database read). Writing it could wipe history.",
            )
            return false
        }

        val exists = conversationRepo.existsConversationById(conversation.id)
        if (!exists && existingOnly) return false
        if (exists && insertOnly) return false
        if (!exists && conversation.title.isBlank() && conversation.messageNodes.isEmpty()) {
            return false // 新会话且为空时不保存
        }

        // 防「把对话改属主」与「节点数倒退」：
        // 已初始化且可信的 session 直接走轻量元数据查询（仅查 assistant_id + COUNT，零 JSON 反序列化），
        // 避免长会话每次落库前把全部消息节点读出反序列化一遍。
        if (exists) {
            if (session != null && session.initialized && session.contentTrusted) {
                val guard = conversationRepo.getConversationSaveGuard(conversation.id) ?: return false
                if (guard.assistantId != conversation.assistantId) {
                    Log.e(
                        TAG,
                        "Refusing to save conversation $conversationId: assistantId would change " +
                            "${guard.assistantId} -> ${conversation.assistantId}. " +
                            "This usually means the caller wrote from a freshly-created empty session " +
                            "that was seeded with the current assistant.",
                    )
                    return false
                }
                if (!allowShrink && guard.nodeCount > 0 && conversation.messageNodes.size < guard.nodeCount) {
                    Log.e(
                        TAG,
                        "Refusing to save conversation $conversationId: node count would shrink " +
                            "${guard.nodeCount} -> ${conversation.messageNodes.size}. " +
                            "This usually means an incomplete (summary/paged) conversation object " +
                            "was written back. Pass allowShrink=true if this deletion is intentional.",
                    )
                    return false
                }
            } else {
                val existing = conversationRepo.getConversationById(conversation.id) ?: return false
                if (existing.messageLoadIncomplete) {
                    addError(IllegalStateException(context.getString(R.string.chat_history_incomplete)), conversationId)
                    return false
                }
                if (existing.assistantId != conversation.assistantId) {
                    Log.e(
                        TAG,
                        "Refusing to save conversation $conversationId: assistantId would change " +
                            "${existing.assistantId} -> ${conversation.assistantId}. " +
                            "This usually means the caller wrote from a freshly-created empty session " +
                            "that was seeded with the current assistant.",
                    )
                    return false
                }
                if (!allowShrink) {
                    val existingNodes = existing.messageNodes
                    if (existingNodes.isNotEmpty() && conversation.messageNodes.size < existingNodes.size) {
                        Log.e(
                            TAG,
                            "Refusing to save conversation $conversationId: node count would shrink " +
                                "${existingNodes.size} -> ${conversation.messageNodes.size}. " +
                                "This usually means an incomplete (summary/paged) conversation object " +
                                "was written back. Pass allowShrink=true if this deletion is intentional.",
                        )
                        return false
                    }
                }
            }
        }

        // 会话落库即视为开始，此时把助手的配置固定到会话上
        val settings = settingsStore.awaitLoaded()
        val updatedConversation = conversation.bindConfig(settings).fillModelSnapshots(settings)
        if (session != null && (session.deleted || sessionManager.get(conversationId) !== session)) return false

        if (submission != null) {
            checkNotNull(session)
            val sender = currentCoroutineContext()
            session.commitSubmission(
                queued = submission,
                updated = updatedConversation,
                exists = exists,
                persist = { committed ->
                    database.appendQueuedMessage(conversationRepo, committed, exists) {
                        sender.ensureActive()
                        sessionManager.get(conversationId) === session && !session.deleted &&
                            session.submittingMessage?.id == submission.id
                    }
                },
                index = conversationRepo::refreshProactiveIndex,
            )
            return true
        }

        // 先落盘再更新内存态：避免 DB 抛异常时内存已含新消息、同时队列又恢复副本造成重复发送。
        if (!exists) {
            conversationRepo.insertConversation(updatedConversation)
        } else {
            conversationRepo.updateConversation(updatedConversation)
        }

        if (session != null) {
            if (sessionManager.get(conversationId) === session) {
                session.publishCommitted(updatedConversation)
            }
        } else {
            updateConversation(conversationId, updatedConversation)
        }

        // 删除消息或切换分支也可能解除工具审批阻塞，保存成功后重新检查队列。
        // 调度器仍会检查当前生成任务、待审批工具、暂停状态及编辑占位。
        dispatchNextQueuedMessage(conversationId)
        return true
    }

    // ---- 翻译消息 ----

    fun translateMessage(
        conversationId: Uuid,
        message: UIMessage,
        targetLanguage: Locale
    ) {
        val text = message.parts.filterIsInstance<UIMessagePart.Text>().joinToString("\n\n") { it.text }.trim()
        if (text.isBlank()) return
        // Register before returning to the UI: an immediate clear must also cancel a queued start.
        appScope.launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            sessionManager.withSession(conversationId) { session ->
                val job = checkNotNull(currentCoroutineContext()[Job])
                if (!session.trackTranslation(job, message.id)) return@withSession
                yield()
                if (session.state.value.getMessageNodeByMessageId(message.id) == null) return@withSession
                suspend fun display(value: String?) {
                    session.writeTranslation(message.id, job) {
                        session.updateDraftState { it.withTranslation(message.id, value) }
                    }
                }
                try {
                    val settings = settingsStore.awaitLoaded()
                    display(context.getString(R.string.translating))
                    var result: String? = null
                    translationHandler.translateText(settings, text, targetLanguage).collect {
                        result = it
                        display(it)
                    }
                    session.commitTranslation(message.id, job, result) { updated, insertGreeting ->
                        if (insertGreeting) {
                            saveConversationLocked(conversationId, updated, session, insertOnly = true)
                        } else {
                            saveConversationLocked(conversationId, updated, session, existingOnly = true)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    display(null)
                    addError(e, conversationId, title = context.getString(R.string.error_title_translate_message))
                }
            }
        }
    }

    // ---- 消息操作 ----

    private suspend fun mutateMessages(
        conversationId: Uuid,
        allowShrink: Boolean = false,
        transform: (Conversation) -> Conversation,
    ) {
        sessionManager.withSession(conversationId) { session ->
            ensureInitialized(session)
            session.mutateMessages(transform) { updated ->
                saveConversationLocked(conversationId, updated, session, allowShrink)
            }
        }
    }

    suspend fun editMessage(
        conversationId: Uuid,
        messageId: Uuid,
        parts: List<UIMessagePart>
    ): Uuid? {
        if (parts.isEmptyInputMessage()) return null

        val settings = settingsStore.awaitLoaded()
        return sessionManager.withSession(conversationId) { session ->
            ensureInitialized(session)
            var savedId = messageId
            val saved = session.editMessageOptimistically(
                messageId = messageId,
                prepare = { current ->
                    current.prepareEditedParts(messageId, parts) { input ->
                        val assistant = settings.getAssistantById(current.assistantId) ?: settings.getCurrentAssistant()
                        preprocessUserInputParts(input, assistant, settings, current.modeInjectionIds, current.lorebookIds)
                    }
                },
                isCurrent = { sessionManager.get(conversationId) === session },
            ) { base, edited, node, canCommit ->
                savedId = node.currentMessage.id
                withContext(Dispatchers.IO) {
                    if (base.newConversation && base.config == null && !conversationRepo.existsConversationById(base.id)) {
                        // Unsaved preset greetings have no parent or siblings in Room yet.
                        canCommit() && saveConversationLocked(conversationId, edited, session)
                    } else {
                        conversationRepo.upsertMessageNode(base, node, editAt = edited.updateAt, canCommit = canCommit)
                    }
                }
            }
            if (!saved) throw BadRequestException("消息已变更、正在生成或无法保存，请检查当前分支后重试。")
            dispatchNextQueuedMessage(conversationId)
            savedId
        }
    }

    suspend fun forkConversationAtMessage(
        conversationId: Uuid,
        messageId: Uuid
    ): Conversation {
        val currentConversation = getConversationFlow(conversationId).value
        val targetNodeIndex = currentConversation.messageNodes.indexOfFirst { node ->
            node.messages.any { it.id == messageId }
        }
        if (targetNodeIndex == -1) {
            throw NotFoundException("Message not found")
        }

        val copiedNodes = withContext(Dispatchers.IO) {
            currentConversation.messageNodes.subList(0, targetNodeIndex + 1).map { node ->
                node.copy(
                    id = Uuid.random(),
                    messages = node.messages.map { message ->
                        message.copy(parts = message.parts.map { part -> part.copyWithForkedFileUrl() })
                    }
                )
            }
        }

        // 上游 2.5.6：收集同助手下的现有标题，避免 fork 出的标题撞号
        val existingTitles = conversationRepo
            .getConversationsOfAssistant(currentConversation.assistantId)
            .first()
            .mapTo(mutableSetOf()) { it.title }
        val forkConversation = createForkConversation(currentConversation, copiedNodes, existingTitles)

        saveConversation(forkConversation.id, forkConversation)
        memoryConsolidationScheduler.onConversationForked(forkConversation)
        return forkConversation
    }

    suspend fun selectMessageNode(
        conversationId: Uuid,
        nodeId: Uuid,
        selectIndex: Int,
        expectedMessageId: Uuid? = null,
    ) {
        sessionManager.withSession(conversationId) { session ->
            session.saveMutex.withLock {
                val target = session.state.value.messageNodes.firstOrNull { it.id == nodeId }
                    ?: throw NotFoundException("Message node not found")
                val message = target.messages.getOrNull(selectIndex)
                    ?: throw BadRequestException("Invalid selectIndex")
                if (expectedMessageId != null && message.id != expectedMessageId) {
                    throw BadRequestException("Message branch changed")
                }
                if (target.selectIndex == selectIndex) return@withLock
                if (session.state.value.newConversation && !conversationRepo.existsConversationById(conversationId)) {
                    val current = session.state.value
                    check(saveConversationLocked(conversationId, current.copy(messageNodes = current.messageNodes.map {
                        if (it.id == nodeId) it.copy(selectIndex = selectIndex) else it
                    }), session))
                } else {
                    updateNodeFieldsLocked(session, target.id) { node ->
                        val index = node.messages.indexOfFirst { it.id == message.id }
                        if (index < 0) throw BadRequestException("Message branch changed")
                        node.copy(selectIndex = index)
                    }
                    dispatchNextQueuedMessage(conversationId)
                }
            }
        }
    }

    fun updateMessageMvu(conversationId: Uuid, messageId: Uuid, data: String) {
        sessionManager.launchWithSession(conversationId) { session ->
            try {
                session.saveMutex.withLock {
                    val target = session.state.value.messageNodes.firstOrNull { node ->
                        node.messages.any { it.id == messageId }
                    } ?: return@withLock
                    val change: (MessageNode) -> MessageNode = { node ->
                        node.copy(messages = node.messages.map { if (it.id == messageId) it.copy(mvuData = data) else it })
                    }
                    if (session.committedNodes.none { n -> n.id == target.id && n.messages.any { it.id == messageId } } ||
                        (session.state.value.newConversation && !conversationRepo.existsConversationById(conversationId))
                    ) {
                        // A streaming tail or preset greeting has no durable branch yet.
                        session.updateLiveNode(target.id, change)
                    } else {
                        updateNodeFieldsLocked(session, target.id, change)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                addError(e, conversationId, title = "消息变量保存失败")
            }
        }
    }

    internal suspend fun updateMessageFavorite(conversationId: Uuid, nodeId: Uuid, favorite: Boolean) {
        sessionManager.withSession(conversationId) { session ->
            session.saveMutex.withLock { session.updateLiveNode(nodeId) { it.copy(isFavorite = favorite) } }
        }
    }

    internal suspend fun syncExistingMessageFavorite(conversationId: Uuid, nodeId: Uuid, favorite: Boolean) {
        // Cold conversations read favorites from Room. An in-flight load may still hold the old flag.
        val session = sessionManager.get(conversationId) ?: return
        ensureInitialized(session)
        updateMessageFavorite(conversationId, nodeId, favorite)
    }

    private suspend fun updateNodeFieldsLocked(session: ConversationSession, nodeId: Uuid, change: (MessageNode) -> MessageNode) {
        withContext(Dispatchers.IO + NonCancellable) {
            session.updateCommittedNodeFields(nodeId, change) { base, node, valid ->
                conversationRepo.upsertMessageNode(base, node) { valid() && sessionManager.get(session.id) === session }
            }
        }
    }

    suspend fun deleteMessage(
        conversationId: Uuid,
        messageId: Uuid,
        failIfMissing: Boolean = true,
    ) {
        mutateMessages(conversationId, allowShrink = true) { current ->
            buildConversationAfterMessageDelete(current, messageId)
                ?: if (failIfMissing) throw NotFoundException("Message not found") else current
        }
    }

    suspend fun deleteMessage(
        conversationId: Uuid,
        message: UIMessage,
    ) {
        deleteMessage(conversationId, message.id, failIfMissing = false)
    }

    suspend fun deleteMessages(
        conversationId: Uuid,
        messageIds: Collection<Uuid>,
    ) {
        if (messageIds.isEmpty()) return
        mutateMessages(conversationId, allowShrink = true) { current ->
            messageIds.fold(current) { conversation, id ->
                buildConversationAfterMessageDelete(conversation, id) ?: conversation
            }
        }
    }

    private fun buildConversationAfterMessageDelete(
        conversation: Conversation,
        messageId: Uuid,
    ): Conversation? {
        val targetNodeIndex = conversation.messageNodes.indexOfFirst { node ->
            node.messages.any { it.id == messageId }
        }
        if (targetNodeIndex == -1) {
            return null
        }

        val updatedNodes = conversation.messageNodes.mapIndexedNotNull { index, node ->
            if (index != targetNodeIndex) {
                return@mapIndexedNotNull node
            }

            val nextMessages = node.messages.filterNot { it.id == messageId }
            if (nextMessages.isEmpty()) {
                return@mapIndexedNotNull null
            }

            val nextSelectIndex = node.selectIndex.coerceAtMost(nextMessages.lastIndex)
            node.copy(
                messages = nextMessages,
                selectIndex = nextSelectIndex,
            )
        }

        // 同步清理群聊 speakerMap，避免残留已删除节点的发言人映射
        return conversation.copy(
            messageNodes = updatedNodes,
            speakerMap = conversation.speakerMap.filterKeys { id -> updatedNodes.any { it.id == id } },
        )
    }

    private fun UIMessagePart.copyWithForkedFileUrl(): UIMessagePart {
        fun copyLocalFileIfNeeded(url: String): String {
            if (!url.startsWith("file:")) return url
            val copied = filesManager.createChatFilesByContents(listOf(url.toUri())).firstOrNull()
            return copied?.toString() ?: url
        }

        return when (this) {
            is UIMessagePart.Image -> copy(url = copyLocalFileIfNeeded(url))
            is UIMessagePart.Document -> copy(url = copyLocalFileIfNeeded(url))
            is UIMessagePart.Video -> copy(url = copyLocalFileIfNeeded(url))
            is UIMessagePart.Audio -> copy(url = copyLocalFileIfNeeded(url))
            else -> this
        }
    }

    fun clearTranslationField(conversationId: Uuid, messageId: Uuid) {
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            sessionManager.withSession(conversationId) { session ->
                try {
                    session.initialize {
                        loadConversation(conversationId) ?: throw CancellationException("Conversation no longer exists")
                    }
                    session.clearTranslation(messageId, conversationRepo::existsConversationById) { nodeId, change ->
                        updateNodeFieldsLocked(session, nodeId, change)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    addError(e, conversationId, title = context.getString(R.string.error_title_translate_message))
                }
            }
        }
    }

    /** False means deletion was refused; callers must retain drafts and group settings. */
    suspend fun deleteConversation(conversation: Conversation): Boolean {
        try {
            withContext(Dispatchers.IO) { TavernVariableStore.ensureInitialized(context) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            addError(e, conversation.id)
            return false
        }
        sessionManager.withSession(conversation.id) { session ->
            // Generation finalizers also acquire saveMutex. Wait for them before locking.
            stopGeneration(conversation.id)
            session.saveMutex.withLock {
                if (session.deleted) return@withLock
                withContext(NonCancellable) {
                    val latest = conversationRepo.getConversationById(conversation.id)
                    if (latest != null) conversationRepo.deleteConversation(latest)
                    session.markDeleted()
                    TavernVariableStore.removeChat(conversation.id.toString())
                }
            }
        }
        return true
    }

    // 停止当前会话生成任务（不清理会话缓存）
    suspend fun stopGeneration(conversationId: Uuid) {
        val session = sessionManager.get(conversationId) ?: return
        val jobs = synchronized(session) {
            session.messageQueue.pause()
            session.cancelJobs()
        }
        if (jobs.isEmpty()) return
        jobs.forEach { it.join() }
        finishInterruptedPendingTools(conversationId)
    }

    // ---- 后台触发源辅助接口（微信/QQ Bot、AI 主动发消息） ----

    /**
     * 后台触发源（Bot 服务 / 主动消息触发器）获取或创建会话缓存。
     * 用途：确保会话在内存中有 session，后台流式更新才不会与数据库状态错位覆盖历史。
     * 调用方应配合 addConversationReference/removeConversationReference 持有引用，
     * 防止生成期间 session 被 idle 清除。
     */
    fun acquireSessionForBackground(conversationId: Uuid): ConversationSession {
        return sessionManager.getOrCreate(conversationId)
    }

    /**
     * 低优先级生成源（如主动消息）"礼貌性"抢占会话生成权：
     * 仅当当前没有生成任务且消息队列空闲时才注册 [job]；否则返回 false，
     * 调用方应放弃本次触发（不排队等待、不打断用户正在进行的生成）。
     * 与 sendMessage/setJob 的"抢占式"语义（无条件取消旧生成）相反。
     */
    fun tryClaimGeneration(conversationId: Uuid, job: Job): Boolean {
        val session = sessionManager.getOrCreate(conversationId)
        return synchronized(session) {
            val busy = session.getJob()?.isActive == true ||
                session.messageQueue.state.value.messages.isNotEmpty()
            if (busy) {
                false
            } else {
                session.setJob(job, cancelPrevious = false)
                true
            }
        }
    }

    /**
     * 释放 [tryClaimGeneration] 占用的生成权。
     *
     * 这个方法不是可有可无的收尾——少了它，主动消息会陷入**永久静默**：
     *
     *   ConversationSession.isInUse 的定义里包含 `_generationJob.value != null`
     *   （ConversationSession.kt:54）。tryClaimGeneration 用 setJob(job) 把
     *   主动消息的 job 注册进 session，如果从不显式清除，_generationJob
     *   就一直非空，于是：
     *
     *     · session.isInUse 恒为 true -> removeSession 永远跳过
     *       -> session 永久驻留内存，越积越多
     *     · 下一次触发时 session.getJob()?.isActive 为 true
     *       -> tryClaimGeneration 恒返回 false
     *       -> 用户看到的日志是每 60 秒一条「该对话正在进行生成」
     *
     * 而且 setJob 的 invokeOnCompletion 只在 job 完成时清理，主动消息
     * 若被后续操作取消（cancelPrevious），旧 job 会去 cancel 新 job，
     * 日志上还会出现假的「用户打断」。
     *
     * 所以：谁 claim，谁就必须在 finally 里 release。
     */
    fun releaseGenerationClaim(conversationId: Uuid, job: Job) {
        val session = sessionManager.get(conversationId) ?: return
        synchronized(session) {
            // 只清掉自己那一个，别误伤用户后来发起的生成
            if (session.getJob() === job) {
                session.setJob(null, cancelPrevious = false)
            }
        }
    }
}

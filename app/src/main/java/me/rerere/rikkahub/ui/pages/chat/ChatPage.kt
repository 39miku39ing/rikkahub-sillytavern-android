package me.rerere.rikkahub.ui.pages.chat

import android.net.Uri
import me.rerere.ai.provider.ModelAbility
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import kotlin.math.roundToInt
import me.rerere.hugeicons.stroke.BookOpen02
import me.rerere.rikkahub.ui.theme.GlassTier
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowDpSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.ui.toast.ToastType
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.LeftToRightListBullet
import me.rerere.hugeicons.stroke.Menu03
import me.rerere.hugeicons.stroke.MessageAdd01
import me.rerere.hugeicons.stroke.Telephone
import me.rerere.hugeicons.stroke.Video01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.transformers.visualTransforms
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.service.greetingChoices
import me.rerere.ai.core.MessageRole
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.model.getAssistantOf
import me.rerere.rikkahub.data.model.getStoredAssistantOf
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.theme.LiquidGlassOrbButton
import me.rerere.rikkahub.ui.theme.LocalBackdropOnlyHazeState
import me.rerere.rikkahub.ui.theme.LocalHazeState
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.hasMaterialBorder
import me.rerere.rikkahub.ui.theme.iosLiquidGlass
import me.rerere.rikkahub.ui.theme.isGlass
import me.rerere.rikkahub.ui.theme.liquidGlassPressScale
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.datastore.resolveEffectivePersona
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.datastore.getSelectedASRProvider
import me.rerere.rikkahub.data.datastore.getSelectedTTSProvider
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.FrontendCardMode
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.data.st.extensions.buildRuntimeExtensionsJson
import me.rerere.rikkahub.data.st.extensions.listExtensions
import me.rerere.rikkahub.data.st.runtime.TavernRuntimeManager
import me.rerere.rikkahub.data.st.runtime.buildCharacterJson
import me.rerere.rikkahub.data.st.runtime.buildLorebookJson
import me.rerere.rikkahub.data.st.runtime.buildTavernChatJson
import me.rerere.rikkahub.data.st.runtime.buildTavernScriptsJson
import me.rerere.rikkahub.data.st.runtime.buildWorldNamesJson
import me.rerere.rikkahub.data.st.script.StSlashExecutor
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.service.ChatError
import me.rerere.rikkahub.service.interruptedReply
import me.rerere.rikkahub.service.VoiceCallService
import me.rerere.rikkahub.ui.components.ai.ChatAttachmentPickerActions
import me.rerere.rikkahub.ui.components.ai.ChatInput
import me.rerere.rikkahub.ui.components.message.ChatMessageActionsSheet
import me.rerere.rikkahub.ui.components.message.ChatMessageCopySheet
import me.rerere.rikkahub.ui.components.message.LanguageSelectionDialog
import me.rerere.rikkahub.ui.components.ui.ErrorCardsDisplay
import me.rerere.rikkahub.ui.components.ui.ImagePreviewDialog
import me.rerere.rikkahub.ui.components.richtext.HAZE_Z_BACKGROUND
import me.rerere.rikkahub.ui.components.richtext.LocalScopedWebViewPresence
import me.rerere.rikkahub.ui.components.richtext.ScopedWebViewPresenceCounter
import me.rerere.rikkahub.ui.components.richtext.isCurrentScopeWebViewActive
import me.rerere.rikkahub.ui.components.richtext.buildMarkdownPreviewHtml
import me.rerere.rikkahub.ui.components.richtext.findFencedHtmlDocument
import me.rerere.rikkahub.ui.components.richtext.splitCardSegments
import me.rerere.ui.webview.WebViewContentCache
import me.rerere.rikkahub.ui.components.ai.FilesPicker
import me.rerere.rikkahub.ui.components.ai.SearchMode
import me.rerere.rikkahub.ui.components.ai.rerollPick
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.components.ai.applyMacroVarSlash
import me.rerere.rikkahub.ui.components.ai.completion.WorkspaceCompletionProvider
import me.rerere.rikkahub.ui.components.ai.rememberChatAttachmentPickerActions
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalTTSState
import me.rerere.rikkahub.utils.removeBracketedContent
import me.rerere.rikkahub.utils.extractQuotedContentAsText
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.ui.hooks.EditStateContent
import me.rerere.rikkahub.ui.hooks.useEditState
import me.rerere.rikkahub.utils.navigateToChatPage
import me.rerere.ai.ui.isEmptyInputMessage
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/** A streamed replacement owns only the unchanged, non-editing draft it started with. */
internal fun ChatInputState.draftWriter(
    write: (String) -> Unit = this::setMessageText,
): ((String) -> Boolean)? {
    if (isEditing()) return null
    val version = draftVersion
    var expected: String? = textContent.text.toString()
    return { text ->
        if (isEditing() || draftVersion != version || textContent.text.toString() != expected) {
            expected = null
            false
        } else {
            write(text)
            expected = textContent.text.toString()
            true
        }
    }
}

// 仅由事件协程读写，保留上一份不可变节点列表，不为每个流式片段拼接整段历史 ID。
private class WebEventHistory {
    var nodes: List<MessageNode>? = null
    var loading = false
}

@Composable
fun ChatPage(id: Uuid, text: String?, files: List<Uri>, nodeId: Uuid? = null, messageId: Uuid? = null) {
    val vm: ChatVM = koinViewModel(
        key = id.toString(),
        parameters = {
            parametersOf(id.toString())
        }
    )
    androidx.compose.runtime.key(id) {
        val opening by vm.chatOpening.collectAsStateWithLifecycle()
        if (opening.canWrite) {
            LoadedChatPage(vm, text, files, nodeId, messageId)
        } else {
            ChatOpeningContent(opening, vm::retryOpening)
        }
    }
}

@Composable
private fun LoadedChatPage(vm: ChatVM, text: String?, files: List<Uri>, nodeId: Uuid?, messageId: Uuid?) {
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()

    val setting by vm.settings.collectAsStateWithLifecycle()
    val conversation by vm.conversation.collectAsStateWithLifecycle()
    val loadingJob by vm.conversationJob.collectAsStateWithLifecycle()
    val processingStatus by vm.processingStatus.collectAsStateWithLifecycle()
    val currentChatModel by vm.currentChatModel.collectAsStateWithLifecycle()
    val assistant by vm.assistant.collectAsStateWithLifecycle()
    val errors by vm.errors.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // 新会话发出首条消息前跟随抽屉选中的文件夹；等初始化落到真实助手后再判一次
    val drawerOwner = androidx.activity.compose.LocalActivity.current as? ComponentActivity
        ?: checkNotNull(androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current)
    val drawerVm: ChatDrawerVM = koinViewModel(viewModelStoreOwner = drawerOwner)
    val selectedFolderId by drawerVm.selectedFolderId.collectAsStateWithLifecycle()
    LaunchedEffect(selectedFolderId, conversation.newConversation, conversation.assistantId) {
        vm.updateDraftFolder(selectedFolderId)
    }

    // 兼容模式下消息区由 WebView 消费滑动，抽屉手势必须让位
    val webViewChat = remember(setting, conversation) { resolveFrontendCardMode(setting, conversation) }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val drawerWidthPxState = remember { mutableFloatStateOf(0f) }
    val chatHazeState = rememberHazeState()
    val backdropOnlyHazeState = rememberHazeState()
    val materialMode = LocalMaterialMode.current
    // 液态玻璃模式使用 36% 暮色遮罩（Opus 5.5：防止抽屉打开时顶栏 ☰/✚ 在右侧玻璃边缘串扰）
    val drawerScrimColor = when {
        materialMode.isGlass -> Color.Black.copy(alpha = 0.36f)
        materialMode.hasMaterialBorder -> Color.Transparent
        else -> DrawerDefaults.scrimColor
    }
    val softwareKeyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // Handle back press when drawer is open (only when ChatPage is the active top route, never intercept over OverlayScene)
    val isChatTopActive = me.rerere.rikkahub.ui.theme.LocalSceneTopActive.current
    BackHandler(enabled = drawerState.isOpen && isChatTopActive) {
        scope.launch {
            drawerState.close()
        }
    }

    // Clear input focus so popup transitions cannot reopen the keyboard.
    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            focusManager.clearFocus(force = true)
            softwareKeyboardController?.hide()
        }
    }

    val windowAdaptiveInfo = currentWindowDpSize()
    val isBigScreen =
        windowAdaptiveInfo.width > windowAdaptiveInfo.height && windowAdaptiveInfo.width >= 1100.dp

    // 进入大屏（永久抽屉）模式时重置抽屉状态为关闭，
    LaunchedEffect(isBigScreen) {
        if (isBigScreen && drawerState.isOpen) {
            drawerState.close()
        }
    }

    val startVoiceMode = rememberVoiceModeStarter(vm, setting)

    val drafts = androidx.lifecycle.viewmodel.compose.viewModel<ChatDrafts>(viewModelStoreOwner = drawerOwner)
    val inputState = remember(vm, drafts) { vm.openDraft(drafts) }

    // 初始化输入状态（处理传入的 files 和 text 参数）
    LaunchedEffect(vm, files, text) {
        vm.initializeSharedInput(text, files)
    }

    val chatListState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (nodeId == null) conversation.messageNodes.size else 0,
    )

    // 开场白选择器：新对话且有多条开场白时自动弹出
    var showGreetingPicker by rememberSaveable(conversation.id) { mutableStateOf(false) }
    var greetingPicked by rememberSaveable(conversation.id) { mutableStateOf(false) }
    LaunchedEffect(conversation.id, conversation.newConversation, setting.assistants, setting.assistantId) {
        if (conversation.newConversation && !greetingPicked) {
            val assistant = setting.getAssistantById(conversation.assistantId)
                ?: setting.getCurrentAssistant()
            if (assistant.greetingChoices().size > 1) {
                showGreetingPicker = true
            }
        }
    }

    if (showGreetingPicker && !greetingPicked) {
        val assistant = setting.getAssistantById(conversation.assistantId)
            ?: setting.getCurrentAssistant()
        val allGreetings = assistant.greetingChoices()
        val expectedNodes = remember(conversation.id) { conversation.messageNodes }
        val defaultGreeting = assistant.presetMessages.firstOrNull { it.role == me.rerere.ai.core.MessageRole.ASSISTANT }
            ?.toText()?.takeIf { it.isNotBlank() } ?: allGreetings.firstOrNull()
        fun confirmGreeting(greeting: String?) {
            if (greetingPicked) return
            greetingPicked = true
            showGreetingPicker = false
            if (greeting != null) vm.selectDraftGreeting(expectedNodes, greeting)
        }
        GreetingPickerDialog(
            greetings = allGreetings,
            currentGreeting = defaultGreeting.orEmpty(),
            onSelect = ::confirmGreeting,
            onDismiss = { confirmGreeting(defaultGreeting) },
        )
    }

    // 与 AssistantBackground 五个真实绘制分支完全对齐（含 effectiveAmoled = darkMode && amoledDarkMode）：
    // 仅当底层确实渲染了壁纸/立绘/渐变/极光，且本页确实已将 AssistantBackground 挂到 backdropOnlyHazeState 时，
    // 才暴露 LocalBackdropOnlyHazeState；避免其它页存在 WebView 时全局 Sheet 在当前纯原生聊天页采到未挂载的空源！
    val amoledDarkMode by me.rerere.rikkahub.ui.hooks.rememberAmoledDarkMode()
    val effectiveAmoled = me.rerere.rikkahub.ui.theme.LocalDarkMode.current && amoledDarkMode
    val currentAssistantForBackdrop = setting.getCurrentAssistant()
    val isGlassChatMode = me.rerere.rikkahub.ui.theme.LocalMaterialMode.current.isGlass
    val hasBackdropSource = setting.displaySetting.chatBackgroundImagePath.isNotBlank() ||
        (isGlassChatMode && setting.displaySetting.visualNovelMode &&
            (currentAssistantForBackdrop.background != null || currentAssistantForBackdrop.avatar is me.rerere.rikkahub.data.model.Avatar.Image)) ||
        currentAssistantForBackdrop.useGradientBackground ||
        currentAssistantForBackdrop.background != null ||
        (isGlassChatMode && !effectiveAmoled && !hasEffectiveChatBackgroundColor(setting))

    val chatWebViewPresence = remember { ScopedWebViewPresenceCounter() }
    val backdropOnlyMounted = webViewChat || chatWebViewPresence.active
    val latestStartVoiceMode by rememberUpdatedState(startVoiceMode)
    val latestSetting by rememberUpdatedState(setting)
    val latestNodeId by rememberUpdatedState(nodeId)
    val latestMessageId by rememberUpdatedState(messageId)
    val latestConversation by rememberUpdatedState(conversation)
    val latestLoadingJob by rememberUpdatedState(loadingJob)
    val latestProcessingStatus by rememberUpdatedState(processingStatus)
    val latestAssistant by rememberUpdatedState(assistant)
    val latestCurrentChatModel by rememberUpdatedState(currentChatModel)
    val latestErrors by rememberUpdatedState(errors.filter {
        it.retryWithoutSignatures == null || it.conversationId == conversation.id
    })
    val sharedChatContent = androidx.compose.runtime.remember {
        androidx.compose.runtime.movableContentOf<Boolean> { big ->
            ChatPageContent(
                onStartVoiceMode = latestStartVoiceMode,
                inputState = inputState,
                loadingJob = latestLoadingJob,
                processingStatus = latestProcessingStatus,
                setting = latestSetting,
                nodeId = latestNodeId,
                messageId = latestMessageId,
                conversation = latestConversation,
                drawerState = drawerState,
                drawerWidthPxState = drawerWidthPxState,
                hazeState = chatHazeState,
                backdropOnlyHazeState = backdropOnlyHazeState,
                navController = navController,
                vm = vm,
                chatListState = chatListState,
                assistant = latestAssistant,
                currentChatModel = latestCurrentChatModel,
                bigScreen = big,
                errors = latestErrors,
                onDismissError = { vm.dismissError(it) },
                onClearAllErrors = { vm.clearAllErrors() },
            )
        }
    }

    val drawerLiveHaze by remember(drawerState) {
        derivedStateOf {
            drawerState.currentValue == DrawerValue.Open || drawerState.targetValue == DrawerValue.Open
        }
    }

    CompositionLocalProvider(
        LocalHazeState provides chatHazeState,
        LocalBackdropOnlyHazeState provides if (hasBackdropSource && backdropOnlyMounted) backdropOnlyHazeState else null,
        LocalScopedWebViewPresence provides chatWebViewPresence,
    ) {
    when {
        isBigScreen -> {
            PermanentNavigationDrawer(
                drawerContent = {
                    ChatDrawerContent(
                        navController = navController,
                        currentConversationId = conversation.id,
                        currentAssistantId = setting.getStoredAssistantOf(conversation).id,
                        vm = vm,
                        settings = setting,
                        enableLiveHaze = true,
                    )
                }
            ) {
                sharedChatContent(true)
            }
        }

        else -> {
            ModalNavigationDrawer(
                drawerState = drawerState,
                scrimColor = drawerScrimColor,
                gesturesEnabled = !webViewChat || drawerState.isOpen,
                drawerContent = {
                    Box(
                        modifier = Modifier.onSizeChanged { drawerWidthPxState.floatValue = it.width.toFloat() }
                    ) {
                        ChatDrawerContent(
                            navController = navController,
                            currentConversationId = conversation.id,
                            currentAssistantId = setting.getStoredAssistantOf(conversation).id,
                            vm = vm,
                            settings = setting,
                            enableLiveHaze = drawerLiveHaze,
                        )
                    }
                }
            ) {
                sharedChatContent(false)
            }
        }
    }
    }
}

@Composable
private fun ChatPageContent(
    nodeId: Uuid?,
    messageId: Uuid?,
    onStartVoiceMode: () -> Unit,
    inputState: ChatInputState,
    loadingJob: Job?,
    processingStatus: String? = null,
    setting: Settings,
    bigScreen: Boolean,
    conversation: Conversation,
    drawerState: DrawerState,
    drawerWidthPxState: FloatState? = null,
    hazeState: HazeState,
    backdropOnlyHazeState: HazeState,
    navController: Navigator,
    vm: ChatVM,
    chatListState: LazyListState,
    assistant: Assistant,
    currentChatModel: Model?,
    errors: List<ChatError>,
    onDismissError: (Uuid) -> Unit,
    onClearAllErrors: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val workspaceRepository: WorkspaceRepository = koinInject()

    var previewMode by rememberSaveable { mutableStateOf(false) }
    var showFilesSheet by remember { mutableStateOf(false) }
    val attachmentPickerActions = rememberChatAttachmentPickerActions(
        inputState = inputState,
        setting = setting,
        onAttachmentAdded = { showFilesSheet = false },
    )
    val allowAudioVideoAttachments =
        currentChatModel?.findProvider(setting.providers) is ProviderSetting.Google

    val completionProviders = remember(assistant.workspaceId, conversation.workspaceCwd, workspaceRepository) {
        assistant.workspaceId?.let { workspaceId ->
            listOf(
                WorkspaceCompletionProvider(
                    workspaceId = workspaceId.toString(),
                    repository = workspaceRepository,
                    currentCwd = conversation.workspaceCwd,
                )
            )
        }.orEmpty()
    }

    // STscript 中枢：输入框 /、JS triggerSlash 与快速回复共用同一宿主构造
    val currentContext = rememberUpdatedState(context)
    val currentToaster = rememberUpdatedState(toaster)
    val currentInputState = rememberUpdatedState(inputState)
    val openSlashConversation: (Uuid) -> Unit = remember(navController, scope) {
        { id -> scope.launch { navigateToChatPage(navController, chatId = id) } }
    }
    DisposableEffect(vm) {
        StSlashExecutor.debugLogger = { msg -> TavernRuntimeManager.appendLog("info", msg) }
        TavernRuntimeManager.slashRunner = { script ->
            StSlashExecutor.execute(
                script,
                buildChatSlashHost(currentContext.value, vm, currentToaster.value, currentInputState.value, openSlashConversation),
            )
        }
        TavernRuntimeManager.quietGenerator = { prompt, raw, sys ->
            val host = buildChatSlashHost(currentContext.value, vm, currentToaster.value, currentInputState.value, openSlashConversation)
            if (raw) {
                host.genRaw(prompt = prompt, systemPrompt = sys).orEmpty()
            } else {
                host.gen(prompt = prompt, asRole = "system", lock = false, length = 0, name = null, trim = false).orEmpty()
            }
        }
        TavernRuntimeManager.appendLog("info", "[slash] slashRunner bound conv=" + conversation.id)
        onDispose {
            // 不置空：切会话时旧 entry 的 onDispose 晚于新 entry 的绑定
        }
    }

    // 酒馆运行时接线：只在 COMPAT（华灯兼容）模式拉起离屏 WebView，NATIVE 纯原生不启动
    val tavernRuntimeEnabled = assistant.frontendCardMode == FrontendCardMode.COMPAT
    DisposableEffect(tavernRuntimeEnabled) {
        onDispose {
            // 同样不置空 supplier：切换会话/助手时新 entry 的绑定先于旧 entry 的清理
        }
    }
    LaunchedEffect(tavernRuntimeEnabled, conversation.id, assistant.id, setting.init) {
        if (!tavernRuntimeEnabled) return@LaunchedEffect
        val appContext = context.applicationContext
        // 新页面的回调先于 activeConversationId 发布。切换期间旧页面不能借用新 VM 写入。
        val runtimeChatId = conversation.id.toString()
        TavernRuntimeManager.ensureStarted(appContext)
        TavernRuntimeManager.setActiveAssistantId(assistant.id.toString())
        TavernRuntimeManager.activeAssistantSupplier = {
            vm.latestSettingsSnapshot().getAssistantOf(vm.conversation.value)
        }
        TavernRuntimeManager.chatJsonSupplier = {
            buildTavernChatJson(vm.conversation.value, vm.latestSettingsSnapshot())
        }
        TavernRuntimeManager.chatUpdater = { id, json -> id == runtimeChatId && vm.applyRuntimeChatUpdates(json) }
        TavernRuntimeManager.tavernScriptsSupplier = {
            buildTavernScriptsJson(vm.assistant.value, vm.latestSettingsSnapshot())
        }
        TavernRuntimeManager.tavernLorebookSupplier = { name ->
            buildLorebookJson(vm.assistant.value, name, vm.latestSettingsSnapshot()) { requested, stored ->
                TavernRuntimeManager.appendLog("warn", "[lorebook] trim-match '$requested' -> '$stored'")
            }
        }
        TavernRuntimeManager.tavernCharacterSupplier = { buildCharacterJson(vm.assistant.value) }
        TavernRuntimeManager.worldNamesSupplier = {
            buildWorldNamesJson(vm.latestSettingsSnapshot(), vm.assistant.value)
        }
        TavernRuntimeManager.thirdPartyExtensionsSupplier = {
            buildRuntimeExtensionsJson(
                listExtensions(appContext),
                vm.latestSettingsSnapshot().huadengSettings.tavernThirdPartyDisabled,
            )
        }
        TavernRuntimeManager.thirdPartySettingsSupplier = {
            vm.latestSettingsSnapshot().huadengSettings.tavernExtensionSettings
        }
        TavernRuntimeManager.thirdPartySettingsSaver = { json ->
            vm.patchSettings { s ->
                s.copy(huadengSettings = s.huadengSettings.copy(tavernExtensionSettings = json))
            }
        }
        TavernRuntimeManager.lorebookUpdater = { name, json -> vm.applyLorebookUpdate(name, json) }
        TavernRuntimeManager.lorebookUpserter = { name, json -> vm.applyLorebookUpsert(name, json) }
        TavernRuntimeManager.lorebookCreator = { name, entries, replace ->
            vm.createOrReplaceLorebook(name, entries, replace)
        }
        TavernRuntimeManager.lorebookDeleter = { name -> vm.deleteLorebookByName(name) }
        TavernRuntimeManager.lorebookRebinder = { scopeName, namesJson ->
            vm.rebindLorebooks(scopeName, namesJson)
        }
        TavernRuntimeManager.chatInserter = { id, json -> id == runtimeChatId && vm.insertRuntimeChatMessages(json) }
        TavernRuntimeManager.chatDeleter = { id, json -> id == runtimeChatId && vm.deleteRuntimeChatMessages(json) }
        TavernRuntimeManager.chatSaver = {
            vm.saveConversationAsync()
            true
        }
        TavernRuntimeManager.assistantMessageInserter = { text ->
            if (text.isBlank()) {
                false
            } else {
                vm.handleInsertMessage(MessageRole.ASSISTANT, text)
                true
            }
        }
        TavernRuntimeManager.userMessageSender = { text ->
            if (text.isBlank()) {
                false
            } else {
                vm.handleMessageSend(listOf(UIMessagePart.Text(text)))
                true
            }
        }
        // 目标仓库的 handleMessageSend 没有落库回执，这里只做乐观回执
        TavernRuntimeManager.userMessageSenderWithReceipt = { text, answer, onPersisted ->
            if (text.isBlank()) {
                onPersisted(false)
                false
            } else {
                vm.handleMessageSend(listOf(UIMessagePart.Text(text)), answer)
                onPersisted(true)
                true
            }
        }
        TavernRuntimeManager.generationStopper = {
            val hadGeneration = vm.conversationJob.value != null
            if (hadGeneration) vm.stopGeneration()
            hadGeneration
        }
        if (!setting.init) TavernRuntimeManager.setActiveConversation(runtimeChatId)
        TavernRuntimeManager.appendLog(
            "info",
            "[route] tavern bound conv=" + conversation.id + " assistant=" + assistant.id,
        )
    }

    // 变量文件不可读或达到作用域上限时，不能让输入框崩溃，也不要把变量内容带入错误文案。
    fun variableCommand(block: () -> String): String = try {
        block()
    } catch (e: Exception) {
        "(slash error: ${e.javaClass.simpleName})"
    }

    // 输入框里未被 ChatInput 内置命令命中的 / 文本走完整 StSlashExecutor（放 IO 线程避免 /gen 等同步命令卡死主线程）
    fun runSlashScript(script: String) {
        val trimmed = script.trim()
        scope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val host = buildChatSlashHost(currentContext.value, vm, currentToaster.value, currentInputState.value, openSlashConversation)
                    StSlashExecutor.execute(trimmed, host)
                }.getOrElse { e -> "(slash error: " + (e.message ?: e.javaClass.simpleName) + ")" }
            }
            if (result.isNotBlank()) toaster.show(result)
        }
    }

    TTSAutoPlay(vm = vm, setting = setting, conversation = conversation)

    // 对话兼容模式：整块消息区交给单个 WebView，标题栏与输入栏保持原生
    val frontendCardPreferredNow = remember(setting, conversation) {
        resolveFrontendCardMode(setting, conversation)
    }

    Surface(
        color = me.rerere.rikkahub.ui.theme.LocalChatBackground.current
            ?: setting.displaySetting.chatBackgroundColor?.toComposeColor()
            ?: MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        // 仅在本聊天页 WebView 活跃或前端卡兼容模式下才切至独立纯背景 hazeSource，避免被其它页 WebView 误伤；
        // 显式指定 zIndex = HAZE_Z_BACKGROUND (0f)，保证消息层 (1f) 始终稳定合成在壁纸之上
        val useBackdropOnlyHaze = isCurrentScopeWebViewActive() || frontendCardPreferredNow
        AssistantBackground(
            setting = setting,
            modifier = if (useBackdropOnlyHaze) {
                Modifier.hazeSource(backdropOnlyHazeState, zIndex = HAZE_Z_BACKGROUND)
            } else {
                Modifier.hazeSource(hazeState, zIndex = HAZE_Z_BACKGROUND)
            },
        )
    val pluginManager: me.rerere.rikkahub.plugin.manager.PluginManager = koinInject()
    val pluginList by pluginManager.plugins.collectAsStateWithLifecycle()
    val chatAssistant = setting.getAssistantOf(conversation)
    val activePlugins = remember(pluginList, chatAssistant.id) { pluginList.filter { it.isActiveFor(chatAssistant.id) } }
    val pluginMessageActions = remember(activePlugins) { activePlugins.flatMap { it.manifest.messageActions } }

    // WebView 工具条点按钮 → 原生菜单；处理完清空避免重复触发
    var proxyMenu by remember { mutableStateOf<String?>(null) }
    val pageScope = rememberCoroutineScope()
    // PluginInfo.fileRevision 也参与比较，覆盖只改 JS/CSS、清单不变的刷新。
    val frontendPlugins = remember(activePlugins) { activePlugins.filter { it.manifest.frontend != null } }
    // 切换助手或停用脚本时立即丢弃旧内容，避免异步读文件期间向新页面注入上一张卡的脚本。
    var frontendScriptsJson by remember(chatAssistant.id, frontendCardPreferredNow, frontendPlugins) { mutableStateOf("[]") }
    LaunchedEffect(chatAssistant.id, frontendCardPreferredNow, frontendPlugins) {
        if (frontendCardPreferredNow && frontendPlugins.isNotEmpty()) {
            frontendScriptsJson = pluginManager.buildFrontendScriptsJson(chatAssistant.id)
        }
    }
    var webActionIndex by remember { mutableStateOf<Int?>(null) }
    var webCopyMessage by remember { mutableStateOf<UIMessage?>(null) }
    var webPreviewImage by remember { mutableStateOf<String?>(null) }
    val webPreviewColorScheme = MaterialTheme.colorScheme
    val tts = LocalTTSState.current
    val ttsSpeaking by tts.isSpeaking.collectAsStateWithLifecycle()
    val ttsAvailable by tts.isAvailable.collectAsStateWithLifecycle()
    var webTranslateMessage by remember { mutableStateOf<UIMessage?>(null) }
    var webEditIndex by remember { mutableStateOf<Int?>(null) }
    var webEditText by remember { mutableStateOf("") }
    var webScrollToMessageId by remember { mutableStateOf<String?>(null) }

    // WebView 模式下的展示用消息：与原生渲染同一套展示层转换
    val nodes = conversation.messageNodes
    val nowLoading = loadingJob != null
    val rawMessages = remember(nodes) { conversation.currentMessages }
    val pluginRegexes = me.rerere.rikkahub.plugin.runtime.PluginRegexRegistry.regexesFor(chatAssistant.id)
    var displayMessages by remember(conversation.id, frontendCardPreferredNow, chatAssistant.id, pluginRegexes) {
        mutableStateOf(rawMessages)
    }
    LaunchedEffect(
        conversation.id, rawMessages, frontendCardPreferredNow, nowLoading, conversation.modeInjectionIds,
        chatAssistant.id, pluginRegexes,
        conversation.lorebookIds, assistant.lorebookIds, setting.lorebooks,
        assistant.id, assistant.regexesEnabled, assistant.regexes, assistant.modeInjectionIds, assistant.tavernData,
        setting.regexGroups, setting.modeInjections, setting.huadengSettings.tavernPresets,
        setting.huadengSettings.enableConversationPromptBinding,
    ) {
        if (!frontendCardPreferredNow) {
            displayMessages = rawMessages
            return@LaunchedEffect
        }
        val regexTransformer = if (!nowLoading) {
            me.rerere.rikkahub.data.ai.transformers.RegexVisualTransformer
        } else {
            // 流式期间基于完整列表保持精确 depth，仅跳过末尾正在生成的助手消息，
            // 避免历史楼层在开始生成瞬间闪退回原始标签。
            me.rerere.rikkahub.data.ai.transformers.RegexVisualCompletedOnlyTransformer
        }
        displayMessages = runCatching {
            rawMessages.visualTransforms(
                conversationModeInjectionIds = conversation.modeInjectionIds,
                conversationLorebookIds = conversation.lorebookIds,
                transformers = listOf(
                    me.rerere.rikkahub.data.ai.transformers.ThinkTagTransformer,
                    me.rerere.rikkahub.data.ai.transformers.OutputTagCleanupTransformer,
                    regexTransformer,
                ),
                context = context,
                model = currentChatModel ?: me.rerere.ai.provider.Model(),
                assistant = setting.getAssistantOf(conversation),
                settings = setting,
                conversationId = conversation.id,
            )
        }.getOrDefault(rawMessages)
    }

    // 压缩后页面只展示检查点及其后的消息，旧记录由摘要替代
    val prefix = remember(nodes) { nodes.compressedPrefixSize() }
    var nodeJumpHandled by rememberSaveable(nodeId, messageId) { mutableStateOf(false) }
    val jump = remember(nodes, nodeId, messageId, nodeJumpHandled) {
        if (nodeId == null || nodeJumpHandled) null
        else resolveChatJump(nodes, nodeId, messageId, prefix)
    }
    // updateMessageNode 会校验目标消息 ID。等会话流确认分支后再按最新检查点定位。
    val readyJump = jump?.takeIf { it.branchToSelect == null }
    var expandedForJump by rememberSaveable(nodeId, messageId) { mutableStateOf(false) }
    val showHistory = expandedForJump || readyJump?.position?.expandHistory == true
    val webHiddenPrefixCount = if (showHistory) 0 else prefix
    fun finishJump() {
        expandedForJump = readyJump?.position?.expandHistory == true
        nodeJumpHandled = true
        vm.chatListInitialized = true
    }
    LaunchedEffect(nodeId, messageId, jump == null) {
        if (nodeId == null || nodeJumpHandled) return@LaunchedEffect
        if (jump == null) {
            if (messageId != null) toaster.show("搜索结果已失效，请重新搜索或重建索引", type = ToastType.Warning)
            finishJump()
            return@LaunchedEffect
        }
        jump.branchToSelect?.let(vm::updateMessageNode)
    }
    LaunchedEffect(nodeId, nodes.size, frontendCardPreferredNow) {
        if (nodeId != null || nodes.isEmpty() || vm.chatListInitialized) return@LaunchedEffect
        if (!frontendCardPreferredNow) chatListState.requestScrollToItem(nodes.size + 5)
        vm.chatListInitialized = true
    }
    val webVisibleNodes = remember(nodes, webHiddenPrefixCount) {
        if (webHiddenPrefixCount == 0) nodes else nodes.drop(webHiddenPrefixCount)
    }
    val webRawVisibleMessages = remember(rawMessages, webHiddenPrefixCount) {
        if (webHiddenPrefixCount == 0) rawMessages else rawMessages.drop(webHiddenPrefixCount)
    }
    val webVisibleMessages = remember(displayMessages, webHiddenPrefixCount) {
        if (webHiddenPrefixCount == 0) displayMessages else displayMessages.drop(webHiddenPrefixCount)
    }

    // 原生事件总线：把生成与消息变化按酒馆事件名推给页面与卡片
    val webEvents = remember { MutableSharedFlow<WebUiEvent>(extraBufferCapacity = 64) }
    val history = remember(conversation.id) { WebEventHistory() }
    LaunchedEffect(history, nodes, nowLoading) {
        val previous = history.nodes
        val previouslyLoading = history.loading
        history.nodes = nodes
        history.loading = nowLoading
        if (previous == null) return@LaunchedEffect
        val previousCount = previous.size
        val visibleLastIndex = webVisibleNodes.lastIndex
        if (!previouslyLoading && nowLoading) {
            webEvents.tryEmit(WebUiEvent("GENERATION_STARTED", "[]"))
        }
        if (previouslyLoading && !nowLoading) {
            webEvents.tryEmit(WebUiEvent("GENERATION_ENDED", "[${visibleLastIndex}]"))
            webEvents.tryEmit(WebUiEvent("MESSAGE_RECEIVED", "[${visibleLastIndex}]"))
        }
        if (nodes.size > previousCount && !nowLoading) {
            webEvents.tryEmit(WebUiEvent("MESSAGE_SENT", "[${visibleLastIndex}]"))
        }
        if (nodes.size < previousCount) {
            webEvents.tryEmit(WebUiEvent("MESSAGE_DELETED", "[${webVisibleNodes.size}]"))
        } else if (nodes.size == previousCount && !nowLoading && !previouslyLoading) {
            // 消息 ID 变化优先于分支变化；仅正文变动时与原事件键一样不发事件。
            var branchChanged = false
            for (i in nodes.indices) {
                val old = previous[i]
                val current = nodes[i]
                if (old === current) continue
                if (old.currentMessage.id != rawMessages[i].id) {
                    webEvents.tryEmit(WebUiEvent("MESSAGE_SWIPED", "[\"${rawMessages[i].id}\"]"))
                    return@LaunchedEffect
                }
                if (old.id != current.id || old.selectIndex != current.selectIndex) branchChanged = true
            }
            if (branchChanged) {
                webEvents.tryEmit(WebUiEvent("MESSAGE_SWIPED", "[${visibleLastIndex}]"))
            }
        }
    }

        // Mobilyze / Safari 26 滚动感知：仅响应用户真实手势拖拽（NestedScrollSource.UserInput），
        // 彻底免疫键盘 IME 滚动补偿、流式自动滚底及布局重测造成的误折叠；到达列表顶部时自动展开
        var topBarCollapsed by remember { mutableStateOf(false) }
        val isLoadingState by rememberUpdatedState(loadingJob != null)
        LaunchedEffect(loadingJob != null) {
            if (loadingJob != null) topBarCollapsed = false
        }
        val isChatAtTop by remember(chatListState) {
            derivedStateOf {
                chatListState.firstVisibleItemIndex == 0 && chatListState.firstVisibleItemScrollOffset < 40
            }
        }
        LaunchedEffect(isChatAtTop) {
            if (isChatAtTop) topBarCollapsed = false
        }
        val topBarDensity = LocalDensity.current
        val topBarCollapseThreshold = with(topBarDensity) { 16.dp.toPx() }
        val topBarExpandThreshold = with(topBarDensity) { 10.dp.toPx() }
        val topBarScrollConnection = remember(topBarCollapseThreshold, topBarExpandThreshold) {
            object : NestedScrollConnection {
                private var accumulated = 0f

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source != NestedScrollSource.UserInput || isLoadingState) {
                        accumulated = 0f
                        return Offset.Zero
                    }
                    val dy = consumed.y
                    if (dy == 0f) return Offset.Zero
                    if (accumulated * dy < 0f) accumulated = 0f
                    accumulated += dy
                    when {
                        accumulated <= -topBarCollapseThreshold -> {
                            topBarCollapsed = true
                            accumulated = 0f
                        }
                        accumulated >= topBarExpandThreshold -> {
                            topBarCollapsed = false
                            accumulated = 0f
                        }
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    accumulated = 0f
                    return Velocity.Zero
                }
            }
        }
        val hasVnBackdrop = setting.displaySetting.chatBackgroundImagePath.isNotBlank() ||
            assistant.background != null ||
            assistant.avatar is me.rerere.rikkahub.data.model.Avatar.Image ||
            setting.displaySetting.visualNovelMode

        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopBar(
                    settings = setting,
                    assistant = assistant,
                    chatModel = currentChatModel,
                    conversation = conversation,
                    bigScreen = bigScreen,
                    drawerState = drawerState,
                    drawerWidthPxState = drawerWidthPxState,
                    previewMode = previewMode,
                    frontendCardMode = frontendCardPreferredNow,
                    collapsed = topBarCollapsed && loadingJob == null && !previewMode && !setting.displaySetting.visualNovelMode,
                    onExpandTopBar = { topBarCollapsed = false },
                    showVnToggle = hasVnBackdrop,
                    vnMode = setting.displaySetting.visualNovelMode,
                    onToggleVnMode = {
                        vm.updateSettings {
                            it.copy(
                                displaySetting = it.displaySetting.copy(
                                    visualNovelMode = !it.displaySetting.visualNovelMode
                                )
                            )
                        }
                    },
                    onNewChat = {
                        navigateToChatPage(navController)
                    },
                    onClickMenu = {
                        previewMode = !previewMode
                    },
                    onUpdateTitle = {
                        vm.updateTitle(it)
                    },
                    onVoiceCall = {
                        val activeId = VoiceCallService.activeConversationId.value
                        when {
                            activeId == null || activeId == conversation.id.toString() -> {
                                navController.navigate(Screen.VoiceCall(conversation.id.toString()))
                            }
                            else -> toaster.show(resources.getString(R.string.chat_call_in_progress), type = ToastType.Warning)
                        }
                    },
                    onVideoCall = {
                        val activeId = VoiceCallService.activeConversationId.value
                        if (activeId == null || activeId == conversation.id.toString()) {
                            navController.navigate(Screen.VideoCall(conversation.id.toString()))
                        } else {
                            toaster.show(resources.getString(R.string.chat_call_in_progress), type = ToastType.Warning)
                        }
                    },
                )
            },
            bottomBar = bar@{
                if (conversation.messageLoadIncomplete) {
                    androidx.compose.material3.Text(
                        text = stringResource(R.string.chat_history_incomplete),
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        color = MaterialTheme.colorScheme.error,
                    )
                    return@bar
                }
            val barFocusManager = LocalFocusManager.current
            val barKeyboard = LocalSoftwareKeyboardController.current
            fun submitEdit() {
                vm.submitInputEdit {
                    barFocusManager.clearFocus(force = true)
                    barKeyboard?.hide()
                }
            }
                val messageQueue by vm.messageQueue.collectAsStateWithLifecycle()
                val voiceState by vm.voiceSession.state.collectAsStateWithLifecycle()
                Column {
                if (loadingJob == null) conversation.interruptedReply?.let { reply ->
                    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text(if (reply.getTools().any { !it.isExecuted }) {
                                "生成中断，部分工具结果未知。继续将跳过这些调用，重试可能重复操作。"
                            } else {
                                "生成中断，已保存工具结果。重试可能重复操作。"
                            })
                            Row {
                                TextButton(onClick = { vm.recoverToolGeneration(reply.id, retry = false) }) { Text("继续生成") }
                                TextButton(onClick = { vm.recoverToolGeneration(reply.id, retry = true) }) { Text("重新生成") }
                            }
                        }
                    }
                }
                ChatInput(
                    hasFrontendCard = frontendCardPreferredNow,
                    proxyMenu = proxyMenu,
                    onProxyMenuHandled = { proxyMenu = null },
                    onStartVoiceMode = onStartVoiceMode,
                    voiceState = voiceState,
                    onStopVoiceMode = vm.voiceSession::stop,
                    state = inputState,
                    messageQueue = messageQueue,
                    onRemoveQueuedMessage = vm::removeQueuedMessage,
                    onBeginEditQueuedMessage = vm::beginEditQueuedMessage,
                    onFinishEditQueuedMessage = vm::finishEditQueuedMessage,
                    onResumeMessageQueue = vm::resumeMessageQueue,
                    loading = loadingJob != null,
                    settings = setting,
                    assistant = assistant,
                    chatModel = currentChatModel,
                    hazeState = hazeState,
                    completionProviders = completionProviders,
                    onCancelClick = {
                        vm.stopGeneration()
                    },
                    onUpdateSearchMode = { mode ->
                        vm.updateSearch(
                            enableWebSearch = mode == SearchMode.LOCAL,
                            builtInSearch = mode == SearchMode.BUILT_IN,
                        )
                    },
                    onSendClick = {
                        if (inputState.isEditing()) {
                            submitEdit()
                            return@ChatInput
                        }
                        val slashText = inputState.textContent.text.toString().trimStart()
                        if (slashText.startsWith("/")) {
                            runSlashScript(slashText)
                            inputState.clearInput()
                            barFocusManager.clearFocus(force = true)
                            barKeyboard?.hide()
                            return@ChatInput
                        }
                        if (currentChatModel == null) {
                            toaster.show(resources.getString(R.string.slash_toast_no_model), type = ToastType.Error)
                            return@ChatInput
                        }
                        vm.handleMessageSend(inputState.getContents())
                        inputState.clearInput()
                        barFocusManager.clearFocus(force = true)
                        barKeyboard?.hide()
                        scope.launch {
                            delay(100.milliseconds)
                            chatListState.requestScrollToItem(conversation.messageNodes.size + 5)
                        }
                    },
                    onLongSendClick = {
                        if (inputState.isEditing()) {
                            submitEdit()
                            return@ChatInput
                        }
                        val slashText = inputState.textContent.text.toString().trimStart()
                        if (slashText.startsWith("/")) {
                            runSlashScript(slashText)
                            inputState.clearInput()
                            barFocusManager.clearFocus(force = true)
                            barKeyboard?.hide()
                            return@ChatInput
                        }
                        vm.handleMessageSend(content = inputState.getContents(), answer = false)
                        inputState.clearInput()
                        barFocusManager.clearFocus(force = true)
                        barKeyboard?.hide()
                    },
                    onSlashDuplicate = {
                        val src = setting.getCurrentAssistant()
                        val dup = src.copy(
                            id = kotlin.uuid.Uuid.random(),
                            cardImportedAtMillis = null,
                            name = src.name.ifBlank { resources.getString(R.string.slash_ui_unnamed) } + resources.getString(R.string.slash_ui_copy_suffix),
                        )
                        vm.updateSettings { it.copy(assistants = it.assistants + dup) }
                        toaster.show(resources.getString(R.string.slash_toast_char_duplicated, dup.name))
                    },
                    onSlashInsert = { role, text, name, at ->
                        vm.handleInsertMessage(role, text, name, at)
                    },
                    onSlashPersona = { query, mode ->
                        val personas = setting.personas
                        val current = setting.resolveEffectivePersona(assistant.id)
                        when {
                            query.isBlank() -> {
                                toaster.show(
                                    if (current != null) {
                                        resources.getString(R.string.slash_toast_persona_current, current.name)
                                    } else {
                                        resources.getString(R.string.slash_toast_persona_none_active, personas.joinToString(resources.getString(R.string.slash_field_sep)) { it.name })
                                    }
                                )
                            }

                            query.equals("off", ignoreCase = true) || query.equals("none", ignoreCase = true) -> {
                                if (setting.activePersonaId != null) {
                                    vm.updateSettings { it.copy(activePersonaId = null) }
                                    toaster.show(resources.getString(R.string.slash_toast_persona_off))
                                } else {
                                    toaster.show(resources.getString(R.string.slash_toast_persona_already_off))
                                }
                            }

                            else -> {
                                val target = personas.firstOrNull {
                                    it.name.equals(query, ignoreCase = true) || it.title.equals(query, ignoreCase = true)
                                }
                                when {
                                    // 官方 /persona-set mode=lookup：只选已有人设
                                    target == null && mode == "lookup" -> {
                                        toaster.show(resources.getString(R.string.slash_toast_persona_not_found, query))
                                    }

                                    // 官方 /persona-set mode=temp：只设置临时用户名
                                    target != null && mode == "temp" -> {
                                        vm.updateSettings { it.copy(displaySetting = it.displaySetting.copy(userNickname = query)) }
                                        toaster.show(resources.getString(R.string.slash_toast_persona_temp_set, query))
                                    }

                                    // 官方 /persona-set mode=all（默认）：先找已有
                                    target != null -> {
                                        vm.updateSettings { it.copy(activePersonaId = target.id) }
                                        toaster.show(resources.getString(R.string.slash_toast_persona_switched, target.name))
                                    }

                                    else -> {
                                        vm.updateSettings { it.copy(displaySetting = it.displaySetting.copy(userNickname = query)) }
                                        toaster.show(resources.getString(R.string.slash_toast_persona_fallback, query, query))
                                    }
                                }
                            }
                        }
                    },
                    onSlashTrigger = {
                        if (currentChatModel == null) {
                            toaster.show(resources.getString(R.string.slash_toast_no_model), type = ToastType.Error)
                        } else if (vm.conversation.value.messageNodes.isEmpty()) {
                            toaster.show(resources.getString(R.string.slash_toast_trigger_no_messages), type = ToastType.Warning)
                        } else {
                            vm.handleTriggerGeneration()
                        }
                    },
                    onSlashContinue = { prompt ->
                        if (currentChatModel == null) {
                            toaster.show(resources.getString(R.string.slash_toast_no_model), type = ToastType.Error)
                        } else {
                            vm.continueGeneration(prompt)
                        }
                    },
                    onSlashImpersonate = if (inputState.isEditing()) null else impersonate@{ prefill ->
                        if (currentChatModel == null) {
                            toaster.show(resources.getString(R.string.slash_toast_no_model), type = ToastType.Error)
                        } else {
                            val write = inputState.draftWriter() ?: return@impersonate
                            var announced = false
                            vm.impersonateDraft(prefill) { draft ->
                                if (write(draft) && draft.isNotBlank() && !announced) {
                                    announced = true
                                    toaster.show(resources.getString(R.string.slash_toast_draft_ready))
                                }
                            }
                        }
                    },
                    onSlashRerollPick = { seedArg ->
                        val result = variableCommand {
                            val next = rerollPick(context, vm.conversation.value.id.toString(), seedArg)
                            resources.getString(R.string.slash_toast_reroll_done, next)
                        }
                        toaster.show(result)
                    },
                    onSlashSysgen = { prompt, name, at, trim ->
                        if (currentChatModel == null) {
                            toaster.show(resources.getString(R.string.slash_toast_no_model), type = ToastType.Error)
                        } else {
                            vm.handleGenerateSystemNarration(prompt, name, at, trim)
                        }
                    },
                    onSlashGen = { args, onDraft ->
                        if (currentChatModel == null) {
                            toaster.show(resources.getString(R.string.slash_toast_no_model), type = ToastType.Error)
                        } else {
                            inputState.draftWriter(onDraft)?.let { write ->
                                vm.quietGenerate(args) { write(it) }
                            }
                        }
                    },
                    onSlashVar = { op, name, value ->
                        variableCommand {
                            applyMacroVarSlash(context, op, name, value, vm.conversation.value.id.toString())
                        }
                    },
                    onUpdateChatModel = vm::setChatModel,
                    onUpdateAssistant = vm::updateAssistant,
                    onUpdateSearchService = { index ->
                        vm.updateSettings { it.copy(searchServiceSelected = index) }
                    },
                    onMoreClick = {
                        showFilesSheet = true
                    },
                )
                }
            },
        ) { innerPadding ->

            webTranslateMessage?.let { target ->
                LanguageSelectionDialog(
                    onLanguageSelected = { locale ->
                        vm.translateMessage(target, locale)
                        webTranslateMessage = null
                    },
                    onClearTranslation = {
                        vm.clearTranslationField(target.id)
                        webTranslateMessage = null
                    },
                    onDismissRequest = { webTranslateMessage = null },
                )
            }
            webActionIndex?.let { index ->
                val message = rawMessages.getOrNull(index)
                if (message == null) {
                    webActionIndex = null
                } else {
                    val node = conversation.messageNodes.find { node ->
                        node.messages.any { it.id == message.id }
                    }
                    ChatMessageActionsSheet(
                        message = message,
                        model = message.modelId?.let { id ->
                            setting.providers.flatMap { it.models }.find { it.id == id }
                        } ?: currentChatModel,
                        onDelete = { vm.deleteMessage(message) },
                        onEdit = {
                            inputState.beginEdit(message)
                        },
                        onShare = {
                            val text = message.parts.filterIsInstance<UIMessagePart.Text>()
                                .joinToString("\n") { it.text }
                            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_TEXT, text)
                            }
                            runCatching { context.startActivity(android.content.Intent.createChooser(intent, null)) }
                        },
                        onFork = {
                            scope.launch {
                                val fork = vm.forkMessage(message = message)
                                navigateToChatPage(navController, chatId = fork.id)
                            }
                        },
                        onSelectAndCopy = { webCopyMessage = message },
                        isFavorite = node?.isFavorite == true,
                        onToggleFavorite = node?.let { target -> { vm.toggleMessageFavorite(target) } },
                        onWebViewPreview = {
                            val text = message.parts
                                .filterIsInstance<UIMessagePart.Text>()
                                .joinToString("\n\n") { it.text }
                                .trim()
                            if (text.isNotBlank()) {
                                val html = buildMarkdownPreviewHtml(context, text, webPreviewColorScheme)
                                val contentId = WebViewContentCache.store(context.cacheDir, html)
                                navController.navigate(Screen.WebView(contentId = contentId))
                            }
                        },
                        onDismissRequest = { webActionIndex = null },
                    )
                }
            }
            webCopyMessage?.let { message ->
                ChatMessageCopySheet(
                    message = message,
                    onDismissRequest = { webCopyMessage = null },
                )
            }
            webPreviewImage?.let { url ->
                ImagePreviewDialog(
                    images = listOf(url),
                    onDismissRequest = { webPreviewImage = null },
                )
            }
            webEditIndex?.let { index ->
                val message = rawMessages.getOrNull(index)
                if (message == null) {
                    webEditIndex = null
                } else {
                    AlertDialog(
                        onDismissRequest = { webEditIndex = null },
                        title = { Text(stringResource(R.string.edit)) },
                        text = {
                            OutlinedTextField(
                                value = webEditText,
                                onValueChange = { webEditText = it },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                val submitted = webEditText
                                vm.handleMessageEdit(listOf(UIMessagePart.Text(submitted)), message.id) {
                                    if (webEditIndex == index && webEditText == submitted) webEditIndex = null
                                }
                            }) { Text(stringResource(R.string.confirm)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { webEditIndex = null }) { Text(stringResource(R.string.cancel)) }
                        },
                    )
                }
            }

            if (frontendCardPreferredNow) {
                // 对话兼容模式：整块消息区交给单个 WebView，标题栏与输入栏保持原生
                val uriHandler = LocalUriHandler.current
                Box(modifier = Modifier.fillMaxSize()) {
                WebChatSurface(
                    messages = webVisibleMessages,
                    nodes = webVisibleNodes,
                    scrollToMessageId = readyJump?.messageId?.toString() ?: webScrollToMessageId,
                    onScrollToMessageConsumed = {
                        if (readyJump != null) finishJump() else webScrollToMessageId = null
                    },
                    assistant = chatAssistant,
                    settings = setting,
                    streaming = loadingJob != null,
                    modelName = currentChatModel?.displayName.orEmpty(),
                    searchEnabled = chatAssistant.enableWebSearch,
                    searchVisible = !setting.displaySetting.hideSearchPicker,
                    reasoningEnabled = chatAssistant.reasoningLevel.isEnabled,
                    // 与原生一致：模型不支持推理就不渲染该按钮（关掉它反而会让入口消失）
                    reasoningVisible = !setting.displaySetting.hideReasoningPicker &&
                        currentChatModel?.abilities?.contains(ModelAbility.REASONING) == true,
                    symbolVisible = setting.displaySetting.enableBracketButton &&
                        setting.displaySetting.bracketButtonSymbol.isNotBlank(),
                    bracketSymbol = setting.displaySetting.bracketButtonSymbol,
                    moreVisible = !setting.displaySetting.hideMoreButton,
                    speaking = ttsSpeaking,
                    ttsAvailable = ttsAvailable,
                    onRequestMenu = { name ->
                        // 只接受原生真正拥有的菜单入口，其余忽略
                        if (name in setOf("model", "search", "reasoning", "more")) proxyMenu = name
                    },
                    conversationId = conversation.id.toString(),
                    frontendScriptsJson = frontendScriptsJson,
                    // 卡片改消息：按脚下标定位到真实消息，走既有编辑/插入/删除路径，
                    onSetChatMessages = { payload ->
                        runCatching {
                            val list = conversation.messageNodes
                            val items = kotlinx.serialization.json.Json
                                .parseToJsonElement(payload) as? kotlinx.serialization.json.JsonArray
                                ?: return@runCatching
                            items.forEach { element ->
                                val obj = element as? kotlinx.serialization.json.JsonObject ?: return@forEach
                                val index = (obj["message_id"]?.toString()?.trim('"'))?.toIntOrNull() ?: return@forEach
                                val text = obj["mes"]?.takeIf { it !is kotlinx.serialization.json.JsonNull }
                                    ?.toString()?.trim('"')
                                    ?: obj["message"]?.takeIf { it !is kotlinx.serialization.json.JsonNull }
                                        ?.toString()?.trim('"')
                                    ?: return@forEach
                                val target = list.getOrNull(index + webHiddenPrefixCount)?.currentMessage
                                if (target != null && target.parts.filterIsInstance<me.rerere.ai.ui.UIMessagePart.Text>().joinToString("\n") { it.text } != text) {
                                    vm.handleMessageEdit(listOf(me.rerere.ai.ui.UIMessagePart.Text(text)), target.id)
                                }
                            }
                        }
                    },
                    onCreateChatMessages = { payload ->
                        runCatching {
                            val items = kotlinx.serialization.json.Json
                                .parseToJsonElement(payload) as? kotlinx.serialization.json.JsonArray
                                ?: return@runCatching
                            items.forEach { element ->
                                val obj = element as? kotlinx.serialization.json.JsonObject ?: return@forEach
                                val text = obj["mes"]?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.toString()?.trim('"')
                                    ?: obj["message"]?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.toString()?.trim('"')
                                    ?: return@forEach
                                val roleStr = obj["role"]?.toString()?.trim('"')
                                val isUser = obj["is_user"]?.toString() == "true" || roleStr == "user"
                                val name = obj["name"]?.toString()?.trim('"')?.takeIf { it.isNotBlank() && it != "null" }
                                vm.handleInsertMessage(
                                    role = when {
                                        roleStr == "system" -> MessageRole.SYSTEM
                                        isUser -> MessageRole.USER
                                        else -> MessageRole.ASSISTANT
                                    },
                                    text = text,
                                    name = name,
                                )
                            }
                        }
                    },
                    onDeleteChatMessages = { payload ->
                        runCatching {
                            val list = conversation.messageNodes
                            val ids = kotlinx.serialization.json.Json
                                .parseToJsonElement(payload) as? kotlinx.serialization.json.JsonArray
                                ?: return@runCatching
                            ids.forEach { element ->
                                val index = element.toString().trim('"').toIntOrNull() ?: return@forEach
                                list.getOrNull(index + webHiddenPrefixCount)?.currentMessage?.let { vm.deleteMessage(it) }
                            }
                        }
                    },
                    // 宏一律走后端引擎（与开场白同一入口），页面与卡片都不自己实现宏语义
                    onSubstituteMacros = { text ->
                        me.rerere.rikkahub.data.ai.transformers.PlaceholderTransformer
                            .substituteGreetingMacros(context, setting, chatAssistant, text, conversation.id)
                    },
                    events = webEvents,
                    // 卡片里的本地路由请求在 IO 线程执行，避免在主线程触发 NetworkOnMainThreadException / ANR
                    onHttpRequest = { payload, done ->
                        pageScope.launch {
                            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching {
                                    val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                        as? kotlinx.serialization.json.JsonObject
                                    val method = obj?.get("method")?.toString()?.trim('"') ?: "GET"
                                    val url = obj?.get("url")?.toString()?.trim('"') ?: ""
                                    val body = obj?.get("body")?.toString()?.trim('"').orEmpty()
                                    val absolute = if (url.startsWith("http")) url else "http://127.0.0.1$url"
                                    val connection = (java.net.URL(absolute).openConnection() as java.net.HttpURLConnection).apply {
                                        requestMethod = method.uppercase()
                                        connectTimeout = 15_000
                                        readTimeout = 20_000
                                        if (body.isNotEmpty() && method.uppercase() != "GET") {
                                            doOutput = true
                                            outputStream.use { it.write(body.toByteArray()) }
                                        }
                                    }
                                    try {
                                        val status = connection.responseCode
                                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                                        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                                        buildJsonObject {
                                            put("status", JsonPrimitive(status))
                                            put("body", JsonPrimitive(text))
                                            put("contentType", JsonPrimitive(connection.contentType ?: "application/json"))
                                        }.toString()
                                    } finally {
                                        connection.disconnect()
                                    }
                                }.getOrElse { error ->
                                    buildJsonObject {
                                        put("status", JsonPrimitive(0))
                                        put("body", JsonPrimitive(""))
                                        put("error", JsonPrimitive(error.message.orEmpty()))
                                    }.toString()
                                }
                            }
                            done(result)
                        }
                    },
                    onSelectSwipe = { payload ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val nodeId = obj?.get("nodeId")?.toString()?.trim('"')
                            val index = obj?.get("index")?.toString()?.trim('"')?.toIntOrNull()
                            val node = conversation.messageNodes.firstOrNull { it.id.toString() == nodeId }
                            if (node != null && index != null) vm.selectMessageNode(node.id, index)
                        }
                    },
                    onUpdateMvu = { messageId, dataJson ->
                        vm.updateMessageMvu(messageId, dataJson)
                    },
                    onWorldbook = { payload, done ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val op = obj?.get("op")?.toString()?.trim('"').orEmpty()
                            val name = obj?.get("name")?.toString()?.trim('"').orEmpty()
                            val entriesJson = (obj?.get("entries") as? kotlinx.serialization.json.JsonArray)
                            val result = when (op) {
                                "set" -> {
                                    val createOnly = obj?.get("createOnly")?.toString() == "true"
                                    val existing = setting.lorebooks.find { it.name == name }
                                    if (createOnly && existing != null) {
                                        "false"
                                    } else {
                                        val entries = entriesJson?.mapNotNull { element ->
                                            (element as? kotlinx.serialization.json.JsonObject)?.let {
                                                jsonToLorebookEntry(it)
                                            }
                                        }.orEmpty()
                                        vm.updateSettings { s ->
                                            val book = s.lorebooks.find { it.name == name }
                                            val updated = if (book == null) {
                                                s.lorebooks + me.rerere.rikkahub.data.model.Lorebook(name = name, entries = entries)
                                            } else {
                                                s.lorebooks.map {
                                                    if (it.name == name) it.copy(entries = entries) else it
                                                }
                                            }
                                            s.copy(lorebooks = updated)
                                        }
                                        if (existing == null) "true" else "false"
                                    }
                                }

                                "delete" -> {
                                    val existed = setting.lorebooks.any { it.name == name }
                                    if (existed) {
                                        vm.updateSettings { s -> s.copy(lorebooks = s.lorebooks.filterNot { it.name == name }) }
                                    }
                                    existed.toString()
                                }

                                "setGlobal" -> {
                                    val names = (obj?.get("names") as? kotlinx.serialization.json.JsonArray)
                                        ?.mapNotNull { it.toString().trim('"').takeIf { text -> text.isNotBlank() } }
                                        .orEmpty()
                                    vm.updateSettings { s ->
                                        s.copy(huadengSettings = s.huadengSettings.copy(globalWorldbookNames = names))
                                    }
                                    "true"
                                }

                                "setChar" -> {
                                    val primary = obj?.get("primary")?.toString()?.trim('"')?.takeIf { it.isNotBlank() && it != "null" }
                                    val additional = (obj?.get("additional") as? kotlinx.serialization.json.JsonArray)
                                        ?.mapNotNull { it.toString().trim('"').takeIf { text -> text.isNotBlank() } }
                                        .orEmpty()
                                    val names = listOfNotNull(primary) + additional
                                    val ids = names.mapNotNull { n -> setting.lorebooks.find { it.name == n }?.id }.toSet()
                                    val assistantId = chatAssistant.id
                                    vm.updateSettings { s ->
                                        s.copy(assistants = s.assistants.map {
                                            if (it.id == assistantId) it.copy(lorebookIds = ids) else it
                                        })
                                    }
                                    "true"
                                }

                                else -> "false"
                            }
                            done(result)
                        }.onFailure { done("false") }
                    },
                    onPersona = { payload, done ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val op = obj?.get("op")?.toString()?.trim('"').orEmpty()
                            fun resolvePersona(key: String): me.rerere.rikkahub.data.model.Persona? {
                                val k = key.trim()
                                return when {
                                    k.isBlank() || k == "current" -> setting.resolveEffectivePersona(assistant.id)
                                    else -> setting.personas.find { it.name == k }
                                        ?: setting.personas.find { it.id.toString() == k }
                                }
                            }
                            val result = when (op) {
                                "set" -> {
                                    val id = obj?.get("id")?.toString()?.trim('"').orEmpty()
                                    val target = resolvePersona(id)
                                    val partial = obj?.get("persona") as? kotlinx.serialization.json.JsonObject
                                    if (target == null || partial == null) {
                                        "false"
                                    } else {
                                        val merged = jsonToPersona(partial, target)
                                        vm.updateSettings { s ->
                                            s.copy(personas = s.personas.map { if (it.id == target.id) merged else it })
                                        }
                                        "true"
                                    }
                                }

                                "create" -> {
                                    val name = obj?.get("name")?.toString()?.trim('"').orEmpty()
                                    val partial = obj?.get("persona") as? kotlinx.serialization.json.JsonObject
                                    if (name.isBlank() || setting.personas.any { it.name == name }) {
                                        "false"
                                    } else {
                                        val persona = jsonToPersona(
                                            partial ?: kotlinx.serialization.json.JsonObject(emptyMap()),
                                            me.rerere.rikkahub.data.model.Persona(name = name),
                                        )
                                        vm.updateSettings { s -> s.copy(personas = s.personas + persona) }
                                        "true"
                                    }
                                }

                                "delete" -> {
                                    val id = obj?.get("id")?.toString()?.trim('"').orEmpty()
                                    val target = resolvePersona(id)
                                    if (target == null) {
                                        "false"
                                    } else {
                                        vm.updateSettings { s -> s.copy(personas = s.personas.filterNot { it.id == target.id }) }
                                        "true"
                                    }
                                }

                                else -> "false"
                            }
                            done(result)
                        }.onFailure { done("false") }
                    },
                    onCharacter = { payload, done ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val op = obj?.get("op")?.toString()?.trim('"').orEmpty()
                            fun resolveCharacter(key: String): me.rerere.rikkahub.data.model.Assistant? {
                                val k = key.trim()
                                return when {
                                    k.isBlank() || k == "current" -> chatAssistant
                                    else -> setting.assistants.find { it.name == k }
                                        ?: setting.assistants.find { it.id.toString() == k }
                                }
                            }
                            val result = when (op) {
                                "set" -> {
                                    val id = obj?.get("id")?.toString()?.trim('"').orEmpty()
                                    val target = resolveCharacter(id)
                                    val partial = obj?.get("character") as? kotlinx.serialization.json.JsonObject
                                    if (target == null || partial == null) {
                                        "false"
                                    } else {
                                        val updated = applyCharacterJson(target, partial)
                                        vm.updateSettings { s ->
                                            s.copy(assistants = s.assistants.map { if (it.id == target.id) updated else it })
                                        }
                                        "true"
                                    }
                                }

                                "create" -> {
                                    val name = obj?.get("name")?.toString()?.trim('"').orEmpty()
                                    val partial = obj?.get("character") as? kotlinx.serialization.json.JsonObject
                                    if (name.isBlank() || setting.assistants.any { it.name == name }) {
                                        "false"
                                    } else {
                                        val created = applyCharacterJson(
                                            me.rerere.rikkahub.data.model.Assistant(name = name),
                                            partial ?: kotlinx.serialization.json.JsonObject(emptyMap()),
                                        )
                                        vm.updateSettings { s -> s.copy(assistants = s.assistants + created) }
                                        "true"
                                    }
                                }

                                "delete" -> {
                                    val id = obj?.get("id")?.toString()?.trim('"').orEmpty()
                                    val target = resolveCharacter(id)
                                    if (target == null) {
                                        "false"
                                    } else {
                                        vm.updateSettings { s -> s.copy(assistants = s.assistants.filterNot { it.id == target.id }) }
                                        "true"
                                    }
                                }

                                else -> "false"
                            }
                            done(result)
                        }.onFailure { done("false") }
                    },
                    onPreset = { payload, done ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val op = obj?.get("op")?.toString()?.trim('"').orEmpty()
                            val name = obj?.get("name")?.toString()?.trim('"').orEmpty()
                            val presets = setting.huadengSettings.tavernPresets
                            val result = when (op) {
                                "save" -> {
                                    val preset = obj?.get("preset") as? kotlinx.serialization.json.JsonObject
                                    val createOnly = obj?.get("createOnly")?.toString() == "true"
                                    val exists = presets.containsKey(name)
                                    if (name.isBlank() || preset == null || (createOnly && exists)) {
                                        "false"
                                    } else {
                                        val target = applyPresetToAssistant(chatAssistant, preset)
                                        vm.updateSettings { s ->
                                            s.copy(
                                                assistants = s.assistants.map { if (it.id == target.id) target else it },
                                                huadengSettings = s.huadengSettings.copy(
                                                    tavernPresets = s.huadengSettings.tavernPresets + (name to preset),
                                                    loadedPresetName = name,
                                                ),
                                            )
                                        }
                                        if (exists) "false" else "true"
                                    }
                                }

                                "delete" -> {
                                    if (!presets.containsKey(name)) {
                                        "false"
                                    } else {
                                        vm.updateSettings { s ->
                                            s.copy(
                                                huadengSettings = s.huadengSettings.copy(
                                                    tavernPresets = s.huadengSettings.tavernPresets - name,
                                                    loadedPresetName = s.huadengSettings.loadedPresetName
                                                        ?.takeUnless { it == name },
                                                ),
                                            )
                                        }
                                        "true"
                                    }
                                }

                                "rename" -> {
                                    val newName = obj?.get("newName")?.toString()?.trim('"').orEmpty()
                                    val preset = presets[name]
                                    if (preset == null || newName.isBlank() || presets.containsKey(newName)) {
                                        "false"
                                    } else {
                                        vm.updateSettings { s ->
                                            s.copy(
                                                huadengSettings = s.huadengSettings.copy(
                                                    tavernPresets = s.huadengSettings.tavernPresets - name + (newName to preset),
                                                    loadedPresetName = s.huadengSettings.loadedPresetName
                                                        ?.let { if (it == name) newName else it },
                                                ),
                                            )
                                        }
                                        "true"
                                    }
                                }

                                "load" -> {
                                    val preset = presets[name] as? kotlinx.serialization.json.JsonObject
                                    if (preset == null) {
                                        "false"
                                    } else {
                                        val target = applyPresetToAssistant(chatAssistant, preset)
                                        vm.updateSettings { s ->
                                            s.copy(
                                                assistants = s.assistants.map { if (it.id == target.id) target else it },
                                                huadengSettings = s.huadengSettings.copy(loadedPresetName = name),
                                            )
                                        }
                                        "true"
                                    }
                                }

                                else -> "false"
                            }
                            done(result)
                        }.onFailure { done("false") }
                    },
                    onTavernRegex = { payload, done ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val type = obj?.get("type")?.toString()?.trim('"').orEmpty()
                            val name = obj?.get("name")?.toString()?.trim('"').orEmpty()
                            val regexesJson = obj?.get("regexes") as? kotlinx.serialization.json.JsonArray
                            val regexes = jsonToAssistantRegexes(regexesJson)
                            val result = when (type) {
                                "global" -> {
                                    vm.updateSettings { s ->
                                        val existing = s.regexGroups.find { it.name == resources.getString(R.string.chat_tavern_assistant) }
                                        val updated = if (existing == null) {
                                            s.regexGroups + me.rerere.rikkahub.data.model.RegexGroup(
                                                name = resources.getString(R.string.chat_tavern_assistant),
                                                regexes = regexes,
                                            )
                                        } else {
                                            s.regexGroups.map { if (it.id == existing.id) it.copy(regexes = regexes) else it }
                                        }
                                        s.copy(regexGroups = updated)
                                    }
                                    "true"
                                }

                                "character" -> {
                                    val target = setting.assistants.find { it.name == name }
                                        ?: setting.assistants.find { it.id.toString() == name }
                                        ?: if (name.isBlank() || name == "current") chatAssistant else null
                                    if (target == null) {
                                        "false"
                                    } else {
                                        vm.updateSettings { s ->
                                            s.copy(assistants = s.assistants.map {
                                                if (it.id == target.id) it.copy(regexes = regexes) else it
                                            })
                                        }
                                        "true"
                                    }
                                }

                                "preset" -> {
                                    val presetName = if (name.isBlank() || name == "in_use") {
                                        setting.huadengSettings.loadedPresetName.orEmpty()
                                    } else {
                                        name
                                    }
                                    val preset = setting.huadengSettings.tavernPresets[presetName]
                                        as? kotlinx.serialization.json.JsonObject
                                    if (preset == null || regexesJson == null) {
                                        "false"
                                    } else {
                                        val extensions = (preset["extensions"] as? kotlinx.serialization.json.JsonObject)
                                            ?: kotlinx.serialization.json.JsonObject(emptyMap())
                                        val newExtensions = kotlinx.serialization.json.JsonObject(
                                            extensions + ("regex_scripts" to regexesJson),
                                        )
                                        val newPreset = kotlinx.serialization.json.JsonObject(
                                            preset + ("extensions" to newExtensions),
                                        )
                                        vm.updateSettings { s ->
                                            s.copy(
                                                huadengSettings = s.huadengSettings.copy(
                                                    tavernPresets = s.huadengSettings.tavernPresets + (presetName to newPreset),
                                                ),
                                            )
                                        }
                                        "true"
                                    }
                                }

                                else -> "false"
                            }
                            done(result)
                        }.onFailure { done("false") }
                    },
                    onClipboard = { text ->
                        runCatching {                            val clip = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clip.setPrimaryClip(android.content.ClipData.newPlainText("card", text))
                        }
                    },
                    // 页面内的操作按钮直接执行，不再弹原生菜单
                    onMessageAction = { payload ->
                        runCatching {
                            val obj = kotlinx.serialization.json.Json.parseToJsonElement(payload)
                                as? kotlinx.serialization.json.JsonObject
                            val action = obj?.get("action")?.toString()?.trim('"').orEmpty()
                            val id = obj?.get("id")?.toString()?.trim('"').orEmpty()
                            val currentNodes = conversation.messageNodes
                            val messageIndex = currentNodes.indexOfFirst { it.currentMessage.id.toString() == id }
                            val message = currentNodes.getOrNull(messageIndex)?.currentMessage
                            if (message != null && action.isEmpty()) {
                                // 只给 id：打开原生菜单（复制、编辑、翻译、重试等）
                                webActionIndex = messageIndex
                            } else if (message != null) {
                                if (action == "menu" || action !in WEB_ACTIONS) {
                                    webActionIndex = messageIndex
                                    return@runCatching
                                }
                                when (action) {
                                    "copy" -> {
                                        val text = message.parts
                                            .filterIsInstance<me.rerere.ai.ui.UIMessagePart.Text>()
                                            .joinToString("\n") { it.text }
                                        val clip = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                            as android.content.ClipboardManager
                                        clip.setPrimaryClip(android.content.ClipData.newPlainText("message", text))
                                        toaster.show(resources.getString(R.string.copied))
                                    }

                                    "delete" -> vm.deleteMessage(message)
                                    "regenerate" -> vm.regenerateAtMessage(message, regenerateAssistantMsg = true)
                                    "translate" -> webTranslateMessage = message
                                    "favorite" -> {
                                        val node = conversation.messageNodes.find { node ->
                                            node.messages.any { it.id == message.id }
                                        }
                                        if (node != null) vm.toggleMessageFavorite(node)
                                    }

                                    "share" -> {
                                        val text = message.parts
                                            .filterIsInstance<me.rerere.ai.ui.UIMessagePart.Text>()
                                            .joinToString("\n") { it.text }
                                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(android.content.Intent.EXTRA_TEXT, text)
                                        }
                                        context.startActivity(android.content.Intent.createChooser(intent, null))
                                    }

                                    "edit" -> {
                                        inputState.beginEdit(message)
                                    }

                                    "speak" -> {
                                        if (tts.isSpeaking.value) {
                                            tts.stop()
                                        } else {
                                            var text = message.toText()
                                            if (setting.displaySetting.ttsOnlyReadQuoted) {
                                                text = text.extractQuotedContentAsText() ?: text
                                            }
                                            if (setting.displaySetting.ttsOnlyReadOutsideBrackets) {
                                                text = text.removeBracketedContent() ?: text
                                            }
                                            if (text.isNotBlank()) tts.speak(text)
                                        }
                                    }
                                }
                            }
                        }
                    },
                    safeAreaTop = innerPadding.calculateTopPadding(),
                    safeAreaBottom = innerPadding.calculateBottomPadding(),
                    onMessagesJson = {
                        kotlinx.serialization.json.buildJsonArray {
                            webRawVisibleMessages.forEachIndexed { index, message ->
                                add(
                                    kotlinx.serialization.json.buildJsonObject {
                                        put("message_id", JsonPrimitive(index))
                                        put("name", JsonPrimitive(message.role.name))
                                        val roleName = when (message.role) {
                                            MessageRole.USER -> "user"
                                            MessageRole.SYSTEM -> "system"
                                            else -> "assistant"
                                        }
                                        put("role", JsonPrimitive(roleName))
                                        put("is_user", JsonPrimitive(message.role == MessageRole.USER))
                                        put("is_system", JsonPrimitive(message.role == MessageRole.SYSTEM))
                                        put("is_hidden", JsonPrimitive(false))
                                        put("extra", kotlinx.serialization.json.buildJsonObject { })
                                        val text = message.parts
                                            .filterIsInstance<me.rerere.ai.ui.UIMessagePart.Text>()
                                            .joinToString("\n") { it.text }
                                        put("mes", JsonPrimitive(text))
                                        // 酒馆脚本读 mes，也常用 message；两个都给
                                        put("message", JsonPrimitive(text))
                                    },
                                )
                            }
                        }.toString()
                    },
                    onInsertSymbol = { symbol -> inputState.insertSymbol(symbol) },
                    onSlash = { command ->
                        val trimmed = command.trim()
                        val sendPrefix = "/send "
                        if (trimmed.startsWith(sendPrefix)) {
                            vm.handleMessageSend(listOf(UIMessagePart.Text(trimmed.removePrefix(sendPrefix))))
                        } else {
                            toaster.show(
                                resources.getString(R.string.huadeng_frontend_card_slash_unsupported, trimmed),
                                type = ToastType.Warning,
                            )
                        }
                    },
                    onSend = { text ->
                        vm.handleMessageSend(listOf(UIMessagePart.Text(text)))
                    },
                    onStop = { vm.stopGeneration() },
                    onRegenerate = { conversation.messageNodes.lastOrNull()?.currentMessage?.let { vm.regenerateAtMessage(it) } },
                    onOpenLink = { url -> runCatching { uriHandler.openUri(url) } },
                    onOpenImage = { url -> webPreviewImage = url },
                    // 铺满全屏：原生标题栏与输入栏由 Scaffold 覆盖在其上
                    modifier = Modifier.fillMaxSize(),
                )
                // 前端卡模式没有原生消息列表，错误卡片得自己浮在 WebView 上，
                // 否则中转站报错、压缩失败这类错误在这里完全不可见
                ErrorCardsDisplay(
                    errors = errors,
                    onDismissError = onDismissError,
                    onClearAllErrors = onClearAllErrors,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(5f),
                )
                if (previewMode) {
                    val previewBg = MaterialTheme.colorScheme.background.takeIf { it.alpha > 0.5f }
                        ?: MaterialTheme.colorScheme.surface
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = previewBg,
                    ) {
                        ChatListPreview(
                            showAllHistory = showHistory,
                            innerPadding = innerPadding,
                            conversation = conversation,
                            settings = setting,
                            hazeState = hazeState,
                            onJumpToMessage = { index ->
                                previewMode = false
                                webScrollToMessageId = webVisibleNodes.getOrNull(index)?.currentMessage?.id?.toString()
                            },
                        )

                    }
                }
                }
            } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(topBarScrollConnection),
            ) {
            ChatList(
                initialShowAllHistory = showHistory,
                jumpToVisibleIndex = readyJump?.position?.visibleIndex,
                onJumpConsumed = { finishJump() },
                innerPadding = innerPadding,
                conversation = conversation,
                state = chatListState,
                loading = loadingJob != null,
                processingStatus = processingStatus,
                previewMode = previewMode,
                settings = setting,
                hazeState = hazeState,
                errors = errors,
                onDismissError = onDismissError,
                onClearAllErrors = onClearAllErrors,
                onRegenerate = { vm.regenerateAtMessage(it) },
                onImpersonate = if (inputState.isEditing()) null else { msg ->
                    inputState.draftWriter()?.invoke(msg.toText())
                },
                onEdit = { msg ->
                    inputState.beginEdit(msg)
                },
                onForkMessage = { msg ->
                    scope.launch {
                        val fork = vm.forkMessage(message = msg)
                        navigateToChatPage(navController, chatId = fork.id)
                    }
                },
                onDelete = {
                    if (loadingJob != null) {
                        vm.showDeleteBlockedWhileGeneratingError()
                    } else {
                        vm.deleteMessage(it)
                    }
                },
                onDeleteMessages = { messages ->
                    if (loadingJob != null) {
                        vm.showDeleteBlockedWhileGeneratingError()
                    } else {
                        vm.deleteMessages(messages)
                    }
                },

                onUpdateMessage = vm::updateMessageNode,
                onClickSuggestion = { suggestion ->
                    if (inputState.isEditing()) inputState.clearInput()
                    inputState.setMessageText(suggestion)
                },
                onTranslate = { message, locale ->
                    vm.translateMessage(message, locale)
                },
                onClearTranslation = { message ->
                    vm.clearTranslationField(message.id)
                },
                onJumpToMessage = { index ->
                    previewMode = false
                    scope.launch {
                        chatListState.requestScrollToItem(index)
                    }
                },
                onToolApproval = { toolCallId, approved, reason ->
                    vm.handleToolApproval(toolCallId, approved, reason)
                },
                onToolAnswer = { toolCallId, answer ->
                    vm.handleToolAnswer(toolCallId, answer)
                },
                onToggleFavorite = { node ->
                    vm.toggleMessageFavorite(node)
                },
                onConversationSystemPromptChange = { newPrompt ->
                    vm.updateConversation(conversation.copy(customSystemPrompt = newPrompt))
                    vm.saveConversationAsync()
                },
                pluginActions = pluginMessageActions,
                onPluginAction = { pluginAction ->
                    when (pluginAction.action) {
                        "slash" -> {
                            vm.handleMessageSend(listOf(UIMessagePart.Text(pluginAction.payload)))
                        }
                        "regenerate" -> conversation.messageNodes.lastOrNull()?.currentMessage?.let {
                            vm.regenerateAtMessage(it)
                        }
                        else -> toaster.show("插件动作: ${pluginAction.label}", type = ToastType.Info)
                    }
                },

            )
            }
            }
        }

        if (showFilesSheet) {
            ChatFilesPickerSheet(
                inputState = inputState,
                setting = setting,
                conversation = conversation,
                assistant = assistant,
                chatModel = currentChatModel,
                vm = vm,
                attachmentPickerActions = attachmentPickerActions,
                onStartVoiceMode = onStartVoiceMode,
                onDismiss = { showFilesSheet = false },
            )
        }
    }
}

@Composable
private fun ChatFilesPickerSheet(
    inputState: ChatInputState,
    setting: Settings,
    conversation: Conversation,
    assistant: Assistant,
    chatModel: Model?,
    vm: ChatVM,
    attachmentPickerActions: ChatAttachmentPickerActions,
    onStartVoiceMode: () -> Unit,
    onDismiss: () -> Unit,
) {
    val voiceState by vm.voiceSession.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var showCompressDialog by remember { mutableStateOf(false) }

    fun dismissAll() {
        showCompressDialog = false
        onDismiss()
    }

    val filesSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    me.rerere.rikkahub.ui.theme.LiquidGlassModalBottomSheet(
        sheetState = filesSheetState,
        onDismissRequest = { dismissAll() },
    ) {
        FilesPicker(
            conversation = conversation,
            state = inputState,
            assistant = assistant,
            chatModel = chatModel,
            mcpManager = vm.mcpManager,
            onCompressContext = vm::handleCompressContext,
            onUpdateAssistant = vm::updateAssistant,
            onUpdateWorkspaceCwd = vm::updateWorkspaceCwd,
            showCompressDialog = showCompressDialog,
            onShowCompressDialogChange = { showCompressDialog = it },
            onDismiss = { dismissAll() },
            onTakePic = attachmentPickerActions.onTakePicture,
            onPickImage = attachmentPickerActions.onPickImage,
            onPickVideo = attachmentPickerActions.onPickVideo,
            onPickAudio = attachmentPickerActions.onPickAudio,
            onPickFile = attachmentPickerActions.onPickFile,
            onSketch = attachmentPickerActions.onSketch,
            onStartVoiceMode = if (
                setting.getSelectedASRProvider()?.supportsServerVadVoiceMode == true &&
                voiceState.phase == VoicePhase.Off
            ) {
                {
                    dismissAll()
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    onStartVoiceMode()
                }
            } else null,
            // 酒馆模式快捷开关：就地写入华灯设置，保持面板不关闭，方便连点确认状态
            onToggleTavernMode = { enabled ->
                vm.updateSettings {
                    it.copy(
                        huadengSettings = it.huadengSettings.copy(enableTavernMode = enabled),
                    )
                }
            },
            onUpdateConversationInjections = vm::updateConversationInjections,
        )
    }
}

// 开场白选择弹窗 — 新对话有多条开场白时自动弹出
@Composable
private fun TopBar(
    settings: Settings,
    assistant: Assistant,
    chatModel: Model?,
    conversation: Conversation,
    bigScreen: Boolean,
    drawerState: DrawerState,
    drawerWidthPxState: FloatState? = null,
    previewMode: Boolean,
    frontendCardMode: Boolean = false,
    collapsed: Boolean = false,
    onExpandTopBar: () -> Unit = {},
    showVnToggle: Boolean = false,
    vnMode: Boolean = false,
    onToggleVnMode: () -> Unit = {},
    onNewChat: () -> Unit,
    onClickMenu: () -> Unit,
    onUpdateTitle: (String) -> Unit,
    onVoiceCall: () -> Unit = {},
    onVideoCall: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val titleState = useEditState<String> {
        onUpdateTitle(it)
    }

    // 消息区在 WebView 或 iOS 26 液态玻璃模式下，顶部状态栏区域加柔和渐隐遮罩，
    // 防止滚过顶栏的正文直接与状态栏时钟/胶囊标题生硬撞车（VN 模式保留全屏立绘不加顶罩）
    val isGlass = LocalMaterialMode.current.isGlass
    val darkMode = me.rerere.rikkahub.ui.theme.LocalDarkMode.current
    val rawBg = MaterialTheme.colorScheme.background
    val scrimColor = if (rawBg.alpha > 0.5f) {
        rawBg
    } else if (darkMode) {
        Color(0xFF070C16)
    } else {
        Color(0xFFEAF2FC)
    }
    val topScrimModifier = if (frontendCardMode || (isGlass && !vnMode)) {
        Modifier.drawWithCache {
            val scrimHeight = size.height + if (frontendCardMode) 24.dp.toPx() else 10.dp.toPx()
            val topAlpha = if (frontendCardMode) 1f else if (darkMode) 0.62f else 0.44f
            val midAlpha = if (frontendCardMode) 0.85f else if (darkMode) 0.26f else 0.16f
            val brush = Brush.verticalGradient(
                0f to scrimColor.copy(alpha = topAlpha),
                0.55f to scrimColor.copy(alpha = midAlpha),
                1f to scrimColor.copy(alpha = 0f),
                startY = 0f,
                endY = scrimHeight,
            )
            onDrawBehind { drawRect(brush, size = Size(size.width, scrimHeight)) }
        }
    } else Modifier
    val editTitleWarning = stringResource(R.string.chat_page_edit_title_warning)
    val provider = chatModel?.findProvider(providers = settings.providers, checkOverwrite = false)
    val ttsReady = settings.getSelectedTTSProvider() != null
    val asrReady = settings.getSelectedASRProvider()?.supportsVoiceCalls == true

    if (isGlass) {
        // 抽屉拖拽时直连 drawerState.currentOffset 实时线性淡出顶栏（零二次插值追尾，零每帧重组），
        // 杜绝右侧边缘看到 ☰/✚ 串扰（Opus 5.5 #2）
        fun computeDrawerVisibilityAlpha(): Float {
            if (bigScreen) return 1f
            val offset = drawerState.currentOffset
            val width = drawerWidthPxState?.floatValue ?: 0f
            val progress = if (!offset.isFinite() || width <= 0f) {
                if (drawerState.currentValue == DrawerValue.Open) 1f else 0f
            } else {
                (1f + offset / width).coerceIn(0f, 1f)
            }
            return 1f - progress
        }
        val topBarVisibleForHaze by remember(drawerState, bigScreen, drawerWidthPxState) {
            derivedStateOf { computeDrawerVisibilityAlpha() > 0.2f }
        }
        val backdropOnlyHaze = LocalBackdropOnlyHazeState.current
        val scopeWebViewActive = frontendCardMode || isCurrentScopeWebViewActive()
        val topBarHazeState = if (scopeWebViewActive) backdropOnlyHaze else LocalHazeState.current
        val topBarLiveHaze = (!scopeWebViewActive || backdropOnlyHaze != null) && topBarVisibleForHaze
        // iOS 26 / Safari 26 悬浮液态玻璃顶栏：
        // 外层容器锁定恒定 60dp 高度（不随折叠变动 Scaffold.innerPadding.top，彻底杜绝下方消息卡片跳位）；
        // 左右操作组固定 Start/End 原地淡入缩放，中央标题胶囊以统一 collapseProgress 独立插值平滑变形居中
        val trailingButtonCount = (if (showVnToggle) 1 else 0) +
            (if (ttsReady && asrReady) 2 else 0) +
            (if (!settings.displaySetting.hideTopBarListButton) 1 else 0) +
            (if (!settings.displaySetting.hideTopBarNewChatButton) 1 else 0)
        val hasTrailing = trailingButtonCount > 0
        val leadingReserved = if (!bigScreen) 52.dp else 0.dp // 44dp 按钮 + 8dp 间距
        val trailingReserved = if (hasTrailing) (trailingButtonCount * 38 + 8 + 8).dp else 0.dp
        val collapseProgress by animateFloatAsState(
            targetValue = if (collapsed) 1f else 0f,
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            label = "TopBarCollapse",
        )
        val titleText = conversation.title.ifBlank { stringResource(R.string.chat_page_new_chat) }
        val collapsedTitleStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
        val textMeasurer = rememberTextMeasurer()
        val collapsedTextWidthPx = remember(titleText, collapsedTitleStyle) {
            textMeasurer.measure(
                text = titleText,
                style = collapsedTitleStyle,
                maxLines = 1,
            ).size.width
        }
        val titleInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = computeDrawerVisibilityAlpha() }
                .then(topScrimModifier)
                .statusBarsPadding()
                .height(60.dp)
                .padding(horizontal = 12.dp),
        ) {
            // 中央标题与模型状态胶囊：Opus 5.5 P0 统一顶栏玻璃档位（#FFF α 0.56 + blur 30dp）
            Layout(
                modifier = Modifier.fillMaxSize(),
                content = {
                    Box(
                        modifier = Modifier
                            .liquidGlassPressScale(titleInteraction, pressedScale = 0.98f)
                            .iosLiquidGlass(
                                shape = CircleShape,
                                tier = GlassTier.L0_CHROME,
                                hazeState = topBarHazeState,
                                elevated = true,
                                smoothing = 0f,
                                blurRadius = 30.dp,
                                bodyAlphaOverride = if (darkMode) 0.54f else 0.58f,
                                enableLiveHaze = topBarLiveHaze,
                                frostedBlurOnly = !vnMode,
                            )
                            .clickable(
                                interactionSource = titleInteraction,
                                indication = null,
                            ) {
                                if (collapsed) {
                                    onExpandTopBar()
                                } else if (conversation.messageNodes.isNotEmpty()) {
                                    titleState.open(conversation.title)
                                } else {
                                    toaster.show(editTitleWarning, type = ToastType.Warning)
                                }
                            }
                            .padding(horizontal = 16.dp),
                        contentAlignment = if (collapseProgress > 0.5f) Alignment.Center else Alignment.CenterStart,
                    ) {
                        Column(verticalArrangement = Arrangement.Center) {
                            Text(
                                text = titleText,
                                maxLines = 1,
                                fontWeight = FontWeight.SemiBold,
                                style = if (collapseProgress > 0.5f) {
                                    MaterialTheme.typography.labelMedium
                                } else {
                                    MaterialTheme.typography.bodyMedium
                                },
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (collapseProgress < 0.45f && chatModel != null && provider != null) {
                                val subtitleAlpha = (1f - collapseProgress * 2.5f).coerceIn(0f, 1f)
                                Text(
                                    text = "${assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }} · ${chatModel.displayName}",
                                    overflow = TextOverflow.Ellipsis,
                                    maxLines = 1,
                                    modifier = Modifier.graphicsLayer { alpha = subtitleAlpha },
                                    color = if (darkMode) Color(0xFFEBEBF5).copy(alpha = 0.64f) else Color(0xFF3C3C43).copy(alpha = 0.62f),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.5.sp,
                                    )
                                )
                            }
                        }
                    }
                },
            ) { measurables, constraints ->
                val totalW = constraints.maxWidth
                val totalH = constraints.maxHeight
                val leadPx = leadingReserved.roundToPx()
                val trailPx = trailingReserved.roundToPx()
                val minPillW = 84.dp.roundToPx()
                val expandedW = (totalW - leadPx - trailPx).coerceIn(minPillW, totalW.coerceAtLeast(minPillW))
                val maxCollapsedW = (totalW - 48.dp.roundToPx()).coerceAtLeast(minPillW)
                val collapsedW = (collapsedTextWidthPx + 36.dp.roundToPx()).coerceIn(minPillW, maxCollapsedW)
                val expandedX = if (layoutDirection == LayoutDirection.Rtl) trailPx else leadPx
                val collapsedX = ((totalW - collapsedW) / 2).coerceAtLeast(0)
                val currentW = (expandedW + (collapsedW - expandedW) * collapseProgress)
                    .roundToInt()
                    .coerceIn(1, totalW.coerceAtLeast(1))
                val expandedH = 44.dp.roundToPx()
                val collapsedH = 34.dp.roundToPx()
                val currentH = (expandedH + (collapsedH - expandedH) * collapseProgress)
                    .roundToInt()
                    .coerceIn(1, totalH.coerceAtLeast(1))
                val currentX = (expandedX + (collapsedX - expandedX) * collapseProgress).roundToInt()
                val currentY = ((totalH - currentH) / 2).coerceAtLeast(0)
                val placeable = measurables.first().measure(Constraints.fixed(currentW, currentH))
                layout(totalW, totalH) {
                    placeable.place(currentX, currentY)
                }
            }

            // 左侧菜单按钮：固定 Start 原地缩放淡入淡出，不瞬移居中
            AnimatedVisibility(
                modifier = Modifier.align(Alignment.CenterStart),
                visible = !bigScreen && !collapsed,
                enter = fadeIn(tween(200)) + scaleIn(tween(220), initialScale = 0.85f),
                exit = fadeOut(tween(150)) + scaleOut(tween(170), targetScale = 0.85f),
            ) {
                LiquidGlassOrbButton(
                    onClick = {
                        scope.launch { if (drawerState.isClosed) drawerState.open() else drawerState.close() }
                    },
                    size = 44.dp,
                    tier = GlassTier.L0_CHROME,
                    hazeState = topBarHazeState,
                    blurRadius = 30.dp,
                    bodyAlphaOverride = if (darkMode) 0.54f else 0.58f,
                    frostedBlurOnly = !vnMode,
                ) {
                    me.rerere.rikkahub.ui.theme.LiquidGlassSymbol(HugeIcons.Menu03, "Messages", modifier = Modifier.size(20.dp))
                }
            }

            // 右侧操作悬浮玻璃胶囊组：固定 End 原地缩放淡入淡出
            AnimatedVisibility(
                modifier = Modifier.align(Alignment.CenterEnd),
                visible = hasTrailing && !collapsed,
                enter = fadeIn(tween(200)) + scaleIn(tween(220), initialScale = 0.85f),
                exit = fadeOut(tween(150)) + scaleOut(tween(170), targetScale = 0.85f),
            ) {
                Row(
                    modifier = Modifier
                        .height(44.dp)
                        .iosLiquidGlass(
                            shape = CircleShape,
                            tier = GlassTier.L0_CHROME,
                            hazeState = topBarHazeState,
                            elevated = true,
                            smoothing = 0f,
                            blurRadius = 30.dp,
                            bodyAlphaOverride = if (darkMode) 0.54f else 0.58f,
                            enableLiveHaze = topBarLiveHaze,
                            frostedBlurOnly = !vnMode,
                        )
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showVnToggle) {
                        IconButton(
                            onClick = onToggleVnMode,
                            modifier = Modifier.size(38.dp),
                        ) {
                            me.rerere.rikkahub.ui.theme.LiquidGlassSymbol(
                                HugeIcons.BookOpen02,
                                contentDescription = "VN Mode",
                                modifier = Modifier.size(19.dp),
                                tint = if (vnMode) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            )
                        }
                    }
                    if (ttsReady && asrReady) {
                        IconButton(
                            onClick = onVideoCall,
                            modifier = Modifier.size(38.dp),
                        ) {
                            me.rerere.rikkahub.ui.theme.LiquidGlassSymbol(HugeIcons.Video01, contentDescription = stringResource(R.string.chat_video_call), modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = onVoiceCall,
                            modifier = Modifier.size(38.dp),
                        ) {
                            me.rerere.rikkahub.ui.theme.LiquidGlassSymbol(HugeIcons.Telephone, contentDescription = stringResource(R.string.chat_voice_call), modifier = Modifier.size(19.dp))
                        }
                    }
                    if (!settings.displaySetting.hideTopBarListButton) {
                        IconButton(
                            onClick = onClickMenu,
                            modifier = Modifier.size(38.dp),
                        ) {
                            me.rerere.rikkahub.ui.theme.LiquidGlassSymbol(
                                if (previewMode) HugeIcons.Cancel01 else HugeIcons.LeftToRightListBullet,
                                contentDescription = null,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                    if (!settings.displaySetting.hideTopBarNewChatButton) {
                        IconButton(
                            onClick = onNewChat,
                            modifier = Modifier.size(38.dp),
                        ) {
                            me.rerere.rikkahub.ui.theme.LiquidGlassSymbol(HugeIcons.MessageAdd01, contentDescription = null, modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }
        }
    } else {
    TopAppBar(
        modifier = topScrimModifier,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        navigationIcon = {
            if (!bigScreen) {
                IconButton(
                    onClick = {
                        // 抽屉已打开时再点一次收起，不必只靠手势划回
                        scope.launch { if (drawerState.isClosed) drawerState.open() else drawerState.close() }
                    }
                ) {
                    Icon(HugeIcons.Menu03, "Messages")
                }
            }
        },
        title = {
            Surface(
                onClick = {
                    if (conversation.messageNodes.isNotEmpty()) {
                        titleState.open(conversation.title)
                    } else {
                        toaster.show(editTitleWarning, type = ToastType.Warning)
                    }
                },
                color = Color.Transparent,
            ) {
                Column {
                    Text(
                        text = conversation.title.ifBlank { stringResource(R.string.chat_page_new_chat) },
                        maxLines = 1,
                        style = MaterialTheme.typography.bodyMedium,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (chatModel != null && provider != null) {
                        Text(
                            text = "${assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }} / ${chatModel.displayName} (${provider.name})",
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 1,
                            color = LocalContentColor.current.copy(0.65f),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                            )
                        )
                    }
                }
            }
        },
        actions = {
            // 语音 / 视频通话：仅在 TTS 与 ASR 均已配置时显示
            if (ttsReady && asrReady) {
                IconButton(onClick = onVideoCall) {
                    Icon(HugeIcons.Video01, contentDescription = stringResource(R.string.chat_video_call))
                }
                IconButton(onClick = onVoiceCall) {
                    Icon(HugeIcons.Telephone, contentDescription = stringResource(R.string.chat_voice_call))
                }
            }
            if (!settings.displaySetting.hideTopBarListButton) {
                IconButton(onClick = onClickMenu) {
                    Icon(
                        if (previewMode) HugeIcons.Cancel01 else HugeIcons.LeftToRightListBullet,
                        contentDescription = null,
                    )
                }
            }
            if (!settings.displaySetting.hideTopBarNewChatButton) {
                IconButton(onClick = onNewChat) {
                    Icon(HugeIcons.MessageAdd01, contentDescription = null)
                }
            }
        },
    )
    }
    titleState.EditStateContent { title, onUpdate ->
        AlertDialog(
            onDismissRequest = { titleState.dismiss() },
            title = { Text(stringResource(R.string.chat_page_edit_title)) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = onUpdate,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = { titleState.confirm() }) {
                    Text(stringResource(R.string.chat_page_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { titleState.dismiss() }) {
                    Text(stringResource(R.string.chat_page_cancel))
                }
            },
        )
    }
}

@Composable
private fun GreetingPickerDialog(
    greetings: List<String>,
    currentGreeting: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val isGlass = LocalMaterialMode.current.isGlass
    val dark = me.rerere.rikkahub.ui.theme.LocalDarkMode.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    me.rerere.rikkahub.ui.theme.LiquidGlassModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.chat_page_select_opening),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            IconButton(onClick = {
                if (isGlass) {
                    onDismiss()
                } else {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
                }
            }) {
                Icon(HugeIcons.Cancel01, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(greetings) { index, greeting ->
                val isSelected = greeting == currentGreeting
                val cardContainer = when {
                    isGlass && isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = if (dark) 0.28f else 0.16f)
                    isGlass -> if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.24f)
                    isSelected -> MaterialTheme.colorScheme.primaryContainer
                    else -> CustomColors.listItemColors.containerColor
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(greeting) },
                    colors = CardDefaults.cardColors(
                        containerColor = cardContainer,
                    ),
                    border = if (isGlass) {
                        androidx.compose.foundation.BorderStroke(
                            0.5.dp,
                            if (dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.65f),
                        )
                    } else null,
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(24.dp),
                        )
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isSelected)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else
                                MaterialTheme.colorScheme.onSurface,
                            lineHeight = 20.sp,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.chat_page_opening_current),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}


// 前端卡动作名，页面回传时据此分流到原生能力
private val WEB_ACTIONS = setOf("copy", "delete", "regenerate", "translate", "favorite", "share", "edit", "speak", "menu")

// ChatPage 与 ChatPageContent 共用同一份判定：只有「对话兼容模式」整页交给 WebView
private fun resolveFrontendCardMode(setting: Settings, conversation: Conversation): Boolean =
    setting.getAssistantOf(conversation).frontendCardMode == FrontendCardMode.CONVERSATION

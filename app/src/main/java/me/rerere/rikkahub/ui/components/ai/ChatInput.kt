package me.rerere.rikkahub.ui.components.ai

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.isTraversalGroup
import me.rerere.rikkahub.ui.components.richtext.isCurrentScopeWebViewActive
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import me.rerere.rikkahub.ui.theme.GlassTier
import me.rerere.rikkahub.ui.theme.LocalBackdropOnlyHazeState
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.iosLiquidGlass
import me.rerere.rikkahub.ui.theme.isGlass
import me.rerere.rikkahub.ui.theme.liquidGlassPressScale
import me.rerere.rikkahub.ui.theme.vibrancyFill
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleStartEffect
import me.rerere.ui.toast.ToastType
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import me.rerere.ui.components.ToggleSurface
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ModelType
import me.rerere.ai.ui.UIMessagePart
import me.rerere.asr.ASRStatus
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronUp
import com.composables.icons.lucide.Lucide
import me.rerere.hugeicons.stroke.Asterisk
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.ArrowUp02
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Fullscreen
import me.rerere.hugeicons.stroke.Package01
import me.rerere.hugeicons.stroke.Zap
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.BackgroundEffectType
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.resolveEffectivePersona
import me.rerere.rikkahub.data.datastore.getQuickMessagesOfAssistant
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.skills.SkillManager
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.ThemeIconSet
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.QuickMessage
import me.rerere.rikkahub.service.ChatService
import me.rerere.rikkahub.service.MessageQueueState
import me.rerere.rikkahub.service.QueuedMessage
import me.rerere.rikkahub.ui.components.ai.completion.ChatCompletionItem
import me.rerere.rikkahub.ui.components.ai.completion.ChatCompletionList
import me.rerere.rikkahub.ui.components.ai.completion.ChatCompletionProvider
import me.rerere.rikkahub.ui.components.ai.SlashCommand
import me.rerere.rikkahub.ui.components.ai.collectSlashCommands
import me.rerere.rikkahub.ui.components.ai.matchSlashCommand
import me.rerere.rikkahub.ui.components.ui.KeepScreenOn
import me.rerere.rikkahub.ui.components.ui.ThemedIcon
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.components.ui.permission.PermissionManager
import me.rerere.rikkahub.ui.components.ui.permission.PermissionRecordAudio
import me.rerere.rikkahub.ui.components.ui.permission.rememberPermissionState
import me.rerere.rikkahub.ui.context.LocalASRState
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.utils.SoundEffectPlayer
import org.koin.compose.koinInject
import kotlin.time.Duration.Companion.seconds
import me.rerere.rikkahub.ui.pages.chat.VoicePhase
import me.rerere.rikkahub.ui.pages.chat.VoiceSessionState
import kotlin.uuid.Uuid

@Composable
fun ChatInput(
    state: ChatInputState,
    loading: Boolean,
    settings: Settings,
    hasFrontendCard: Boolean = false,
    proxyMenu: String? = null,
    onProxyMenuHandled: () -> Unit = {},
    hideToolbar: Boolean = false,
    // 会话视角下的助手和模型：会话开始后以会话上固定的配置为准
    assistant: Assistant,
    chatModel: Model?,
    hazeState: HazeState,
    onUpdateSearchMode: (SearchMode) -> Unit,
    modifier: Modifier = Modifier,
    completionProviders: List<ChatCompletionProvider> = emptyList(),
    onUpdateChatModel: (Model) -> Unit,
    onUpdateAssistant: (Assistant) -> Unit,
    onUpdateSearchService: (Int) -> Unit,
    onMoreClick: () -> Unit,
    onCancelClick: () -> Unit,
    onSendClick: () -> Unit,
    onUpdateConversation: (Conversation) -> Unit = {},
    onCompressContext: (String, String, String) -> Unit = { _, _, _ -> },
    onLongSendClick: () -> Unit,
    onSlashDuplicate: (() -> Unit)? = null,
    onSlashInsert: ((MessageRole, String, String?, Int?) -> Unit)? = null,
    onSlashPersona: ((String, String) -> Unit)? = null,
    onSlashTrigger: (() -> Unit)? = null,
    onSlashSysgen: ((String, String?, Int?, Boolean) -> Unit)? = null,
    onSlashVar: ((SlashVarOp, String, String) -> String?)? = null,
    onSlashContinue: ((String) -> Unit)? = null,
    onSlashImpersonate: ((String) -> Unit)? = null,
    onSlashRerollPick: ((String) -> Unit)? = null,
    onSlashGen: ((ChatService.GenArgs, (String) -> Unit) -> Unit)? = null,
    messageQueue: MessageQueueState = MessageQueueState(),
    onRemoveQueuedMessage: (Uuid) -> Unit = {},
    onBeginEditQueuedMessage: (Uuid) -> QueuedMessage? = { null },
    onFinishEditQueuedMessage: (Uuid, List<UIMessagePart>?) -> Unit = { _, _ -> },
    onResumeMessageQueue: () -> Unit = {},
    onStartVoiceMode: (() -> Unit)? = null,
    voiceState: VoiceSessionState = VoiceSessionState(),
    onStopVoiceMode: () -> Unit = {},
) {
    val toaster = LocalToaster.current
    val skillManager: SkillManager = koinInject()
    val slashContext = LocalContext.current
    val generatingMessage = stringResource(R.string.slash_toast_generating)
    val slashCommands = remember(assistant.enabledSkills) {
        val allSkills = skillManager.listSkills()
        val enabledSkills = allSkills.filter { it.name in assistant.enabledSkills }
        collectSlashCommands(enabledSkills, slashContext)
    }
    // 输入框背景颜色（聊天外观自定义），未设置时跟随主题
    val containerColor = settings.displaySetting.inputFieldColor?.toComposeColor()
        ?: MaterialTheme.colorScheme.surfaceContainerLow

    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    val asr = LocalASRState.current
    val asrState by asr.state.collectAsState()
    if (asr.isBatchDictation) {
        LifecycleStartEffect(asr, state) {
            onStopOrDispose { asr.cancelDictation() }
        }
    }

// 键盘弹出时让底部两角变直角，贴合 IME
    val imeVisible = WindowInsets.isImeVisible
    // /help 弹窗状态：手动输入 /help 和点命令建议共用同一状态
    var showHelpDialog by remember { mutableStateOf(false) }
    var searchSheetOpen by remember { mutableStateOf(false) }
    var reasoningSheetOpen by remember { mutableStateOf(false) }
    val anyToolSheetOpen = searchSheetOpen || reasoningSheetOpen || showHelpDialog
    val isGlassMode = LocalMaterialMode.current.isGlass
    val vnMode = isGlassMode && settings.displaySetting.visualNovelMode
    var inputFocused by remember { mutableStateOf(false) }
    var expandToolsOverride by remember { mutableStateOf(false) }
    LaunchedEffect(proxyMenu) {
        when (proxyMenu) {
            "search" -> {
                if (!hideToolbar && !settings.displaySetting.hideSearchPicker) {
                    expandToolsOverride = true
                } else {
                    onProxyMenuHandled()
                }
            }
            "reasoning" -> {
                if (!hideToolbar &&
                    !settings.displaySetting.hideReasoningPicker &&
                    chatModel?.abilities?.contains(ModelAbility.REASONING) == true
                ) {
                    expandToolsOverride = true
                } else {
                    onProxyMenuHandled()
                }
            }
            "more" -> {
                if (!settings.displaySetting.hideMoreButton) {
                    onMoreClick()
                }
                onProxyMenuHandled()
            }
            "model" -> {
                if (hideToolbar || settings.displaySetting.hideModelPicker) {
                    onProxyMenuHandled()
                }
            }
        }
    }
    val inputEmpty by remember(state) { derivedStateOf { state.isEmpty() } }
    // 纯换行不可发送，但失焦后仍需保留多行布局。
    val draftEmpty by remember(state) {
        derivedStateOf { isCompactDraftEmpty(state) }
    }
    val staticInput by remember(state, loading) {
        derivedStateOf {
            useStaticInputBackground(
                loading = loading,
                editingAssistant = state.isEditing() && (state.editingAssistant || state.editingReasoning != null),
                length = state.textContent.text.length,
            )
        }
    }
    val isCompactSingleLine = isGlassMode &&
        !hideToolbar &&
        !inputFocused &&
        !expandToolsOverride &&
        !anyToolSheetOpen &&
        !asrState.isRecording &&
        draftEmpty &&
        !state.isEditing() &&
        voiceState.phase == VoicePhase.Off &&
        !loading
    val containerShape: RoundedCornerShape = when {
        isGlassMode -> when {
            isCompactSingleLine -> RoundedCornerShape(if (vnMode) 22.dp else 26.dp)
            imeVisible -> RoundedCornerShape(24.dp)
            else -> RoundedCornerShape(28.dp)
        }
        imeVisible -> MaterialTheme.shapes.largeIncreased.let { it as RoundedCornerShape }.copy(
            bottomStart = CornerSize(0.dp),
            bottomEnd = CornerSize(0.dp),
        )
        else -> MaterialTheme.shapes.largeIncreased as RoundedCornerShape
    }
    val modelListState = rememberModelListState(
        modelId = chatModel?.id,
        providers = settings.providers,
        type = ModelType.CHAT,
    )

    fun handleLoadingAction(): Boolean {
        if (!loading) return false
        // 与发送按钮的 showStop 一致：只有空输入才停止，普通消息交给发送队列。
        if (state.isEmpty()) {
            onCancelClick()
            return true
        }
        if (state.isEditing() || state.textContent.text.toString().trimStart().startsWith("/")) {
            toaster.show(generatingMessage)
            return true
        }
        return false
    }

    fun sendMessage() {
        if (handleLoadingAction()) return
        if (state.isEditing()) {
            onSendClick()
            return
        }
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        val text = state.textContent.text.toString().trimStart()
        if (text.startsWith("/")) {
            val cmd = matchSlashCommand(text, slashCommands)
            if (cmd != null) {
                val args = text.substringAfter(" ", "").trim()
                if (cmd.builtinKind != null) {
                    handleBuiltinSlash(
                        cmd = cmd,
                        args = args,
                        onShowHelp = { showHelpDialog = true },
                        state = state,
                        toaster = toaster,
                        settings = settings,
                        assistant = assistant,
                        onUpdateAssistant = onUpdateAssistant,
                        onSlashDuplicate = onSlashDuplicate,
                        onSlashInsert = onSlashInsert,
                        onSlashPersona = onSlashPersona,
                        onSlashTrigger = onSlashTrigger,
                        onSlashSysgen = onSlashSysgen,
                        onSlashVar = onSlashVar,
                        onSlashContinue = onSlashContinue,
                        onSlashImpersonate = onSlashImpersonate,
                        onSlashRerollPick = onSlashRerollPick,
                        onSlashGen = onSlashGen,
                        context = slashContext,
                    )
                } else {
                    // 技能命令：与弹窗点击一致，把替换后的内容填回输入框
                    val argsList = args.split(" ", limit = 10)
                    var content = cmd.content
                        .replace("\$ARGUMENTS", args)
                        .replace("\$ARGS", args)
                    for (i in 0..9) {
                        val value = argsList.getOrElse(i) { "" }
                        content = content.replace("\$ARGS.$i", value)
                    }
                    state.setMessageText(content)
                }
                return
            }
        }
        onSendClick()
    }

    fun sendMessageWithoutAnswer() {
        if (handleLoadingAction()) return
        if (!state.isEditing()) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
        onLongSendClick()
    }

    val hapticFeedback = LocalHapticFeedback.current
    val soundEffectPlayer: SoundEffectPlayer = koinInject()
    LaunchedEffect(Unit) {
        soundEffectPlayer.preload(R.raw.asr_start, R.raw.asr_stop)
    }
    val asrPermission = rememberPermissionState(PermissionRecordAudio)
    PermissionManager(permissionState = asrPermission)
    LaunchedEffect(asrState.status) {
        when (asrState.status) {
            ASRStatus.Listening -> {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                soundEffectPlayer.play(R.raw.asr_start)
            }

            ASRStatus.Stopping -> {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
                soundEffectPlayer.play(R.raw.asr_stop)
            }

            else -> {}
        }
    }
    LaunchedEffect(asrState.errorMessage) {
        asrState.errorMessage?.takeIf { it.isNotBlank() }?.let { message ->
            toaster.show(message = message, type = ToastType.Error)
        }
    }

    // 录音中熄屏会截断语音输入，放在工具栏 AnimatedVisibility 外保证始终生效
    if (loading || asrState.isRecording) {
        KeepScreenOn()
    }

    // 底部渐变遮罩：液态玻璃模式下用极轻羽化边，让滚动的聊天内容从胶囊下方透出并产生实时折射
    val scrimColor = MaterialTheme.colorScheme.background.takeIf { it.alpha > 0.5f }
        ?: MaterialTheme.colorScheme.surface
    val imeInsets = WindowInsets.ime
    Surface(
        color = Color.Transparent,
        modifier = Modifier.drawWithCache {
            val endAlpha = if (isGlassMode) 0.06f else 1f
            val brush = Brush.verticalGradient(
                colors = listOf(scrimColor.copy(alpha = 0f), scrimColor.copy(alpha = endAlpha)),
                startY = 0f,
                endY = (size.height - imeInsets.getBottom(this)).coerceAtLeast(1f),
            )
            onDrawBehind { drawRect(brush) }
        },
    ) {
        Column(
            modifier = modifier
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = if (isGlassMode) 12.dp else 8.dp)
                .padding(bottom = if (isGlassMode) 10.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MessageQueuePanel(
                state = messageQueue,
                onRemove = onRemoveQueuedMessage,
                onBeginEdit = onBeginEditQueuedMessage,
                onFinishEdit = onFinishEditQueuedMessage,
                onResume = onResumeMessageQueue,
            )
            // 当本聊天页存在真实 WebView（内嵌前端卡、HTML 内联预览、Mermaid、对话兼容模式）时，
            // 优先切到仅采样纯背景层的独立 LocalBackdropOnlyHazeState：继续保持真 GPU 液态玻璃壁纸折射且彻底绕开 WebView 零闪退；
            // 若无独立纯背景采样源，再平滑降级为静态 AGSL 液态玻璃，同时尊重用户显式关闭 enableBlurEffect。
            // 玻璃背景层通过 matchParentSize() 与输入编辑层物理隔离：切换玻璃/降级模式绝不重建 TextField 或破坏 IME/焦点。
            val webViewLive = hasFrontendCard || isCurrentScopeWebViewActive()
            val backdropOnlyHaze = LocalBackdropOnlyHazeState.current
            val effectiveInputHaze = when {
                staticInput -> null
                webViewLive -> backdropOnlyHaze
                else -> hazeState
            }
            val canLiveInputHaze = effectiveInputHaze != null
            val staticTranslucent = staticInput && LocalMaterialMode.current == DisplayMaterialMode.TRANSLUCENT
            val useGlassComposer = settings.displaySetting.enableBlurEffect &&
                settings.displaySetting.backgroundEffectType == BackgroundEffectType.GLASS
            val fallbackBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            val effectiveSurfaceColor = when {
                useGlassComposer -> Color.Transparent
                !canLiveInputHaze && !staticTranslucent -> containerColor
                !settings.displaySetting.enableBlurEffect -> containerColor
                settings.displaySetting.backgroundEffectType == BackgroundEffectType.BLUR ->
                    containerColor.copy(alpha = settings.displaySetting.inputEffectAlpha.coerceIn(0.1f, 1f))
                else -> Color.Transparent
            }
            val effectiveContentColor = if (effectiveSurfaceColor == Color.Transparent) {
                LocalContentColor.current
            } else {
                contentColorFor(effectiveSurfaceColor)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = false) { isTraversalGroup = true }
                    .pointerInput(Unit) {},
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .then(
                            when {
                                useGlassComposer -> Modifier.chatInputHaze(
                                    hazeState = effectiveInputHaze,
                                    displaySetting = settings.displaySetting,
                                    containerColor = containerColor,
                                    shape = containerShape,
                                    enableLiveHaze = canLiveInputHaze,
                                )
                                canLiveInputHaze -> Modifier
                                    .clip(containerShape)
                                    .chatInputHaze(
                                        hazeState = effectiveInputHaze,
                                        displaySetting = settings.displaySetting,
                                        containerColor = containerColor,
                                        shape = containerShape,
                                        enableLiveHaze = true,
                                    )
                                    .background(effectiveSurfaceColor, containerShape)
                                    .border(BorderStroke(1.dp, fallbackBorderColor), containerShape)
                                else -> Modifier
                                    .clip(containerShape)
                                    .background(effectiveSurfaceColor, containerShape)
                                    .border(BorderStroke(1.dp, fallbackBorderColor), containerShape)
                            }
                        ),
                )
                CompositionLocalProvider(LocalContentColor provides effectiveContentColor) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(containerShape)
                        .padding(
                            horizontal = if (isGlassMode) {
                                if (isCompactSingleLine) 8.dp else 12.dp
                            } else 8.dp,
                            vertical = if (isGlassMode) {
                                if (isCompactSingleLine) 0.dp else 6.dp
                            } else 4.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(if (isCompactSingleLine) 0.dp else 2.dp)
                ) {
                    if (voiceState.phase != VoicePhase.Off) {
                        VoiceModeRow(
                            state = voiceState,
                            onStop = onStopVoiceMode,
                            onRetry = { onStartVoiceMode?.invoke() },
                        )
                        androidx.compose.material3.HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                    if (state.messageContent.isNotEmpty()) {
                        MediaFileInputRow(state = state)
                    }

                    // 紧凑胶囊 ↔ 展开态按钮过渡：
                    // - 严禁动画 padding/圆角/水平几何以保护 IME 稳定链路；
                    // - 单一连续进度 compactVisibility (0f..1f) 驱动真实按钮与退场镜像，快速反向切换平滑衔接无闪跳；
                    // - 退场镜像放置于 matchParentSize() 容器中，通过 SideEffect 提交快照，并在退场边界一次性采样真实动画中间值；
                    // - 挂载条件包含 (prevCompactSingleLine || showCompactExitGhost)，消除首帧交接空窗。
                    var prevCompactSingleLine by remember { mutableStateOf(isCompactSingleLine) }
                    var showCompactExitGhost by remember { mutableStateOf(false) }
                    val compactVisibility = remember { Animatable(if (isCompactSingleLine) 1f else 0f) }

                    val currentEmpty = inputEmpty
                    val currentSendSpec = resolveSendButtonVisualSpec(
                        isGlass = isGlassMode,
                        loading = loading,
                        empty = currentEmpty,
                        themeIcons = settings.displaySetting.themeIcons,
                        colorScheme = MaterialTheme.colorScheme,
                    )
                    val moreDefaultTint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                    val liveSendVisualReader = remember { arrayOfNulls<() -> SendButtonVisualSpec>(1) }
                    val lastCompactGhostRef = remember { arrayOfNulls<CompactGhostSnapshot>(1) }
                    // 退场期间一次性冻结的实时动画中间值（非 State 引用，首帧 Draw/Layout 即可零重组读取，绝不逐帧重采样）
                    val frozenExitSendSpecRef = remember { arrayOfNulls<SendButtonVisualSpec>(1) }

                    if (isCompactSingleLine) {
                        val candidateSnapshot = CompactGhostSnapshot(
                            isGlass = isGlassMode,
                            showMore = !settings.displaySetting.hideMoreButton,
                            showModel = !settings.displaySetting.hideModelPicker,
                            modelId = modelListState.currentModel?.modelId,
                            sendSpec = currentSendSpec,
                            moreDefaultTint = moreDefaultTint,
                            themeIcons = settings.displaySetting.themeIcons,
                        )
                        SideEffect {
                            lastCompactGhostRef[0] = candidateSnapshot
                            frozenExitSendSpecRef[0] = null
                        }
                    }

                    LaunchedEffect(isCompactSingleLine) {
                        val wasCompact = prevCompactSingleLine
                        if (wasCompact && !isCompactSingleLine) {
                            // 若首帧绘制尚未触发采样，此处补一次边界冻结；先置 showCompactExitGhost 再置 prevCompactSingleLine
                            if (frozenExitSendSpecRef[0] == null) {
                                frozenExitSendSpecRef[0] = liveSendVisualReader[0]?.invoke()
                                    ?: lastCompactGhostRef[0]?.sendSpec
                            }
                            showCompactExitGhost = true
                            prevCompactSingleLine = false
                            try {
                                compactVisibility.animateTo(
                                    targetValue = 0f,
                                    animationSpec = tween(durationMillis = 90),
                                )
                            } finally {
                                showCompactExitGhost = false
                                frozenExitSendSpecRef[0] = null
                            }
                        } else if (!wasCompact && isCompactSingleLine) {
                            showCompactExitGhost = false
                            frozenExitSendSpecRef[0] = null
                            prevCompactSingleLine = true
                            compactVisibility.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(durationMillis = 120),
                            )
                        } else {
                            prevCompactSingleLine = isCompactSingleLine
                        }
                    }

                    val compactItemLayerModifier = Modifier.graphicsLayer {
                        val p = compactVisibility.value.coerceIn(0f, 1f)
                        alpha = p
                        val s = 0.88f + 0.12f * p
                        scaleX = s
                        scaleY = s
                    }

                    // Opus 5.5 Round 3：未聚焦时收成单行 52dp（VN 模式 44dp）紧凑胶囊：[+] 输入消息…… [✦] [↑]
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isCompactSingleLine) Modifier.heightIn(min = if (vnMode) 44.dp else 52.dp)
                                    else Modifier
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (isCompactSingleLine) 2.dp else 0.dp),
                        ) {
                            if (isCompactSingleLine && !settings.displaySetting.hideMoreButton) {
                                Box(modifier = compactItemLayerModifier) {
                                    ActionIconButton(onClick = onMoreClick) {
                                        val moreIcons = settings.displaySetting.themeIcons
                                        ThemedIcon(
                                            imageVector = HugeIcons.Add01,
                                            contentDescription = stringResource(R.string.more_options),
                                            imageUrl = moreIcons.extensionsImageUrl,
                                            tint = moreIcons.extensionsTint?.let { Color(it) }
                                                ?: moreDefaultTint,
                                            scale = moreIcons.extensionsScale,
                                            baseSize = 21.dp,
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                TextInputRow(
                                    state = state,
                                    assistant = assistant,
                                    completionProviders = completionProviders,
                                    onSendMessage = { sendMessage() },
                                    toaster = toaster,
                                    onUpdateAssistant = onUpdateAssistant,
                                    onSlashDuplicate = onSlashDuplicate,
                                    onSlashInsert = onSlashInsert,
                                    onSlashPersona = onSlashPersona,
                                    onSlashTrigger = onSlashTrigger,
                                    onSlashSysgen = onSlashSysgen,
                                    onSlashVar = onSlashVar,
                                    onSlashContinue = onSlashContinue,
                                    onSlashImpersonate = onSlashImpersonate,
                                    onSlashRerollPick = onSlashRerollPick,
                                    onSlashGen = onSlashGen,
                                    helpDialogVisible = showHelpDialog,
                                    onDismissHelpDialog = { showHelpDialog = false },
                                    onShowHelp = { showHelpDialog = true },
                                    compactSingleLine = isCompactSingleLine,
                                    onFocusStateChanged = { focused ->
                                        inputFocused = focused
                                        if (!focused && state.isEmpty() && !anyToolSheetOpen) {
                                            expandToolsOverride = false
                                        }
                                    },
                                )
                            }

                            if (isCompactSingleLine) {
                                // 保持与外层 Row 相同的 spacedBy(2.dp) 水平几何，且每个按钮各自原地缩放无横向漂移
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    if (!settings.displaySetting.hideModelPicker) {
                                        Box(modifier = compactItemLayerModifier) {
                                            ModelSelectorButton(
                                                forceShow = proxyMenu == "model",
                                                onForceShowHandled = onProxyMenuHandled,
                                                state = modelListState,
                                                onlyIcon = true,
                                                modifier = Modifier,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Box(modifier = compactItemLayerModifier) {
                                        SendButton(
                                            loading = loading,
                                            empty = currentEmpty,
                                            onClick = { sendMessage() },
                                            onLongClick = { sendMessageWithoutAnswer() },
                                            themeIcons = settings.displaySetting.themeIcons,
                                            onRegisterLiveVisualReader = { reader ->
                                                liveSendVisualReader[0] = reader
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        // 紧凑态 → 展开态 90ms 纯绘制层冻结镜像：matchParentSize() 不参与父级测量、禁用点击与语义、首帧零空窗且直取冻结中间值
                        val frozenGhost = lastCompactGhostRef[0]
                        if (!isCompactSingleLine && (prevCompactSingleLine || showCompactExitGhost) && frozenGhost != null) {
                            // 仅在退场边界首次读取时一次性采样真实动画中间值，后续整段 90ms 直接复用冻结结果，零重组、不逐帧重采样
                            val resolveFrozenSendSpec: () -> SendButtonVisualSpec = {
                                frozenExitSendSpecRef[0] ?: (
                                    liveSendVisualReader[0]?.invoke() ?: frozenGhost.sendSpec
                                ).also { frozenExitSendSpecRef[0] = it }
                            }
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .clearAndSetSemantics {},
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    if (frozenGhost.showMore) {
                                        Box(
                                            modifier = compactItemLayerModifier
                                                .size(if (frozenGhost.isGlass) 34.dp else 30.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            val moreIcons = frozenGhost.themeIcons
                                            ThemedIcon(
                                                imageVector = HugeIcons.Add01,
                                                contentDescription = null,
                                                imageUrl = moreIcons.extensionsImageUrl,
                                                tint = moreIcons.extensionsTint?.let { Color(it) }
                                                    ?: frozenGhost.moreDefaultTint,
                                                scale = moreIcons.extensionsScale,
                                                baseSize = 21.dp,
                                            )
                                        }
                                    } else {
                                        Spacer(modifier = Modifier.width(1.dp))
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        if (frozenGhost.showModel) {
                                            Box(
                                                modifier = compactItemLayerModifier.size(48.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                ModelSelectorOnlyIconContent(
                                                    modelId = frozenGhost.modelId,
                                                    themeIcons = frozenGhost.themeIcons,
                                                    contentDescription = null,
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Box(modifier = compactItemLayerModifier) {
                                            SendButtonStaticVisual(
                                                baseSpec = frozenGhost.sendSpec,
                                                frozenSpecProvider = resolveFrozenSendSpec,
                                                themeIcons = frozenGhost.themeIcons,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = !hideToolbar && !isCompactSingleLine,
                        enter = expandVertically(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f),
                        ) + fadeIn(animationSpec = tween(durationMillis = 150)),
                        exit = shrinkVertically(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f),
                        ) + fadeOut(animationSpec = tween(durationMillis = 100)),
                    ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(if (isGlassMode) 6.dp else 4.dp),
                            ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                // Model Picker
                                if (!settings.displaySetting.hideModelPicker) {
                                    ModelSelectorButton(
                                        forceShow = proxyMenu == "model",
                                        onForceShowHandled = onProxyMenuHandled,
                                        state = modelListState,
                                        onlyIcon = true,
                                        modifier = Modifier,
                                    )
                                }

                                // Search
                                val enableSearchMsg = stringResource(R.string.web_search_enabled)
                                val disableSearchMsg = stringResource(R.string.web_search_disabled)
                                if (!settings.displaySetting.hideSearchPicker) {
                                    SearchPickerButton(
                                        forceShow = proxyMenu == "search",
                                        onForceShowHandled = onProxyMenuHandled,
                                        onOpenStateChange = { open ->
                                            searchSheetOpen = open
                                            if (!open && !inputFocused && state.isEmpty()) {
                                                expandToolsOverride = false
                                            }
                                        },
                                        enableSearch = assistant.enableWebSearch,
                                        settings = settings,
                                        themeIcons = settings.displaySetting.themeIcons,
                                        onUpdateSearchMode = { mode ->
                                            onUpdateSearchMode(mode)
                                            val enabled = mode != SearchMode.OFF
                                            toaster.show(
                                                message = if (enabled) enableSearchMsg else disableSearchMsg,
                                                duration = 1.seconds,
                                                type = if (enabled) {
                                                    ToastType.Success
                                                } else {
                                                    ToastType.Normal
                                                }
                                            )
                                        },
                                        onUpdateSearchService = onUpdateSearchService,
                                        model = chatModel,
                                    )
                                }

                                // Reasoning
                                if (!settings.displaySetting.hideReasoningPicker &&
                                    chatModel?.abilities?.contains(ModelAbility.REASONING) == true
                                ) {
                                    ReasoningButton(
                                        forceShow = proxyMenu == "reasoning",
                                        onForceShowHandled = onProxyMenuHandled,
                                        onOpenStateChange = { open ->
                                            reasoningSheetOpen = open
                                            if (!open && !inputFocused && state.isEmpty()) {
                                                expandToolsOverride = false
                                            }
                                        },
                                        reasoningLevel = assistant.reasoningLevel,
                                        themeIcons = settings.displaySetting.themeIcons,
                                        onUpdateReasoningLevel = {
                                            onUpdateAssistant(assistant.copy(reasoningLevel = it))
                                        },
                                        onlyIcon = true,
                                    )
                                }

                                // Bracket insert button：放在深度思考右侧、加号左侧
                                val bracketSymbol = settings.displaySetting.bracketButtonSymbol
                                if (settings.displaySetting.enableBracketButton && bracketSymbol.isNotBlank()) {
                                    // 与深度思考按钮同构（ToggleSurface + 24dp 图标位）
                                    ToggleSurface(
                                        checked = false,
                                        onClick = { state.insertSymbol(bracketSymbol) },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier.size(24.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = HugeIcons.Asterisk,
                                                    contentDescription = stringResource(R.string.setting_display_page_bracket_button_title),
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                    }
                                }

                            }

                            if (!settings.displaySetting.hideMoreButton) {
                                ActionIconButton(
                                    onClick = onMoreClick
                                ) {
                                    // 主题可换「更多」图标（官方对应 #extensionsMenuButton）
                                    val moreIcons = settings.displaySetting.themeIcons
                                    ThemedIcon(
                                        imageVector = HugeIcons.Add01,
                                        contentDescription = stringResource(R.string.more_options),
                                        imageUrl = moreIcons.extensionsImageUrl,
                                        tint = moreIcons.extensionsTint?.let { Color(it) },
                                        scale = moreIcons.extensionsScale,
                                    )
                                }
                            }

                            if (!voiceState.isActive && (asrState.isAvailable || asrState.isRecording)) {
                                AsrButton(
                                    state = asrState,
                                    cancelPending = asr.isBatchDictation && asrState.status == ASRStatus.Stopping,
                                    onClick = {
                                        when (asrState.status) {
                                            ASRStatus.Listening -> asr.stop()
                                            ASRStatus.Idle, ASRStatus.Error -> {
                                                if (!asrPermission.allRequiredPermissionsGranted) {
                                                    asrPermission.requestPermissions()
                                                } else {
                                                    val originalText = state.textContent.text.toString()
                                                    val draftVersion = state.draftVersion
                                                    asr.start { transcript ->
                                                        if (draftVersion != state.draftVersion) return@start
                                                        // HTTP dictation returns once, possibly after more typing.
                                                        val asrBaseText = if (asr.isBatchDictation) {
                                                            state.textContent.text.toString()
                                                        } else originalText
                                                        val spacer =
                                                            if (asrBaseText.isBlank() || transcript.isBlank()) "" else " "
                                                        state.setMessageText(asrBaseText + spacer + transcript)
                                                    }
                                                }
                                            }

                                            ASRStatus.Stopping -> if (asr.isBatchDictation) asr.cancelDictation()
                                            ASRStatus.Connecting -> {}
                                        }
                                    }
                                )
                            }

                            AnimatedVisibility(
                                visible = !asrState.isRecording,
                                enter = fadeIn() + scaleIn(),
                                exit = fadeOut() + scaleOut(),
                            ) {
                                SendButton(
                                    loading = loading,
                                    empty = inputEmpty,
                                    onClick = { sendMessage() },
                                    onLongClick = { sendMessageWithoutAnswer() },
                                    themeIcons = settings.displaySetting.themeIcons,
                                )
                            }
                        }
                            }
                }
                }
            }

        }
    }

    ModelListSheet(
        state = modelListState,
        onSelect = onUpdateChatModel,
    )
}

private data class SendButtonVisualSpec(
    val isGlass: Boolean,
    val showStop: Boolean,
    val active: Boolean,
    val sizeDp: androidx.compose.ui.unit.Dp,
    val containerColor: Color,
    val contentColor: Color,
    val highlightAlpha: Float,
    val baseScale: Float,
)

private data class CompactGhostSnapshot(
    val isGlass: Boolean,
    val showMore: Boolean,
    val showModel: Boolean,
    val modelId: String?,
    val sendSpec: SendButtonVisualSpec,
    val moreDefaultTint: Color,
    val themeIcons: ThemeIconSet,
)

private fun resolveSendButtonVisualSpec(
    isGlass: Boolean,
    loading: Boolean,
    empty: Boolean,
    themeIcons: ThemeIconSet,
    colorScheme: androidx.compose.material3.ColorScheme,
): SendButtonVisualSpec {
    val showStop = loading && empty
    val active = showStop || !empty
    // Opus 5.5 Round 3：发送钮未激活时改为 #787880 α 0.16 底 + 白色箭头（告别半透浅蓝像出错态），激活时主色实心圆
    val containerColor = when {
        showStop -> if (isGlass) colorScheme.error else colorScheme.errorContainer
        isGlass && !active -> Color(0xFF787880).copy(alpha = 0.16f)
        isGlass -> colorScheme.primary
        empty -> colorScheme.surfaceContainerHigh
        else -> colorScheme.primary
    }
    val baseContentColor = when {
        showStop -> if (isGlass) colorScheme.onError else colorScheme.onErrorContainer
        isGlass && !active -> colorScheme.onSurface.copy(alpha = 0.45f)
        isGlass -> colorScheme.onPrimary
        empty -> colorScheme.onSurface.copy(alpha = 0.38f)
        else -> colorScheme.onPrimary
    }
    val contentColor = (if (showStop) themeIcons.stopTint else themeIcons.sendTint)
        ?.let { Color(it) } ?: baseContentColor
    return SendButtonVisualSpec(
        isGlass = isGlass,
        showStop = showStop,
        active = active,
        sizeDp = if (isGlass) 32.dp else 30.dp,
        containerColor = containerColor,
        contentColor = contentColor,
        highlightAlpha = if (isGlass && active) 1f else 0f,
        baseScale = if (!isGlass || active) 1f else 0.96f,
    )
}

/**
 * 纯视觉静态发送钮镜像（与真实 [SendButton] 共享 [SendButtonVisualSpec]，不含点击、语义与 testTag）。
 * 动态视觉属性（containerColor / contentColor / highlightAlpha / baseScale）全部延迟至 Draw / graphicsLayer 阶段
 * 通过 [frozenSpecProvider] 读取边界冻结快照，确保首帧绘制不依赖二次重组即可获得准确中间值。
 */
@Composable
private fun SendButtonStaticVisual(
    baseSpec: SendButtonVisualSpec,
    frozenSpecProvider: () -> SendButtonVisualSpec,
    themeIcons: ThemeIconSet,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(baseSpec.sizeDp)
            .graphicsLayer {
                val s = frozenSpecProvider().baseScale
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .drawWithCache {
                val highlightBrush = if (baseSpec.isGlass) {
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.28f),
                        0.45f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.12f),
                    )
                } else {
                    null
                }
                onDrawBehind {
                    val live = frozenSpecProvider()
                    drawCircle(color = live.containerColor)
                    if (highlightBrush != null && live.highlightAlpha > 0.001f) {
                        drawCircle(brush = highlightBrush, alpha = live.highlightAlpha)
                    }
                }
            },
    ) {
        ThemedIcon(
            imageVector = if (baseSpec.showStop) HugeIcons.Cancel01 else HugeIcons.ArrowUp02,
            contentDescription = null,
            imageUrl = if (baseSpec.showStop) themeIcons.stopImageUrl else themeIcons.sendImageUrl,
            scale = if (baseSpec.showStop) themeIcons.stopScale else themeIcons.sendScale,
            baseSize = 18.dp,
            tintProvider = { frozenSpecProvider().contentColor },
        )
    }
}

@Composable
private fun SendButton(
    loading: Boolean,
    empty: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    themeIcons: ThemeIconSet = ThemeIconSet(),
    onRegisterLiveVisualReader: ((() -> SendButtonVisualSpec) -> Unit)? = null,
) {
    val isGlass = LocalMaterialMode.current.isGlass
    val spec = resolveSendButtonVisualSpec(
        isGlass = isGlass,
        loading = loading,
        empty = empty,
        themeIcons = themeIcons,
        colorScheme = MaterialTheme.colorScheme,
    )
    val showStop = spec.showStop
    val active = spec.active
    val actionDescription = stringResource(if (showStop) R.string.stop else R.string.send)

    val containerColorState = animateColorAsState(
        targetValue = spec.containerColor,
        animationSpec = tween(durationMillis = 150),
        label = "SendButtonContainerColor",
    )
    val contentColorState = animateColorAsState(
        targetValue = spec.contentColor,
        animationSpec = tween(durationMillis = 130),
        label = "SendButtonContentColor",
    )
    val highlightAlphaState = animateFloatAsState(
        targetValue = spec.highlightAlpha,
        animationSpec = tween(durationMillis = 150),
        label = "SendButtonHighlightAlpha",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val activeScaleState = animateFloatAsState(
        targetValue = spec.baseScale,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "SendButtonActiveScale",
    )
    if (onRegisterLiveVisualReader != null) {
        SideEffect {
            // 仅注册延迟采样闭包，绝不在组合阶段读取动画 State.value
            onRegisterLiveVisualReader {
                spec.copy(
                    containerColor = containerColorState.value,
                    contentColor = contentColorState.value,
                    highlightAlpha = highlightAlphaState.value,
                    baseScale = activeScaleState.value,
                )
            }
        }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(spec.sizeDp)
            .testTag("chat_send_button")
            .semantics {
                contentDescription = actionDescription
            }
            .graphicsLayer {
                val s = activeScaleState.value
                scaleX = s
                scaleY = s
            }
            .then(if (isGlass) Modifier.liquidGlassPressScale(interactionSource, pressedScale = 1.08f) else Modifier)
            .clip(CircleShape)
            .drawWithCache {
                val highlightBrush = if (isGlass) {
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.28f),
                        0.45f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.12f),
                    )
                } else {
                    null
                }
                onDrawBehind {
                    drawCircle(color = containerColorState.value)
                    if (highlightBrush != null) {
                        val hlAlpha = highlightAlphaState.value
                        if (hlAlpha > 0.001f) {
                            drawCircle(brush = highlightBrush, alpha = hlAlpha)
                        }
                    }
                }
            }
            .combinedClickable(
                enabled = active,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
    ) {
        // 仅对图标做轻量缩放淡入淡出，显式禁用默认 SizeTransform；前景色通过 tintProvider 延迟至 Draw 阶段读取
        AnimatedContent(
            targetState = showStop,
            transitionSpec = {
                (
                    (fadeIn(tween(durationMillis = 130)) + scaleIn(
                        initialScale = 0.84f,
                        animationSpec = tween(durationMillis = 150),
                    )) togetherWith (fadeOut(tween(durationMillis = 80)) + scaleOut(
                        targetScale = 0.84f,
                        animationSpec = tween(durationMillis = 80),
                    ))
                ).using(null)
            },
            contentAlignment = Alignment.Center,
            label = "SendButtonIcon",
        ) { stopping ->
            val themedUrl = if (stopping) themeIcons.stopImageUrl else themeIcons.sendImageUrl
            ThemedIcon(
                imageVector = if (stopping) HugeIcons.Cancel01 else HugeIcons.ArrowUp02,
                contentDescription = null,
                tintProvider = { contentColorState.value },
                imageUrl = themedUrl,
                scale = if (stopping) themeIcons.stopScale else themeIcons.sendScale,
                baseSize = 18.dp,
            )
        }
    }
}

@Composable
private fun ActionIconButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val isGlass = LocalMaterialMode.current.isGlass
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(if (isGlass) 34.dp else 30.dp)
            .then(
                if (isGlass) {
                    // 遵循 iOS 26 HIG：不在液态玻璃输入框内堆叠厚重实心圆盘，保留轻盈弹簧交互
                    Modifier.liquidGlassPressScale(interactionSource, pressedScale = 1.08f)
                } else Modifier
            ),
        interactionSource = interactionSource,
        shape = CircleShape,
        tonalElevation = 0.dp,
        color = Color.Transparent,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

@Composable
private fun TextInputRow(
    state: ChatInputState,
    assistant: Assistant,
    completionProviders: List<ChatCompletionProvider>,
    onSendMessage: () -> Unit,
    toaster: me.rerere.ui.toast.ToasterState,
    onUpdateAssistant: (Assistant) -> Unit,
    onSlashDuplicate: (() -> Unit)?,
    onSlashInsert: ((MessageRole, String, String?, Int?) -> Unit)?,
    onSlashPersona: ((String, String) -> Unit)?,
    onSlashTrigger: (() -> Unit)?,
    onSlashSysgen: ((String, String?, Int?, Boolean) -> Unit)?,
    onSlashVar: ((SlashVarOp, String, String) -> String?)?,
    onSlashContinue: ((String) -> Unit)? = null,
    onSlashImpersonate: ((String) -> Unit)? = null,
    onSlashRerollPick: ((String) -> Unit)? = null,
    onSlashGen: ((ChatService.GenArgs, (String) -> Unit) -> Unit)? = null,
    helpDialogVisible: Boolean,
    onDismissHelpDialog: () -> Unit,
    onShowHelp: () -> Unit,
    compactSingleLine: Boolean = false,
    onFocusStateChanged: (Boolean) -> Unit = {},
) {
    val settings = LocalSettings.current
    val filesManager: FilesManager = koinInject()
    val skillManager: SkillManager = koinInject()
    val quickMessages = remember(settings.quickMessages, assistant.quickMessageIds) {
        settings.getQuickMessagesOfAssistant(assistant)
    }
    // 斜杠命令
    val slashContext = LocalContext.current
    val slashCommands = remember(assistant.enabledSkills) {
        val allSkills = skillManager.listSkills()
        val enabledSkills = allSkills.filter { it.name in assistant.enabledSkills }
        collectSlashCommands(enabledSkills, slashContext)
    }
    var showSlashPopup by remember { mutableStateOf(false) }
    var slashFilter by remember { mutableStateOf("") }
    var slashArgs by remember { mutableStateOf("") }

    // 监听文本变化，检测斜杠命令
    val slashText by remember(state) {
        derivedStateOf {
            state.textContent.text.takeIf { it.length <= 30 && it.startsWith('/') }?.toString()
        }
    }
    LaunchedEffect(slashText, slashCommands) {
        val command = slashText
        if (command != null) {
            val parts = command.split(" ", limit = 2)
            val cmdName = parts[0].removePrefix("/").lowercase()
            slashArgs = parts.getOrElse(1) { "" }
            if (slashCommands.any { it.name.lowercase().startsWith(cmdName) }) {
                slashFilter = cmdName
                showSlashPopup = true
            } else {
                showSlashPopup = false
            }
        } else {
            showSlashPopup = false
        }
    }

    var isEditingReasoning by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (state.isEditing()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = stringResource(R.string.editing))
                    Spacer(Modifier.weight(1f))
                    if (state.editingReasoning != null) {
                        TextButton(onClick = { isEditingReasoning = true }) {
                            Text(stringResource(R.string.chat_input_edit_reasoning))
                        }
                    }
                    Icon(
                        imageVector = HugeIcons.Cancel01,
                        contentDescription = stringResource(R.string.cancel_edit),
                        modifier = Modifier.clickable { state.clearInput() }
                    )
                }
            }
        }

        var isFocused by remember { mutableStateOf(false) }
        var isFullScreen by remember { mutableStateOf(false) }
        var completionList by remember(state) { mutableStateOf<ChatCompletionList?>(null) }
        val receiveContentListener = remember(
            settings.displaySetting.pasteLongTextAsFile, settings.displaySetting.pasteLongTextThreshold
        ) {
            ReceiveContentListener { transferableContent ->
                when {
                    transferableContent.hasMediaType(MediaType.Image) -> {
                        transferableContent.consume { item ->
                            val uri = item.uri
                            if (uri != null) {
                                state.addImages(
                                    filesManager.createChatFilesByContents(
                                        listOf(uri)
                                    )
                                )
                            }
                            uri != null
                        }
                    }

                    settings.displaySetting.pasteLongTextAsFile && transferableContent.hasMediaType(MediaType.Text) -> {
                        transferableContent.consume { item ->
                            val text = item.text?.toString()
                            if (text != null && text.length > settings.displaySetting.pasteLongTextThreshold) {
                                val document = filesManager.createChatTextFile(text)
                                state.addFiles(listOf(document))
                                true
                            } else {
                                false
                            }
                        }
                    }

                    else -> transferableContent
                }
            }
        }

        LaunchedEffect(state, completionProviders, isFocused) {
            if (!isFocused || completionProviders.isEmpty()) {
                completionList = null
                return@LaunchedEffect
            }

            snapshotFlow {
                inputCompletionWindow(state.textContent.text, state.textContent.selection)
            }.collectLatest { window ->
                completionList = null
                if (window == null) return@collectLatest
                delay(120)
                val lists = completionProviders.mapNotNull { provider ->
                    try {
                        provider.complete(window.context)
                            ?.takeIf { it.items.isNotEmpty() }
                            ?.let { window.toDocumentList(it) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
                val primary = lists.firstOrNull()
                completionList = primary?.let { list ->
                    val mergedItems = lists
                        .filter { it.replacementRange == list.replacementRange }
                        .flatMap { it.items }
                        .distinctBy { it.label to it.insertText }
                        .sortedWith(
                            compareByDescending<ChatCompletionItem> { it.sortScore }
                                .thenBy { it.label.length }
                                .thenBy { it.label.lowercase() }
                        )
                        .take(8)
                    list.copy(items = mergedItems)
                }
            }
        }

        completionList?.takeIf { it.items.isNotEmpty() }?.let { list ->
            CompletionPopup(
                completionList = list,
                onItemClick = { item ->
                    state.applyCompletion(list.replacementRange, item)
                    completionList = null
                },
            )
        }

        // /help 命令列表：复用斜杠弹窗同款卡片样式，列出全部命令 + 完整描述
        if (!state.isEditing() && helpDialogVisible) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
                Column(
                    modifier = Modifier
                        .padding(4.dp)
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.slash_help_title),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismissHelpDialog) {
                            Text(stringResource(R.string.slash_help_close))
                        }
                    }
                    Text(
                        text = stringResource(R.string.slash_help_tip),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                    )
                    val groupedCommands = slashCommands.groupBy { cmd ->
                        when (cmd.builtinKind) {
                            BuiltinSlashKind.VAR -> stringResource(R.string.slash_category_variables)
                            BuiltinSlashKind.UPDATE_CHAR,
                            BuiltinSlashKind.DUPLICATE,
                            BuiltinSlashKind.RENAME -> stringResource(R.string.slash_category_character)
                            BuiltinSlashKind.HELP -> stringResource(R.string.slash_category_other)
                            null -> stringResource(R.string.slash_category_skills)
                            else -> stringResource(R.string.slash_category_message)
                        }
                    }
                    var expandedCmd by remember { mutableStateOf<String?>(null) }
                    val categoryOrder = listOf(stringResource(R.string.slash_category_message), stringResource(R.string.slash_category_character), stringResource(R.string.slash_category_variables), stringResource(R.string.slash_category_skills), stringResource(R.string.slash_category_other))
                    categoryOrder.forEach { category ->
                        val cmds = groupedCommands[category] ?: return@forEach
                        Text(
                            text = category,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                        cmds.forEachIndexed { index, cmd ->
                            SlashCommandItem(
                                cmd = cmd,
                                fullDescription = true,
                                expanded = expandedCmd == cmd.name,
                                onToggleExpand = if (cmd.params.isNotEmpty() || cmd.examples.isNotEmpty()) {
                                    { expandedCmd = if (expandedCmd == cmd.name) null else cmd.name }
                                } else {
                                    null
                                },
                                onClick = {
                                    if (cmd.builtinKind != null) {
                                        if (cmd.argumentHint.isBlank()) {
                                            // 无参数命令：点击直接执行
                                            handleBuiltinSlash(
                                                cmd = cmd,
                                                args = "",
                                                state = state,
                                                toaster = toaster,
                                                settings = settings,
                                                assistant = assistant,
                                                onUpdateAssistant = onUpdateAssistant,
                                                onSlashDuplicate = onSlashDuplicate,
                                                onSlashInsert = onSlashInsert,
                                                onSlashPersona = onSlashPersona,
                                                onSlashTrigger = onSlashTrigger,
                                                onSlashSysgen = onSlashSysgen,
                                                                        onSlashVar = onSlashVar,
                                                onShowHelp = onShowHelp,
                                                onSlashContinue = onSlashContinue,
                                                onSlashImpersonate = onSlashImpersonate,
                                                onSlashRerollPick = onSlashRerollPick,
                                                onSlashGen = onSlashGen,
                                                context = slashContext,
                                            )
                                        } else {
                                            // 需要参数的命令：填入输入框，补参数后发送
                                            state.setMessageText("/${cmd.name} ")
                                        }
                                    } else {
                                        // 技能命令：展开内容填入输入框
                                        var text = cmd.content
                                            .replace("\$ARGUMENTS", "")
                                            .replace("\$ARGS", "")
                                        for (i in 0..9) {
                                            text = text.replace("\$ARGS.$i", "")
                                        }
                                        state.setMessageText(text)
                                    }
                                    onDismissHelpDialog()
                                },
                            )
                            if (index < cmds.size - 1) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                    thickness = 0.5.dp,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 斜杠命令弹窗
        if (!state.isEditing() && showSlashPopup && slashCommands.isNotEmpty()) {
            val filtered = slashCommands.filter {
                it.name.contains(slashFilter, ignoreCase = true)
            }
            if (filtered.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                ) {
                    Column(
                        modifier = Modifier
                            .padding(4.dp)
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        filtered.forEachIndexed { index, cmd ->
                            SlashCommandItem(
                                cmd = cmd,
                                onClick = {
                                    if (cmd.builtinKind != null) {
                                        if (cmd.argumentHint.isBlank()) {
                                            // 无参数命令（argumentHint 为空）：点击直接执行（如 /trigger
                                            handleBuiltinSlash(
                                                cmd = cmd,
                                                args = slashArgs,
                                                state = state,
                                                toaster = toaster,
                                                settings = settings,
                                                assistant = assistant,
                                                onUpdateAssistant = onUpdateAssistant,
                                                onSlashDuplicate = onSlashDuplicate,
                                                onSlashInsert = onSlashInsert,
                                                onSlashPersona = onSlashPersona,
                                                onSlashTrigger = onSlashTrigger,
                                                onSlashSysgen = onSlashSysgen,
                                                                        onSlashVar = onSlashVar,
                                                onShowHelp = onShowHelp,
                                                onSlashContinue = onSlashContinue,
                                                onSlashImpersonate = onSlashImpersonate,
                                                onSlashRerollPick = onSlashRerollPick,
                                                onSlashGen = onSlashGen,
                                                context = slashContext,
                                            )
                                        } else {
                                            // 需要参数的命令：填入输入框，补参数后按发送执行（官方 AutoComplete 
                                            state.setMessageText("/${cmd.name} ${slashArgs}".trimEnd())
                                        }
                                    } else {
                                        val argsList = slashArgs.split(" ", limit = 10)
                                        var text = cmd.content
                                            .replace("\$ARGUMENTS", slashArgs)
                                            .replace("\$ARGS", slashArgs)
                                        // $ARGS.0, $ARGS.1 ... 按位置替换
                                        for (i in 0..9) {
                                            val value = argsList.getOrElse(i) { "" }
                                            text = text.replace("\$ARGS.$i", value)
                                        }
                                        state.setMessageText(text)
                                    }
                                    showSlashPopup = false
                                },
                            )
                            if (index < filtered.size - 1) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                    thickness = 0.5.dp,
                                )
                            }
                        }
                    }
                }
            }
        }

        val isGlassInput = LocalMaterialMode.current.isGlass
        val darkInput = me.rerere.rikkahub.ui.theme.LocalDarkMode.current
        val focusRequester = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(state, state.editingMessage) {
            if (state.isEditing()) {
                focusRequester.requestFocus()
                keyboard?.show()
            }
        }
        TextField(
            state = state.textContent,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("chat_input")
                .focusRequester(focusRequester)
                .contentReceiver(receiveContentListener)
                .onFocusChanged {
                    isFocused = it.isFocused
                    onFocusStateChanged(it.isFocused)
                },
            shape = MaterialTheme.shapes.largeIncreased,
            contentPadding = if (compactSingleLine) {
                androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 10.dp)
            } else {
                TextFieldDefaults.contentPaddingWithoutLabel()
            },
            placeholder = {
                Text(
                    text = stringResource(R.string.chat_input_placeholder),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (isGlassInput) {
                        if (darkInput) Color(0xFFEBEBF5).copy(alpha = 0.58f)
                        else Color(0xFF2C2C2E).copy(alpha = 0.58f)
                    } else {
                        Color.Unspecified
                    },
                )
            },
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 5),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = if (settings.displaySetting.sendOnEnter) ImeAction.Send else ImeAction.Default
            ),
            onKeyboardAction = {
                if (settings.displaySetting.sendOnEnter && !state.isEmpty()) {
                    onSendMessage()
                }
            },
            colors = TextFieldDefaults.colors().copy(
                unfocusedIndicatorColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
            ),
            trailingIcon = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (isFocused) {
                        IconButton(
                            onClick = {
                                isFullScreen = !isFullScreen
                            }) {
                            Icon(HugeIcons.Fullscreen, null)
                        }
                    }
                }
            },
            leadingIcon = if (quickMessages.isNotEmpty()) {
                {
                    QuickMessageButton(quickMessages = quickMessages, state = state)
                }
            } else null,
        )
        if (isFullScreen) {
            FullScreenEditor(
                textState = state.textContent,
                placeholder = stringResource(R.string.chat_input_placeholder),
            ) {
                isFullScreen = false
            }
        }
        val reasoningState = state.editingReasoning
        if (isEditingReasoning && reasoningState != null) {
            FullScreenEditor(textState = reasoningState, placeholder = stringResource(R.string.chat_input_reasoning_placeholder)) {
                isEditingReasoning = false
            }
        }
    }
}

@Composable
private fun CompletionPopup(
    completionList: ChatCompletionList,
    onItemClick: (ChatCompletionItem) -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 280.dp),
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            items(
                items = completionList.items,
                key = { item -> "${item.label}:${item.insertText}" },
            ) { item ->
                Surface(
                    onClick = { onItemClick(item) },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color.Transparent,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item.icon?.let { icon ->
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            item.detail?.let { detail ->
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun ChatInputState.applyCompletion(
    replacementRange: TextRange,
    item: ChatCompletionItem,
) {
    val textLength = textContent.text.length
    val start = replacementRange.min.coerceIn(0, textLength)
    val end = replacementRange.max.coerceIn(start, textLength)
    textContent.edit {
        replace(start, end, item.insertText)
        selection = TextRange(start + item.insertText.length)
    }
}

// 斜杠命令行（斜杠建议弹窗与 /help 列表共用）
@Composable
private fun SlashCommandItem(
    cmd: SlashCommand,
    onClick: () -> Unit,
    fullDescription: Boolean = false,
    expanded: Boolean = false,
    onToggleExpand: (() -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        color = Color.Transparent,
    ) {
        Column(modifier = Modifier.padding(12.dp, 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "/${cmd.name}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (cmd.argumentHint.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = cmd.argumentHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = cmd.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (fullDescription) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (cmd.disableModelInvocation) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f),
                    ) {
                        Text(
                            text = stringResource(R.string.slash_ui_script_badge),
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
                if (onToggleExpand != null && (cmd.params.isNotEmpty() || cmd.examples.isNotEmpty())) {
                    Spacer(Modifier.width(6.dp))
                    IconButton(
                        onClick = onToggleExpand,
                        modifier = Modifier.size(24.dp),
                    ) {
                        Icon(
                            imageVector = if (expanded) Lucide.ChevronUp else Lucide.ChevronDown,
                            contentDescription = if (expanded) stringResource(R.string.slash_ui_collapse) else stringResource(R.string.slash_ui_expand),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            if (expanded) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        if (cmd.params.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.slash_help_params),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                            cmd.params.forEach { param ->
                                Column(modifier = Modifier.padding(bottom = 5.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                                        ) {
                                            Text(
                                                text = stringResource(param.nameRes),
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            )
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(param.descRes),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.slash_help_example_prefix) + stringResource(param.exampleRes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                        modifier = Modifier.padding(start = 2.dp, top = 2.dp),
                                    )
                                }
                            }
                        }
                        if (cmd.examples.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.slash_help_examples),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                            )
                            cmd.examples.forEach { example ->
                                Column(modifier = Modifier.padding(bottom = 5.dp)) {
                                    Text(
                                        text = stringResource(example.commandRes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = stringResource(example.descRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 2.dp, top = 1.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// 执行内置斜杠命令（官方常用命令的实用子集）
private fun handleBuiltinSlash(
    cmd: SlashCommand,
    args: String,
    state: ChatInputState,
    toaster: me.rerere.ui.toast.ToasterState,
    settings: Settings,
    assistant: Assistant,
    onUpdateAssistant: (Assistant) -> Unit,
    onSlashDuplicate: (() -> Unit)?,
    onSlashInsert: ((MessageRole, String, String?, Int?) -> Unit)?,
    onSlashPersona: ((String, String) -> Unit)?,
    onSlashTrigger: (() -> Unit)?,
    onSlashSysgen: ((String, String?, Int?, Boolean) -> Unit)?,
    onSlashVar: ((SlashVarOp, String, String) -> String?)?,
    onShowHelp: () -> Unit = {},
    onSlashContinue: ((String) -> Unit)? = null,
    onSlashImpersonate: ((String) -> Unit)? = null,
    onSlashRerollPick: ((String) -> Unit)? = null,
    onSlashGen: ((ChatService.GenArgs, (String) -> Unit) -> Unit)? = null,
    context: android.content.Context,
) {
    when (cmd.builtinKind) {
        BuiltinSlashKind.HELP -> {
            // 在 UI 里列出全部可用命令，不再弹 toast
            onShowHelp()
        }

        BuiltinSlashKind.CONTINUE -> {
            if (onSlashContinue == null) {
                toaster.show(context.getString(R.string.slash_toast_not_supported))
            } else {
                onSlashContinue(args.trim())
                state.clearInput()
            }
        }

        BuiltinSlashKind.IMPERSONATE -> {
            if (state.isEditing() || onSlashImpersonate == null) {
                toaster.show(context.getString(R.string.slash_toast_not_supported))
            } else {
                // 官方：生成前清空输入框（防递归），结果流式写入输入框
                state.clearInput()
                onSlashImpersonate(args.trim())
            }
        }

        BuiltinSlashKind.REROLL_PICK -> {
            if (onSlashRerollPick == null) {
                toaster.show(context.getString(R.string.slash_toast_not_supported))
            } else {
                onSlashRerollPick(args.trim())
                state.clearInput()
            }
        }

        BuiltinSlashKind.GEN -> {
            val parsed = parseGenArgs(args)
            if (parsed.prompt.isBlank()) {
                toaster.show(context.getString(R.string.slash_toast_gen_usage))
            } else if (state.isEditing() || onSlashGen == null) {
                toaster.show(context.getString(R.string.slash_toast_not_supported))
            } else {
                // 官方 /gen 结果走管道（常配 /setinput 写输入框）；本地无管道
                val full = state.textContent.text.toString().trimEnd()
                val keep = if (full.startsWith("/")) "" else full
                state.clearInput()
                onSlashGen(parsed) { draft ->
                    val merged = if (parsed.trim || keep.isBlank()) draft else "$keep\n\n$draft"
                    state.setMessageText(merged)
                    toaster.show(if (parsed.trim) context.getString(R.string.slash_toast_gen_done_replace) else context.getString(R.string.slash_toast_gen_done_append))
                }
            }
        }

        BuiltinSlashKind.SYS -> {
            val parsed = parseInsertArgs(args)
            // 官方 NARRATOR_NAME_DEFAULT = "System"（/sys
            val name = parsed.name ?: "System"
            if (parsed.text.isBlank()) {
                toaster.show(context.getString(R.string.slash_toast_sys_usage))
            } else if (onSlashInsert == null) {
                toaster.show(context.getString(R.string.slash_toast_not_supported))
            } else {
                onSlashInsert(MessageRole.SYSTEM, parsed.text, name, parsed.at)
                state.clearInput()
            }
        }

        BuiltinSlashKind.SENDAS -> {
            val parsed = parseInsertArgs(args)
            // 官方行为：不带 name= 时默认使用当前角色卡名字（name2）
            val charName = assistant.tavernData?.name?.takeIf { it.isNotBlank() } ?: assistant.name
            val name = parsed.name ?: charName.ifBlank { null }
            if (parsed.text.isBlank()) {
                toaster.show(context.getString(R.string.slash_toast_sendas_usage))
            } else if (onSlashInsert == null) {
                toaster.show(context.getString(R.string.slash_toast_not_supported))
            } else {
                onSlashInsert(MessageRole.ASSISTANT, parsed.text, name, parsed.at)
                state.setMessageText("")
            }
        }

        BuiltinSlashKind.SEND -> {
            val parsed = parseInsertArgs(args)
            if (parsed.text.isBlank()) {
                toaster.show(context.getString(R.string.slash_toast_send_usage))
            } else if (onSlashInsert == null) {
                toaster.show(context.getString(R.string.slash_toast_not_supported))
            } else {
                // 官方 /send 默认 name1（当前人设名/用户名）
                val personaName = settings.resolveEffectivePersona(assistant.id)?.name?.takeIf { it.isNotBlank() }
                val defaultName = personaName
                    ?: settings.displaySetting.userNickname.ifBlank { null }
                onSlashInsert(MessageRole.USER, parsed.text, parsed.name ?: defaultName, parsed.at)
                state.setMessageText("")
            }
        }

        BuiltinSlashKind.PERSONA -> {
            val mode = Regex("mode=(\\S+)", RegexOption.IGNORE_CASE)
                .find(args)?.groupValues?.get(1)?.lowercase() ?: "all"
            if (mode !in listOf("lookup", "temp", "all")) {
                toaster.show(context.getString(R.string.slash_toast_persona_mode))
            } else if (onSlashPersona != null) {
                val name = args.replace(Regex("mode=(\"[^\"]*\"|\\S+)", RegexOption.IGNORE_CASE), "").trim()
                onSlashPersona(name, mode)
                state.setMessageText("")
            } else {
                toaster.show(context.getString(R.string.slash_toast_not_supported))
            }
        }

        BuiltinSlashKind.TRIGGER -> {
            if (onSlashTrigger != null) {
                onSlashTrigger()
                state.setMessageText("")
            } else {
                toaster.show(context.getString(R.string.slash_toast_not_supported))
            }
        }

        BuiltinSlashKind.SYSGEN -> {
            val parsed = parseInsertArgs(args, allowTrim = true)
            // 官方 NARRATOR_NAME_DEFAULT = "System"（/sys
            val name = parsed.name ?: "System"
            if (parsed.text.isBlank()) {
                toaster.show(context.getString(R.string.slash_toast_sysgen_usage))
            } else if (onSlashSysgen == null) {
                toaster.show(context.getString(R.string.slash_toast_not_supported))
            } else {
                onSlashSysgen(parsed.text, name, parsed.at, parsed.trim)
                state.clearInput()
            }
        }

        BuiltinSlashKind.VAR -> {
            val op = when (cmd.name) {
                "setvar" -> SlashVarOp.SET
                "getvar" -> SlashVarOp.GET
                "addvar" -> SlashVarOp.ADD
                "incvar" -> SlashVarOp.INC
                "decvar" -> SlashVarOp.DEC
                "flushvar" -> SlashVarOp.FLUSH
                "listvar" -> SlashVarOp.LIST
                else -> null
            } ?: return

            if (op == SlashVarOp.LIST) {
                val result = onSlashVar?.invoke(op, "", "")
                if (result == null) {
                    toaster.show(context.getString(R.string.slash_toast_not_supported))
                } else {
                    toaster.show(result)
                }
                state.clearInput()
                return
            }

            val trimmed = args.trim()
            // 官方：key= 命名参数可出现在任意位置、支持引号；剩余内容作为值
            val keyMatch = Regex("(^|\\s)key=(\"[^\"]*\"|\\S+)", RegexOption.IGNORE_CASE).find(trimmed)
            val key: String
            val value: String
            if (keyMatch != null) {
                var kv = keyMatch.groupValues[2]
                if (kv.startsWith("\"") && kv.endsWith("\"")) {
                    kv = kv.substring(1, kv.length - 1)
                }
                key = kv
                value = trimmed.removeRange(keyMatch.range.first, keyMatch.range.last + 1).trim()
            } else {
                key = trimmed.substringBefore(" ").trim()
                value = trimmed.substringAfter(" ", "").trim()
            }
            val needsValue = op == SlashVarOp.SET || op == SlashVarOp.ADD
            if (key.isBlank() || (needsValue && value.isBlank())) {
                toaster.show(
                    if (needsValue) context.getString(R.string.slash_toast_var_usage_value, cmd.name) else context.getString(R.string.slash_toast_var_usage, cmd.name)
                )
                return
            }

            val result = onSlashVar?.invoke(op, key, value)
            if (result == null) {
                toaster.show(context.getString(R.string.slash_toast_not_supported))
            } else {
                toaster.show(result)
            }
            state.clearInput()
        }

        BuiltinSlashKind.RENAME -> {
            val newName = args.trim()
            if (newName.isBlank()) {
                toaster.show(context.getString(R.string.slash_toast_rename_usage))
            } else {
                onUpdateAssistant(
                    assistant.copy(
                        name = newName,
                        tavernData = assistant.tavernData?.copy(name = newName),
                    )
                )
                toaster.show(context.getString(R.string.slash_toast_renamed, newName))
            }
        }

        BuiltinSlashKind.UPDATE_CHAR -> {
            // 官方 char-update：多个 字段=值 同时更新
            val updates = mutableListOf<Pair<String, String>>()
            var rest = args
            while (true) {
                val m = Regex("(^|\\s)([A-Za-z_][A-Za-z0-9_]*)=(\"[^\"]*\"|\\S+)").find(rest) ?: break
                var value = m.groupValues[3]
                if (value.startsWith("\"") && value.endsWith("\"")) {
                    value = value.substring(1, value.length - 1)
                }
                updates += m.groupValues[2].lowercase() to value
                rest = rest.removeRange(m.range.first, m.range.last + 1).trim()
            }
            if (updates.isEmpty()) {
                toaster.show(context.getString(R.string.slash_toast_char_update_usage))
                return
            }
            var currentTav = assistant.tavernData ?: run {
                toaster.show(context.getString(R.string.slash_toast_no_char_card))
                return
            }
            var nameChanged = false
            val applied = mutableListOf<String>()
            var unknown: String? = null
            for ((field, value) in updates) {
                when (field) {
                    "name" -> { currentTav = currentTav.copy(name = value); nameChanged = true; applied += context.getString(R.string.slash_field_name) }
                    "description" -> { currentTav = currentTav.copy(description = value); applied += context.getString(R.string.slash_field_description) }
                    "personality" -> { currentTav = currentTav.copy(personality = value); applied += context.getString(R.string.slash_field_personality) }
                    "scenario" -> { currentTav = currentTav.copy(scenario = value); applied += context.getString(R.string.slash_field_scenario) }
                    "systemprompt", "system_prompt" -> { currentTav = currentTav.copy(systemPrompt = value); applied += context.getString(R.string.slash_field_system_prompt) }
                    "firstmessage", "first_mes" -> { currentTav = currentTav.copy(firstMessage = value); applied += context.getString(R.string.slash_field_first_message) }
                    "messageexamples", "mesexample", "mes_example" -> { currentTav = currentTav.copy(mesExample = value); applied += context.getString(R.string.slash_field_message_examples) }
                    "posthistoryinstructions", "post_history_instructions", "phi" -> { currentTav = currentTav.copy(postHistoryInstructions = value); applied += context.getString(R.string.slash_field_post_history_instructions) }
                    "creator" -> { currentTav = currentTav.copy(creator = value); applied += context.getString(R.string.slash_field_creator) }
                    "creatornotes", "creator_notes" -> { currentTav = currentTav.copy(creatorNotes = value); applied += context.getString(R.string.slash_field_creator_notes) }
                    "characterversion", "character_version" -> { currentTav = currentTav.copy(characterVersion = value); applied += context.getString(R.string.slash_field_character_version) }
                    "tags" -> { currentTav = currentTav.copy(tags = value.split(',').map { it.trim() }.filter { it.isNotBlank() }); applied += context.getString(R.string.slash_field_tags) }
                    else -> unknown = field
                }
            }
            onUpdateAssistant(assistant.copy(name = if (nameChanged) currentTav.name else assistant.name, tavernData = currentTav))
            if (applied.isNotEmpty()) toaster.show(context.getString(R.string.slash_toast_char_updated, applied.joinToString(context.getString(R.string.slash_field_sep))))
            if (unknown != null) toaster.show(context.getString(R.string.slash_toast_unknown_field, unknown))
        }

        BuiltinSlashKind.DUPLICATE -> {
            if (onSlashDuplicate != null) {
                onSlashDuplicate()
            } else {
                toaster.show(context.getString(R.string.slash_toast_not_supported))
            }
        }

        null -> Unit
    }
}

@Composable
private fun QuickMessageButton(
    quickMessages: List<QuickMessage>,
    state: ChatInputState,
) {
    var expanded by remember { mutableStateOf(false) }
    val hapticFeedback = LocalHapticFeedback.current
    IconButton(
        onClick = {
            expanded = !expanded
        }) {
        Icon(HugeIcons.Zap, null)
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 200.dp, max = 360.dp)
        ) {
            quickMessages.forEach { quickMessage ->
                // 短按追加到输入框末尾，长按替换输入框内容
                Surface(
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = {
                                state.appendText(quickMessage.content)
                                expanded = false
                            },
                            onLongClick = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                state.setMessageText(quickMessage.content)
                                expanded = false
                            },
                        ),
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp)
                    ) {
                        Text(
                            text = quickMessage.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = quickMessage.content,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FullScreenEditor(
    textState: TextFieldState,
    placeholder: String,
    onDone: () -> Unit
) {
    BasicAlertDialog(
        onDismissRequest = {
            onDone()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false, decorFitsSystemWindows = false
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding(),
            verticalArrangement = Arrangement.Bottom
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 800.dp)
                    .fillMaxHeight(0.9f),
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .padding(8.dp)
                        .fillMaxSize(),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row {
                        TextButton(
                            onClick = {
                                onDone()
                            }) {
                            Text(stringResource(R.string.chat_page_save))
                        }
                    }
                    TextField(
                        state = textState,
                        modifier = Modifier
                            .padding(bottom = 2.dp)
                            .fillMaxSize(),
                        shape = RoundedCornerShape(32.dp),
                        placeholder = {
                            Text(placeholder)
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                        ),
                        colors = TextFieldDefaults.colors().copy(
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                        ),
                    )
                }
            }
        }
    }
}

// 解析消息插入类命令（/sys /sendas /send /sysgen）的参数
private data class InsertArgs(val name: String?, val at: Int?, val text: String, val trim: Boolean = false)

// 官方 isTrueBoolean：true/1/on（大小写不敏感）。
private fun isTrueBoolean(value: String): Boolean =
    value.equals("true", ignoreCase = true) || value == "1" || value.equals("on", ignoreCase = true)

// 解析插消息类命令参数（sys/send/sendas/sysgen）。
private fun parseInsertArgs(raw: String, allowTrim: Boolean = false): InsertArgs {
    var args = raw.trim()
    var name: String? = null
    var at: Int? = null
    var trim = false
    while (true) {
        // 官方命名参数可从任意位置提取（不在开头也能解析）
        val m = Regex("(^|\\s)(name|at|trim)=(\"[^\"]*\"|\\S+)", RegexOption.IGNORE_CASE).find(args) ?: break
        val key = m.groupValues[2].lowercase()
        var value = m.groupValues[3]
        if (value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length - 1)
        }
        when (key) {
            "name" -> name = value
            "at" -> at = value.toIntOrNull()
            // 官方 /sys /send /sendas 没有 trim 参数
            "trim" -> if (allowTrim) trim = isTrueBoolean(value)
        }
        args = args.removeRange(m.range.first, m.range.last + 1).trim()
    }
    return InsertArgs(name, at, args.trim(), trim)
}

// 解析 /gen 参数（官方 generateCallback：trim/lock
private fun parseGenArgs(raw: String): ChatService.GenArgs {
    var args = raw.trim()
    var asRole = ChatService.QuietPromptAs.SYSTEM
    var lock = false
    var length = 0
    var name: String? = null
    var trim = false
    while (true) {
        val m = Regex("(^|\\s)(as|lock|length|name|trim)=(\"[^\"]*\"|\\S+)", RegexOption.IGNORE_CASE).find(args) ?: break
        val key = m.groupValues[2].lowercase()
        var value = m.groupValues[3]
        if (value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length - 1)
        }
        when (key) {
            "as" -> asRole = when (value.lowercase()) {
                "char" -> ChatService.QuietPromptAs.CHAR
                else -> ChatService.QuietPromptAs.SYSTEM
            }
            "lock" -> lock = isTrueBoolean(value)
            "length" -> length = value.toIntOrNull() ?: 0
            "name" -> name = value
            "trim" -> trim = isTrueBoolean(value)
        }
        args = args.removeRange(m.range.first, m.range.last + 1).trim()
    }
    return ChatService.GenArgs(prompt = args, asRole = asRole, lock = lock, length = length, name = name, trim = trim)
}

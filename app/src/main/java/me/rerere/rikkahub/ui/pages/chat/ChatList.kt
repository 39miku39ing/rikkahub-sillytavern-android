package me.rerere.rikkahub.ui.pages.chat

import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Tick01
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.ArrowDownDouble
import me.rerere.hugeicons.stroke.ArrowUpDouble
import me.rerere.hugeicons.stroke.CursorPointer01
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Delete01
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import kotlinx.coroutines.flow.first
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.ai.core.MessageRole
import me.rerere.rikkahub.data.model.GenerationType
import me.rerere.rikkahub.service.ChatService
import org.koin.compose.koinInject
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtLeast
import androidx.compose.ui.zIndex
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.withConversation
import me.rerere.rikkahub.data.model.FrontendCardMode
import me.rerere.rikkahub.data.model.getAssistantOf
import me.rerere.rikkahub.data.st.runtime.TavernRuntimeManager
import me.rerere.rikkahub.service.ChatError
import me.rerere.rikkahub.ui.components.message.ChatMessage
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import me.rerere.rikkahub.ui.components.richtext.HAZE_Z_MESSAGE
import me.rerere.rikkahub.ui.components.richtext.TrackUnsafeHazeHost
import me.rerere.rikkahub.ui.components.richtext.isCurrentScopeWebViewActive
import me.rerere.rikkahub.ui.components.ui.ErrorCardsDisplay
import me.rerere.rikkahub.ui.hooks.ImeLazyListAutoScroller
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.sp
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.rikkahub.ui.theme.ChatFontProvider
import me.rerere.rikkahub.ui.theme.GlassTier
import me.rerere.rikkahub.ui.theme.LiquidGlassOrbButton
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.LocalSceneTopActive
import me.rerere.rikkahub.ui.theme.iosLiquidGlass
import me.rerere.rikkahub.ui.theme.isGlass
import me.rerere.rikkahub.ui.theme.liquidGlassPressScale
import me.rerere.rikkahub.utils.plus
import me.rerere.ui.components.ListSelectableItem
import me.rerere.ui.components.RikkaConfirmDialog
import me.rerere.ui.components.Tooltip
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

private const val TAG = "ChatList"
private const val LoadingIndicatorKey = "LoadingIndicator"
private const val ScrollBottomKey = "ScrollBottomKey"

/**
 * 延迟代理 Scaffold 的动态 [PaddingValues]，在测量期而非组合期计算最新顶部/底部留白，
 * 避免 IME 键盘动画期间每帧在组合阶段读取 bottomPadding 触发整个 ChatList 重组。
 */
private class ChatListContentPadding(
    private val scaffoldPadding: PaddingValues,
    private val horizontal: Dp,
    private val extraTop: Dp,
    private val extraBottom: Dp,
    private val includeScaffoldTop: Boolean = true,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: androidx.compose.ui.unit.LayoutDirection): Dp =
        horizontal

    override fun calculateTopPadding(): Dp =
        (if (includeScaffoldTop) scaffoldPadding.calculateTopPadding() else 0.dp) + extraTop

    override fun calculateRightPadding(layoutDirection: androidx.compose.ui.unit.LayoutDirection): Dp =
        horizontal

    override fun calculateBottomPadding(): Dp =
        scaffoldPadding.calculateBottomPadding() + extraBottom
}

/** 最后一个压缩检查点之前（含检查点）的消息数量，0 表示未压缩。 */
internal fun List<MessageNode>.compressedPrefixSize(): Int =
    indexOfLast { it.currentMessage.isContextCheckpoint }.coerceAtLeast(0)

@Composable
fun ChatList(
    innerPadding: PaddingValues,
    conversation: Conversation,
    state: LazyListState,
    loading: Boolean,
    processingStatus: String? = null,
    previewMode: Boolean,
    settings: Settings,
    hazeState: HazeState,
    errors: List<ChatError> = emptyList(),
    onDismissError: (Uuid) -> Unit = {},
    onClearAllErrors: () -> Unit = {},
    onRegenerate: (UIMessage) -> Unit = {},
    onImpersonate: ((UIMessage) -> Unit)? = null,
    onEdit: (UIMessage) -> Unit = {},
    onForkMessage: (UIMessage) -> Unit = {},
    onDelete: (UIMessage) -> Unit = {},
    onDeleteMessages: (List<UIMessage>) -> Unit = {},
    onUpdateMessage: (MessageNode) -> Unit = {},
    onClickSuggestion: (String) -> Unit = {},
    onTranslate: ((UIMessage, java.util.Locale) -> Unit)? = null,
    onClearTranslation: (UIMessage) -> Unit = {},
    onJumpToMessage: (Int) -> Unit = {},
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    onToggleFavorite: ((MessageNode) -> Unit)? = null,
    onConversationSystemPromptChange: ((String?) -> Unit)? = null,
    pluginActions: List<me.rerere.rikkahub.plugin.model.PluginMessageAction> = emptyList(),
    onPluginAction: (me.rerere.rikkahub.plugin.model.PluginMessageAction) -> Unit = {},
    initialShowAllHistory: Boolean = false,
    jumpToVisibleIndex: Int? = null,
    onJumpConsumed: () -> Unit = {},
) {
    // 原生模式（NATIVE）：该会话不建任何 WebView，卡片按纯文本显示
    val cardsEnabled = settings.getAssistantOf(conversation).frontendCardMode == FrontendCardMode.COMPAT

    // COMPAT 兜底启动：ChatList 可能先于 ChatPage 的 supplier 绑定渲染，离屏运行时先起来
    val context = LocalContext.current
    LaunchedEffect(cardsEnabled) {
        if (cardsEnabled) {
            TavernRuntimeManager.ensureStarted(context.applicationContext)
        }
    }

    val animatedScopeWebViewActive = isCurrentScopeWebViewActive()
    val listModeTransition = updateTransition(targetState = previewMode, label = "ChatListMode")
    val isModeTransitioning = listModeTransition.currentState != listModeTransition.targetState
    // 返回列表时可能在淡入开始后才发现 WebView，门控只等待过渡本身结束。
    TrackUnsafeHazeHost(attached = isModeTransitioning)
    listModeTransition.AnimatedContent(
        transitionSpec = {
            if (animatedScopeWebViewActive) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                (fadeIn() + scaleIn(initialScale = 0.8f) togetherWith fadeOut() + scaleOut(targetScale = 0.8f))
            }
        }
    ) { target ->
        // 仅允许当前目标分支挂载消息级 hazeSource，避免过渡期间旧列表与新预览同时处于 zIndex=1f 造成双消息源竞争
        val allowBranchHazeSource = (target == previewMode) && !animatedScopeWebViewActive
        if (target) {
            ChatListPreview(
                showAllHistory = initialShowAllHistory,
                innerPadding = innerPadding,
                conversation = conversation,
                settings = settings,
                hazeState = hazeState,
                onJumpToMessage = onJumpToMessage,
                enableHazeSource = allowBranchHazeSource,
            )
        } else {
            ChatListNormal(
                initialShowAllHistory = initialShowAllHistory,
                jumpToVisibleIndex = jumpToVisibleIndex,
                onJumpConsumed = onJumpConsumed,
                innerPadding = innerPadding,
                conversation = conversation,
                state = state,
                loading = loading,
                processingStatus = processingStatus,
                settings = settings,
                hazeState = hazeState,
                errors = errors,
                onDismissError = onDismissError,
                onClearAllErrors = onClearAllErrors,
                onRegenerate = onRegenerate,
                onImpersonate = onImpersonate,
                onEdit = onEdit,
                onForkMessage = onForkMessage,
                onDelete = onDelete,
                onDeleteMessages = onDeleteMessages,
                onUpdateMessage = onUpdateMessage,
                onClickSuggestion = onClickSuggestion,
                onTranslate = onTranslate,
                onClearTranslation = onClearTranslation,
                onToolApproval = onToolApproval,
                onToolAnswer = onToolAnswer,
                onToggleFavorite = onToggleFavorite,
                onConversationSystemPromptChange = onConversationSystemPromptChange,
                pluginActions = pluginActions,
                onPluginAction = onPluginAction,
                renderCards = cardsEnabled,
                enableHazeSource = allowBranchHazeSource,
            )
        }
    }
}

// 顶部渐隐：消息滚到标题栏下面时逐渐透明，从状态栏一直淡出到标题栏下沿之外，保证标题可读。
// 让内容自己变透明而不是盖一层背景色，背景图和动态渐变背景才不会被盖住。
internal fun Modifier.topFadingEdge(height: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val fadeHeight = height.toPx()
        val brush = Brush.verticalGradient(
            0f to Color.Transparent,
            0.6f to Color.Black.copy(alpha = 0.15f),
            1f to Color.Black,
            startY = 0f,
            endY = fadeHeight,
        )
        onDrawWithContent {
            drawContent()
            drawRect(brush, size = Size(size.width, fadeHeight), blendMode = BlendMode.DstIn)
        }
    }

// 清空顶栏背后的消息，在下沿渐显正文，保留玻璃背后的壁纸。
internal fun Modifier.topBarClearFadingEdge(topBarBottom: Dp, fadeSpan: Dp = 28.dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val barPx = topBarBottom.toPx().coerceAtLeast(1f)
        val totalPx = (barPx + fadeSpan.toPx()).coerceAtLeast(barPx + 1f)
        val startStop = ((barPx - 2.dp.toPx()).coerceAtLeast(0f) / totalPx).coerceIn(0f, 0.92f)
        val span = (1f - startStop).coerceAtLeast(0.01f)
        val brush = Brush.verticalGradient(
            0f to Color.Transparent,
            startStop to Color.Transparent,
            (startStop + span * 0.35f) to Color.Black.copy(alpha = 0.14f),
            (startStop + span * 0.70f) to Color.Black.copy(alpha = 0.56f),
            1f to Color.Black,
            startY = 0f,
            endY = totalPx,
        )
        onDrawWithContent {
            drawContent()
            drawRect(brush, size = Size(size.width, totalPx), blendMode = BlendMode.DstIn)
        }
    }

// VN 对白框底部 20dp 柔和渐隐，提示下方尚有可滚内容，避免文字生硬截断
internal fun Modifier.bottomFadingEdge(fadeHeight: Dp = 20.dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val hPx = fadeHeight.toPx().coerceAtLeast(1f)
        val startY = (size.height - hPx).coerceAtLeast(0f)
        val brush = Brush.verticalGradient(
            0f to Color.Black,
            0.55f to Color.Black.copy(alpha = 0.60f),
            1f to Color.Transparent,
            startY = startY,
            endY = size.height,
        )
        onDrawWithContent {
            drawContent()
            drawRect(
                brush = brush,
                topLeft = androidx.compose.ui.geometry.Offset(0f, startY),
                size = Size(size.width, hPx),
                blendMode = BlendMode.DstIn,
            )
        }
    }

// WebView 在场时的顶部遮罩：普通 SrcOver 渐变，不采样内容层
private fun Modifier.topScrimOverlay(
    height: Dp,
    color: Color,
    maxAlpha: Float = 1f,
): Modifier = this
    .drawWithCache {
        val scrimHeight = height.toPx()
        val topA = maxAlpha.coerceIn(0f, 1f)
        val brush = Brush.verticalGradient(
            0f to color.copy(alpha = topA),
            0.6f to color.copy(alpha = topA * 0.85f),
            1f to color.copy(alpha = 0f),
            startY = 0f,
            endY = scrimHeight,
        )
        onDrawWithContent {
            drawContent()
            drawRect(brush, size = Size(size.width, scrimHeight))
        }
    }

@Composable
private fun ChatListNormal(
    initialShowAllHistory: Boolean,
    jumpToVisibleIndex: Int?,
    onJumpConsumed: () -> Unit,
    innerPadding: PaddingValues,
    conversation: Conversation,
    state: LazyListState,
    loading: Boolean,
    processingStatus: String? = null,
    settings: Settings,
    hazeState: HazeState,
    errors: List<ChatError>,
    onDismissError: (Uuid) -> Unit,
    onClearAllErrors: () -> Unit,
    onRegenerate: (UIMessage) -> Unit,
    onImpersonate: ((UIMessage) -> Unit)? = null,
    onEdit: (UIMessage) -> Unit,
    onForkMessage: (UIMessage) -> Unit,
    onDelete: (UIMessage) -> Unit,
    onDeleteMessages: (List<UIMessage>) -> Unit,
    onUpdateMessage: (MessageNode) -> Unit,
    onClickSuggestion: (String) -> Unit,
    onTranslate: ((UIMessage, java.util.Locale) -> Unit)?,
    onClearTranslation: (UIMessage) -> Unit,
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    onToggleFavorite: ((MessageNode) -> Unit)? = null,
    onConversationSystemPromptChange: ((String?) -> Unit)? = null,
    pluginActions: List<me.rerere.rikkahub.plugin.model.PluginMessageAction> = emptyList(),
    onPluginAction: (me.rerere.rikkahub.plugin.model.PluginMessageAction) -> Unit = {},
    renderCards: Boolean = true,
    enableHazeSource: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val loadingState by rememberUpdatedState(loading)
    var isRecentScroll by remember { mutableStateOf(false) }
    val conversationUpdated by rememberUpdatedState(conversation)
    val density = LocalDensity.current
    val activity = LocalActivity.current as? me.rerere.rikkahub.RouteActivity
    // 监听器只注册一次，设置、内边距、栈顶状态和 VN 滚动器要实时读：首次组合时设置可能还是 Settings.dummy()
    val currentDisplaySetting by rememberUpdatedState(settings.displaySetting)
    val currentInnerPadding by rememberUpdatedState(innerPadding)
    val isSceneTopActive by rememberUpdatedState(LocalSceneTopActive.current)

    val lastMessageIndex = conversation.messageNodes.lastIndex
    // 压缩后默认只渲染最后一个检查点及其后的消息；若用户从跳楼弹窗请求更早楼层则展开全部历史
    var showAllHistory by remember(conversation.id, initialShowAllHistory) { mutableStateOf(initialShowAllHistory) }
    var pendingJumpFloor by remember(conversation.id) { mutableStateOf<Int?>(null) }
    val compressedPrefix = remember(conversation.messageNodes) {
        conversation.messageNodes.compressedPrefixSize()
    }
    val hiddenPrefixCount = if (showAllHistory) 0 else compressedPrefix
    val visibleNodes = remember(conversation.messageNodes, hiddenPrefixCount) {
        if (hiddenPrefixCount > 0) {
            conversation.messageNodes.drop(hiddenPrefixCount)
        } else {
            conversation.messageNodes
        }
    }

    val isGlassMode = LocalMaterialMode.current.isGlass
    val vnModeActive = isGlassMode && settings.displaySetting.visualNovelMode && visibleNodes.isNotEmpty()
    val vnScrollState = rememberScrollState()
    val currentVnModeActive by rememberUpdatedState(vnModeActive)

    LaunchedEffect(pendingJumpFloor, hiddenPrefixCount, visibleNodes.size) {
        val targetFloor = pendingJumpFloor ?: return@LaunchedEffect
        if (hiddenPrefixCount == 0 && visibleNodes.isNotEmpty()) {
            val targetIdx = (targetFloor - 1).coerceIn(0, visibleNodes.lastIndex)
            state.scrollToItem(targetIdx)
            pendingJumpFloor = null
        }
    }

    DisposableEffect(Unit) {
        val listener: (Boolean) -> Boolean = { isVolumeUp ->
            if (!isSceneTopActive) {
                false
            } else {
                val displaySetting = currentDisplaySetting
                if (displaySetting.enableVolumeKeyScroll) {
                    if (currentVnModeActive) {
                        val vnViewport = vnScrollState.viewportSize.takeIf { it > 0 } ?: 400
                        val scrollAmount = vnViewport * displaySetting.volumeKeyScrollRatio
                        scope.launch {
                            vnScrollState.scrollBy(if (isVolumeUp) -scrollAmount else scrollAmount)
                        }
                    } else {
                        // 列表视口包含标题栏和输入区遮住的部分，翻页时只按可见区域计算
                        val padding = currentInnerPadding
                        val coveredPx = with(density) {
                            (padding.calculateTopPadding() + 32.dp + padding.calculateBottomPadding()).toPx()
                        }
                        val scrollAmount = (state.layoutInfo.viewportSize.height - coveredPx) *
                            displaySetting.volumeKeyScrollRatio
                        scope.launch { state.scrollBy(if (isVolumeUp) -scrollAmount else scrollAmount) }
                    }
                    true
                } else false
            }
        }
        activity?.volumeKeyListeners?.add(listener)
        onDispose {
            activity?.volumeKeyListeners?.remove(listener)
        }
    }

    fun List<LazyListItemInfo>.isAtBottom(): Boolean {
        val lastItem = lastOrNull() ?: return false
        val inputBarHeight = with(density) { currentInnerPadding.calculateBottomPadding().toPx() }
        val lastPos = lastItem.offset + lastItem.size
        val inputPos = (state.layoutInfo.viewportEndOffset - inputBarHeight.roundToInt())
        // println("lastPos = $lastPos, inputPos = $inputPos  | ${lastPos <= inputPos - 8}")
        return lastPos <= inputPos - 8
    }

    // 聊天选择
    val selectedItems = remember { mutableStateListOf<Uuid>() }
    var selecting by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showDeleteSelectedDialog by remember { mutableStateOf(false) }
    val toggleSelected = { id: Uuid ->
        if (!selectedItems.contains(id)) selectedItems.add(id) else selectedItems.remove(id)
    }

    // 自动跟随键盘滚动
    ImeLazyListAutoScroller(lazyListState = state)

    val assistant = remember(
        settings.assistants,
        conversation.assistantId,
        conversation.config,
        conversation.modeInjectionIds,
        conversation.lorebookIds,
    ) {
        // 工作区等配置在会话开始后以会话上固定的为准
        settings.getAssistantById(conversation.assistantId)?.withConversation(conversation)
    }
    val modelById = remember(settings.providers) {
        settings.providers
            .flatMap { it.models }
            .associateBy { it.id }
    }

    Box(
        modifier = Modifier
            .fillMaxSize(),
    ) {
        // 自动滚动到底部（仅在生成中启动监听，非流式滑动期间零 snapshotFlow 开销）
        if (settings.displaySetting.enableAutoScroll && loading) {
            // 仅捕获 WindowInsets.ime 引用并在协程内读取，避免键盘动画每帧在组合阶段触发整页重组
            val imeInsets = WindowInsets.ime
            LaunchedEffect(state, loading) {
                snapshotFlow { state.layoutInfo.visibleItemsInfo }.collect { visibleItemsInfo ->
                    val imeOpen = imeInsets.getBottom(density) > 0
                    if (!state.isScrollInProgress && !imeOpen && loadingState) {
                        if (visibleItemsInfo.isAtBottom()) {
                            state.requestScrollToItem(conversationUpdated.messageNodes.lastIndex + 10)
                        }
                    }
                }
            }
        }

        // 判断最近是否滚动（仅在停止滚动后延迟淡出，避免长按拖拽途中提前消失）
        LaunchedEffect(state.isScrollInProgress) {
            if (state.isScrollInProgress) {
                isRecentScroll = true
            } else {
                delay(2000)
                isRecentScroll = false
            }
        }

        var vnSelectedVisibleIndex by remember(conversation.id, visibleNodes.size) {
            mutableStateOf((visibleNodes.lastIndex).coerceAtLeast(0))
        }
        LaunchedEffect(jumpToVisibleIndex, vnModeActive) {
            val index = jumpToVisibleIndex ?: return@LaunchedEffect
            // 视觉小说模式只挂载一张剧情卡，LazyColumn 此时不参与布局。
            if (vnModeActive) vnSelectedVisibleIndex = index else state.scrollToItem(index)
            onJumpConsumed()
        }
        ChatFontProvider(displaySetting = settings.displaySetting) {
            if (vnModeActive) {
                // Visual Novel（视觉小说/立绘沉浸模式）：上半屏完全留白展示背景立绘，底部停靠单张可滚动剧情卡
                val clampedIdx = vnSelectedVisibleIndex.coerceIn(0, visibleNodes.lastIndex)
                val node = visibleNodes[clampedIdx]
                val index = hiddenPrefixCount + clampedIdx
                var prevVnMaxValue by remember(node.id) { mutableIntStateOf(0) }
                val vnNearBottomPx = with(LocalDensity.current) { 72.dp.toPx().toInt() }
                LaunchedEffect(node.id) {
                    vnScrollState.scrollTo(0)
                    prevVnMaxValue = 0
                }
                // VN 流式输出超屏时平滑自动跟随滚底（过滤首次未测量 Int.MAX_VALUE，并对比增长前 prevVnMaxValue）
                LaunchedEffect(node.id, vnScrollState.maxValue, loading, clampedIdx) {
                    val newMax = vnScrollState.maxValue
                    if (newMax == Int.MAX_VALUE) return@LaunchedEffect
                    val wasNearBottom = (prevVnMaxValue - vnScrollState.value) <= vnNearBottomPx
                    prevVnMaxValue = newMax
                    if (loading && clampedIdx == visibleNodes.lastIndex && newMax > 0 && wasNearBottom) {
                        vnScrollState.scrollTo(newMax)
                    }
                }
                val scopeWebViewActive = isCurrentScopeWebViewActive()
                val vnHazeAttached = enableHazeSource && !scopeWebViewActive
                TrackUnsafeHazeHost(attached = vnHazeAttached || !scopeWebViewActive)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = innerPadding.calculateTopPadding(),
                            bottom = innerPadding.calculateBottomPadding() + 8.dp,
                            start = 12.dp,
                            end = 12.dp,
                        )
                        .then(
                            if (vnHazeAttached) Modifier.hazeSource(state = hazeState, zIndex = HAZE_Z_MESSAGE)
                            else Modifier
                        ),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.End,
                    ) {
                        // 顶部状态条：左侧生成加载与状态文案（weight(1f, fill=false) 避免挤掉右侧翻页胶囊），右侧翻页胶囊（彻底避让角色双眼）
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        ) {
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (loading) {
                                    Row(
                                        modifier = Modifier
                                            .iosLiquidGlass(
                                                shape = CircleShape,
                                                tier = GlassTier.L0_CHROME,
                                                elevated = true,
                                                smoothing = 0f,
                                                blurRadius = 22.dp,
                                                bodyAlphaOverride = if (me.rerere.rikkahub.ui.theme.LocalDarkMode.current) 0.64f else 0.74f,
                                                frostedBlurOnly = true,
                                            )
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        ContainedLoadingIndicator(modifier = Modifier.size(20.dp))
                                        if (!processingStatus.isNullOrBlank()) {
                                            Text(
                                                text = processingStatus,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .iosLiquidGlass(
                                        shape = CircleShape,
                                        tier = GlassTier.L0_CHROME,
                                        elevated = true,
                                        smoothing = 0f,
                                        blurRadius = 26.dp,
                                        backdropDepth = 0.55f,
                                        bodyAlphaOverride = if (me.rerere.rikkahub.ui.theme.LocalDarkMode.current) 0.64f else 0.74f,
                                        frostedBlurOnly = true,
                                    )
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                IconButton(
                                    onClick = {
                                        if (clampedIdx > 0) {
                                            vnSelectedVisibleIndex = clampedIdx - 1
                                        } else if (hiddenPrefixCount > 0) {
                                            val targetGlobal = (hiddenPrefixCount - 1).coerceAtLeast(0)
                                            showAllHistory = true
                                            vnSelectedVisibleIndex = targetGlobal
                                        }
                                    },
                                    enabled = clampedIdx > 0 || hiddenPrefixCount > 0,
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(HugeIcons.ArrowLeft01, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                                Text(
                                    text = "#${index + 1} / ${conversation.messageNodes.size}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    modifier = Modifier.padding(horizontal = 6.dp),
                                )
                                IconButton(
                                    onClick = { if (clampedIdx < visibleNodes.lastIndex) vnSelectedVisibleIndex = clampedIdx + 1 },
                                    enabled = clampedIdx < visibleNodes.lastIndex,
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(HugeIcons.ArrowRight01, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                        // Opus 5.5 Round 3：VN 模式对白框上限设为屏高 34%，底部 20dp 渐隐（WebView 在场时禁用防 Offscreen 闪退）
                        val vnMaxCardHeight = (LocalConfiguration.current.screenHeightDp * 0.34f).dp
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = vnMaxCardHeight)
                                .then(
                                    if (vnScrollState.canScrollForward && !scopeWebViewActive) {
                                        Modifier.bottomFadingEdge(20.dp)
                                    } else {
                                        Modifier
                                    }
                                )
                                .verticalScroll(vnScrollState),
                        ) {
                            ListSelectableItem(
                                key = node.id,
                                onSelectChange = { toggleSelected(node.id) },
                                selectedKeys = selectedItems,
                                enabled = selecting,
                            ) {
                                Box {
                                    ChatMessage(
                                        node = node,
                                        model = node.currentMessage.modelId?.let(modelById::get)
                                            ?: node.currentMessage.snapshotModel(),
                                        assistant = assistant,
                                        extraModeInjectionIds = conversation.modeInjectionIds,
                                        extraLorebookIds = conversation.lorebookIds,
                                        loading = loading && index == lastMessageIndex,
                                        messageDepth = lastMessageIndex - index,
                                        floorNumber = index + 1,
                                        hideFloorNumber = true,
                                        isSpeakerChange = true,
                                        onRegenerate = { onRegenerate(node.currentMessage) },
                                        onImpersonate = onImpersonate?.let { { it(node.currentMessage) } },
                                        onEdit = { onEdit(node.currentMessage) },
                                        onFork = { onForkMessage(node.currentMessage) },
                                        onDelete = { onDelete(node.currentMessage) },
                                        onShare = {
                                            selecting = true
                                            selectedItems.clear()
                                            selectedItems.add(node.id)
                                        },
                                        onRequestMultiSelect = {
                                            selecting = true
                                            selectedItems.clear()
                                            selectedItems.add(node.id)
                                        },
                                        onUpdate = { onUpdateMessage(it) },
                                        isFavorite = node.isFavorite,
                                        onToggleFavorite = { onToggleFavorite?.invoke(node) },
                                        onTranslate = onTranslate,
                                        onClearTranslation = onClearTranslation,
                                        onToolApproval = onToolApproval,
                                        onToolAnswer = onToolAnswer,
                                        lastMessage = index == lastMessageIndex,
                                        renderCards = renderCards,
                                    )
                                    if (selecting) {
                                        Box(
                                            modifier = Modifier
                                                .matchParentSize()
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                ) { toggleSelected(node.id) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
            val horizontalPadding = if (isGlassMode) 12.dp else 16.dp
            val chatContentPadding = remember(innerPadding, horizontalPadding) {
                ChatListContentPadding(
                    scaffoldPadding = innerPadding,
                    horizontal = horizontalPadding,
                    extraTop = 16.dp,
                    extraBottom = 48.dp,
                )
            }
            val scopeWebViewActive = isCurrentScopeWebViewActive()
            val listHazeAttached = enableHazeSource && !scopeWebViewActive
            TrackUnsafeHazeHost(attached = listHazeAttached || !scopeWebViewActive)
            LazyColumn(
                state = state,
                // 延迟代理 PaddingValues：让 LazyColumn 在测量阶段直接读取动态 innerPadding，消除键盘动画期每帧组合开销
                contentPadding = chatContentPadding,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    // 本页 WebView 活跃或过渡退出时真正摘除列表级 hazeSource，彻底阻止 WebView GL Functor 进离屏录制层
                    .then(
                        if (listHazeAttached) Modifier.hazeSource(state = hazeState, zIndex = HAZE_Z_MESSAGE)
                        else Modifier
                    )
                    .then(
                        when {
                            isGlassMode && settings.displaySetting.visualNovelMode -> Modifier
                            // 渐隐放在 hazeSource 内侧；WebView 活跃时避免离屏合成，沿用普通遮罩。
                            isGlassMode && !scopeWebViewActive -> Modifier.topBarClearFadingEdge(
                                topBarBottom = innerPadding.calculateTopPadding(),
                            )
                            else -> {
                                val hasCustomBackdrop =
                                    settings.displaySetting.chatBackgroundImagePath.isNotBlank() ||
                                        assistant?.background != null
                                val safeBg = MaterialTheme.colorScheme.background.takeIf { it.alpha > 0.5f }
                                    ?: MaterialTheme.colorScheme.surface
                                val scrimHeight = if (isGlassMode) {
                                    innerPadding.calculateTopPadding() + 24.dp
                                } else {
                                    innerPadding.calculateTopPadding() + 20.dp
                                }
                                Modifier.topScrimOverlay(
                                    height = scrimHeight,
                                    color = safeBg,
                                    maxAlpha = when {
                                        hasCustomBackdrop -> 0.55f
                                        isGlassMode -> 0.78f
                                        else -> 0.94f
                                    },
                                )
                            }
                        }
                    ),
            ) {
            itemsIndexed(
                items = visibleNodes,
                key = { _, item -> item.id },
                contentType = { _, item -> item.currentMessage.role },
            ) { visibleIndex, node ->
                val index = hiddenPrefixCount + visibleIndex
                val prevRole = visibleNodes.getOrNull(visibleIndex - 1)?.currentMessage?.role
                val isSpeakerChange = visibleIndex == 0 || prevRole != node.currentMessage.role
                Column {
                    ListSelectableItem(
                        key = node.id,
                        onSelectChange = { toggleSelected(node.id) },
                        selectedKeys = selectedItems,
                        enabled = selecting,
                    ) {
                        Box {
                            ChatMessage(
                                node = node,
                                model = node.currentMessage.modelId?.let(modelById::get)
                                    ?: node.currentMessage.snapshotModel(),
                                assistant = assistant,
                                extraModeInjectionIds = conversation.modeInjectionIds,
                                extraLorebookIds = conversation.lorebookIds,
                                loading = loading && index == lastMessageIndex,
                                // 官方深度语义：最新一条为 0，向前递增
                                messageDepth = lastMessageIndex - index,
                                floorNumber = index + 1,
                                isSpeakerChange = isSpeakerChange,
                                onRegenerate = {
                                    onRegenerate(node.currentMessage)
                                },
                                onImpersonate = onImpersonate?.let { { it(node.currentMessage) } },
                                onEdit = {
                                    onEdit(node.currentMessage)
                                },
                                onFork = {
                                    onForkMessage(node.currentMessage)
                                },
                                onDelete = {
                                    onDelete(node.currentMessage)
                                },
                                onShare = {
                                    selecting = true  // 使用 CoroutineScope 延迟状态更新
                                    selectedItems.clear()
                                    selectedItems.addAll(conversation.messageNodes.map { it.id }
                                        .subList(0, conversation.messageNodes.indexOf(node) + 1))
                                },
                                onRequestMultiSelect = {
                                    selecting = true
                                    selectedItems.clear()
                                    selectedItems.add(node.id)
                                },
                                onUpdate = {
                                    onUpdateMessage(it)
                                },
                                isFavorite = node.isFavorite,
                                onToggleFavorite = {
                                    onToggleFavorite?.invoke(node)
                                },
                                onTranslate = onTranslate,
                                onClearTranslation = onClearTranslation,
                                onToolApproval = onToolApproval,
                                onToolAnswer = onToolAnswer,
                                lastMessage = index == lastMessageIndex,
                                allowBranchSwipe = !loading && !selecting,
                                // 每条消息带自己的楼层序号与 MVU 快照：
                                // 状态栏按楼渲染，旧楼旧状态、新楼新状态
                                renderCards = renderCards,
                            )
                            // 多选时整条消息可点选，避免误触里面正文与按钮
                            if (selecting) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) { toggleSelected(node.id) },
                                )
                            }
                        }
                    }
                }
            }

            if (pluginActions.isNotEmpty() && !loading) {
                item(key = "PluginMessageActions") {
                    PluginMessageActionRow(
                        actions = pluginActions,
                        onAction = onPluginAction,
                    )
                }
            }

            if (!loading && assistant?.allowConversationSystemPrompt == true && onConversationSystemPromptChange != null) {
                item(key = "ConversationSystemPrompt") {
                    ConversationSystemPromptButton(
                        customSystemPrompt = conversation.customSystemPrompt,
                        onSystemPromptChange = onConversationSystemPromptChange,
                    )
                }
            }

            if (loading) {
                item(LoadingIndicatorKey) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ContainedLoadingIndicator(
                            modifier = Modifier.size(28.dp)
                        )
                        AnimatedVisibility(
                            visible = processingStatus != null,
                        ) {
                            Text(
                                text = processingStatus ?: "",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 为了能正确滚动到这
            item(ScrollBottomKey) {
                Spacer(
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                )
            }
            }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // 错误消息卡片
            ErrorCardsDisplay(
                errors = errors,
                onDismissError = onDismissError,
                onClearAllErrors = onClearAllErrors,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(5f)
            )

            // 完成选择
            AnimatedVisibility(
                visible = selecting,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = -(48).dp),
                enter = slideInVertically(
                    initialOffsetY = { it * 2 },
                ),
                exit = slideOutVertically(
                    targetOffsetY = { it * 2 },
                ),
            ) {
                HorizontalFloatingToolbar(
                    expanded = true,
                ) {
                    Tooltip(
                        tooltip = {
                            Text("Clear selection")
                        }
                    ) {
                        IconButton(
                            onClick = {
                                selecting = false
                                selectedItems.clear()
                            }
                        ) {
                            Icon(HugeIcons.Cancel01, null)
                        }
                    }
                    Tooltip(
                        tooltip = {
                            Text("Select all")
                        }
                    ) {
                        IconButton(
                            onClick = {
                                if (selectedItems.isNotEmpty()) {
                                    selectedItems.clear()
                                } else {
                                    selectedItems.addAll(conversation.messageNodes.map { it.id })
                                }
                            }
                        ) {
                            Icon(HugeIcons.CursorPointer01, null)
                        }
                    }
                    Tooltip(
                        tooltip = {
                            Text("Confirm")
                        }
                    ) {
                        FilledIconButton(
                            onClick = {
                                selecting = false
                                val messages = conversation.messageNodes.filter { it.id in selectedItems }
                                if (messages.isNotEmpty()) {
                                    showExportSheet = true
                                }
                            }
                        ) {
                            Icon(HugeIcons.Tick01, null)
                        }
                    }
                    if (!loading) {
                        Tooltip(
                            tooltip = {
                                Text(stringResource(R.string.delete))
                            }
                        ) {
                            IconButton(
                                onClick = {
                                    showDeleteSelectedDialog = true
                                },
                                enabled = selectedItems.isNotEmpty(),
                                colors = IconButtonDefaults.iconButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                            ) {
                                Icon(HugeIcons.Delete01, null)
                            }
                        }
                    }
                }
            }

            // 批量删除确认
            RikkaConfirmDialog(
                show = showDeleteSelectedDialog,
                title = stringResource(R.string.chat_message_delete_selected, selectedItems.size),
                confirmText = stringResource(R.string.delete),
                dismissText = stringResource(R.string.cancel),
                onConfirm = {
                    showDeleteSelectedDialog = false
                    val messages = conversation.messageNodes
                        .filter { it.id in selectedItems }
                        .map { it.currentMessage }
                    selecting = false
                    selectedItems.clear()
                    onDeleteMessages(messages)
                },
                onDismiss = { showDeleteSelectedDialog = false },
            ) {
                Text(stringResource(R.string.chat_message_delete_selected_confirm, selectedItems.size))
            }

            // 导出对话框
            ChatExportSheet(
                visible = showExportSheet,
                onDismissRequest = {
                    showExportSheet = false
                    selectedItems.clear()
                },
                conversation = conversation,
                selectedMessages = conversation.messageNodes.filter { it.id in selectedItems }
                    .map { it.currentMessage }
            )

            val captureProgress = LocalScrollCaptureInProgress.current

            // 液态玻璃模式：长对话滚动或滚离底部时浮出紧凑双键玻璃跳楼胶囊（↑ 回顶 / ↓ 回底，长按任意键跳指定楼层）；
            // 非玻璃模式：恢复原版仅在最近滚动时出现，停滚后自动淡出，不再永久常驻。
            // 必须使用 derivedStateOf 避免在组合期直读 layoutInfo / canScrollForward 引发每帧滚动全量重组！
            val scrolledAwayOneScreen by remember(state) {
                derivedStateOf {
                    state.canScrollForward && state.layoutInfo.let { info ->
                        val lastVisible = info.visibleItemsInfo.lastOrNull()
                        if (lastVisible == null) {
                            false
                        } else {
                            val itemsRemaining = (info.totalItemsCount - 1) - lastVisible.index
                            itemsRemaining >= 2 || (lastVisible.offset + lastVisible.size - info.viewportEndOffset) > info.viewportSize.height
                        }
                    }
                }
            }
            val canScrollAny by remember(state) {
                derivedStateOf { state.canScrollBackward || state.canScrollForward }
            }
            MessageJumper(
                show = !vnModeActive &&
                    (if (isGlassMode) {
                        (isRecentScroll && canScrollAny) || scrolledAwayOneScreen
                    } else {
                        isRecentScroll
                    }) &&
                    settings.displaySetting.showMessageJumper &&
                    !captureProgress &&
                    visibleNodes.isNotEmpty(),
                onLeft = settings.displaySetting.messageJumperOnLeft,
                scope = scope,
                state = state,
                totalFloors = conversation.messageNodes.size,
                hiddenPrefixCount = hiddenPrefixCount,
                onJumpToHiddenFloor = { targetFloor ->
                    showAllHistory = true
                    pendingJumpFloor = targetFloor
                },
            )

            // Suggestion
            if (conversation.chatSuggestions.isNotEmpty() && !captureProgress) {
                ChatSuggestionsRow(
                    conversation = conversation,
                    onClickSuggestion = onClickSuggestion,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

private fun buildHighlightedText(
    text: String,
    query: String,
    highlightColor: Color
): AnnotatedString {
    if (query.isBlank()) {
        return AnnotatedString(text)
    }

    return buildAnnotatedString {
        var startIndex = 0
        var index = text.indexOf(query, startIndex, ignoreCase = true)

        while (index >= 0) {
            // 添加高亮前的文本
            append(text.substring(startIndex, index))

            // 添加高亮文本
            withStyle(
                style = SpanStyle(
                    background = highlightColor,
                    color = if (highlightColor.red * .299f + highlightColor.green * .587f + highlightColor.blue * .114f < .5f) Color.White else Color.Black
                )
            ) {
                append(text.substring(index, index + query.length))
            }

            startIndex = index + query.length
            index = text.indexOf(query, startIndex, ignoreCase = true)
        }

        // 添加剩余文本
        if (startIndex < text.length) {
            append(text.substring(startIndex))
        }
    }
}

@Composable
internal fun ChatListPreview(
    innerPadding: PaddingValues,
    conversation: Conversation,
    settings: Settings,
    hazeState: HazeState,
    onJumpToMessage: (Int) -> Unit,
    enableHazeSource: Boolean = true,
    showAllHistory: Boolean = false,
) {
    var searchQuery by remember { mutableStateOf("") }

    // 只列出压缩检查点之后的可见消息，index 与列表位置保持一致
    val visibleNodes = remember(conversation.messageNodes, showAllHistory) {
        if (showAllHistory) conversation.messageNodes
        else conversation.messageNodes.drop(conversation.messageNodes.compressedPrefixSize())
    }
    val filteredMessages = remember(visibleNodes, searchQuery) {
        visibleNodes.mapIndexed { index, node -> index to node }
            .filter { (_, node) ->
                searchQuery.isBlank() || node.currentMessage.toText().contains(searchQuery, ignoreCase = true)
            }
    }

    val searchScopeWebViewActive = isCurrentScopeWebViewActive()
    val searchHazeAttached = enableHazeSource && !searchScopeWebViewActive
    TrackUnsafeHazeHost(attached = searchHazeAttached)
    Column(
        modifier = Modifier
            .padding(top = innerPadding.calculateTopPadding())
            .fillMaxSize()
            .then(
                if (searchHazeAttached) Modifier.hazeSource(state = hazeState, zIndex = HAZE_Z_MESSAGE)
                else Modifier
            ),
    ) {
        // 搜索框
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text(stringResource(R.string.history_page_search)) },
            leadingIcon = {
                Icon(
                    imageVector = HugeIcons.Search01,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = HugeIcons.Cancel01,
                            contentDescription = "Clear",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = CircleShape,
            maxLines = 1,
        )

        // 消息预览
        val previewContentPadding = remember(innerPadding) {
            ChatListContentPadding(
                scaffoldPadding = innerPadding,
                horizontal = 16.dp,
                extraTop = 16.dp,
                extraBottom = 48.dp,
                includeScaffoldTop = false,
            )
        }
        LazyColumn(
            contentPadding = previewContentPadding,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            itemsIndexed(
                items = filteredMessages,
                key = { index, item -> item.second.id },
            ) { _, (originalIndex, node) ->
                val message = node.currentMessage
                val isUser = message.role == me.rerere.ai.core.MessageRole.USER
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (!isUser) Modifier.padding(end = 24.dp) else Modifier
                        ),
                    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .clickable {
                                    onJumpToMessage(originalIndex)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val highlightColor = MaterialTheme.colorScheme.tertiaryContainer
                            val highlightedText = remember(searchQuery, message, highlightColor) {
                                val fullText = message.toText().trim().ifBlank { "[...]" }
                                val messageText = chatSearchSnippet(
                                    text = fullText,
                                    query = searchQuery
                                )
                                buildHighlightedText(
                                    text = messageText,
                                    query = searchQuery,
                                    highlightColor = highlightColor
                                )
                            }
                            Text(
                                text = highlightedText,
                                style = MaterialTheme.typography.bodyMedium,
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

@Composable
private fun ChatSuggestionsRow(
    modifier: Modifier = Modifier,
    conversation: Conversation,
    onClickSuggestion: (String) -> Unit
) {
    val isGlass = LocalMaterialMode.current.isGlass
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(conversation.chatSuggestions) { suggestion ->
            Box(
                modifier = Modifier
                    .then(
                        if (isGlass) {
                            Modifier.iosLiquidGlass(
                                shape = CircleShape,
                                elevated = true,
                                smoothing = 0f,
                            )
                        } else {
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.surfaceColorAtElevation(2.dp))
                        }
                    )
                    .clickable {
                        onClickSuggestion(suggestion)
                    }
                    .padding(vertical = if (isGlass) 6.dp else 4.dp, horizontal = if (isGlass) 12.dp else 8.dp),
            ) {
                Text(
                    text = suggestion,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun BoxScope.MessageJumper(
    show: Boolean,
    onLeft: Boolean,
    scope: CoroutineScope,
    state: LazyListState,
    totalFloors: Int = 0,
    hiddenPrefixCount: Int = 0,
    onJumpToHiddenFloor: (Int) -> Unit = {},
) {
    val isGlass = LocalMaterialMode.current.isGlass
    if (isGlass) {
        // 紧凑玻璃双键跳楼胶囊：回顶 ↑ / 回底 ↓，长按任意键弹「跳转至楼层」对话框
        var showJumpDialog by remember { mutableStateOf(false) }
        var jumpInput by remember { mutableStateOf("") }
        val dark = me.rerere.rikkahub.ui.theme.LocalDarkMode.current

        AnimatedVisibility(
            visible = show,
            modifier = Modifier
                .align(if (onLeft) Alignment.BottomStart else Alignment.BottomEnd)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f),
        ) {
            val topInteraction = remember { MutableInteractionSource() }
            val bottomInteraction = remember { MutableInteractionSource() }
            val openJumpDialog = {
                val currentFloor = (hiddenPrefixCount + state.firstVisibleItemIndex + 1)
                    .coerceIn(1, totalFloors.coerceAtLeast(1))
                jumpInput = currentFloor.toString()
                showJumpDialog = true
            }
            Column(
                modifier = Modifier
                    .iosLiquidGlass(
                        shape = RoundedCornerShape(18.dp),
                        tier = GlassTier.L0_CHROME,
                        elevated = true,
                        smoothing = 0f,
                        blurRadius = 22.dp,
                        bodyAlphaOverride = if (dark) 0.68f else 0.72f,
                        frostedBlurOnly = true,
                    )
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .liquidGlassPressScale(topInteraction, pressedScale = 1.08f)
                        .combinedClickable(
                            interactionSource = topInteraction,
                            indication = null,
                            onClick = {
                                scope.launch { state.animateScrollToItem(0) }
                            },
                            onLongClick = openJumpDialog,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = HugeIcons.ArrowUp01,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
                    )
                }
                HorizontalDivider(
                    modifier = Modifier.width(18.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                )
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .liquidGlassPressScale(bottomInteraction, pressedScale = 1.08f)
                        .combinedClickable(
                            interactionSource = bottomInteraction,
                            indication = null,
                            onClick = {
                                scope.launch {
                                    state.animateScrollToItem((state.layoutInfo.totalItemsCount - 1).fastCoerceAtLeast(0))
                                }
                            },
                            onLongClick = openJumpDialog,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = HugeIcons.ArrowDown01,
                        contentDescription = stringResource(R.string.chat_page_scroll_to_bottom),
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
                    )
                }
            }
        }

        if (showJumpDialog) {
            AlertDialog(
                onDismissRequest = { showJumpDialog = false },
                title = { Text("跳转至楼层 (1–${totalFloors.coerceAtLeast(1)})") },
                text = {
                    OutlinedTextField(
                        value = jumpInput,
                        onValueChange = { jumpInput = it.filter(Char::isDigit) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val currentFloor = (hiddenPrefixCount + state.firstVisibleItemIndex + 1)
                                .coerceIn(1, totalFloors.coerceAtLeast(1))
                            val target = (jumpInput.toIntOrNull() ?: currentFloor)
                                .coerceIn(1, totalFloors.coerceAtLeast(1))
                            if (hiddenPrefixCount > 0 && target <= hiddenPrefixCount) {
                                onJumpToHiddenFloor(target)
                            } else {
                                val targetVisible = (target - 1 - hiddenPrefixCount).fastCoerceAtLeast(0)
                                scope.launch { state.scrollToItem(targetVisible) }
                            }
                            showJumpDialog = false
                        }
                    ) { Text("跳转") }
                },
                dismissButton = {
                    TextButton(onClick = { showJumpDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }
        return
    }

    AnimatedVisibility(
        visible = show,
        modifier = Modifier.align(if (onLeft) Alignment.CenterStart else Alignment.CenterEnd),
        enter = slideInHorizontally(
            initialOffsetX = { if (onLeft) -it * 2 else it * 2 },
        ),
        exit = slideOutHorizontally(
            targetOffsetX = { if (onLeft) -it * 2 else it * 2 },
        )
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = {
                    scope.launch {
                        state.scrollToItem(0)
                    }
                },
                shape = CircleShape,
                tonalElevation = 4.dp,
                color = MaterialTheme.colorScheme.surfaceColorAtElevation(
                    4.dp
                ).copy(alpha = 0.65f)
            ) {
                Icon(
                    imageVector = HugeIcons.ArrowUpDouble,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(4.dp)
                )
            }
            Surface(
                onClick = {
                    scope.launch {
                        state.animateScrollToItem(
                            (state.firstVisibleItemIndex - 1).fastCoerceAtLeast(
                                0
                            )
                        )
                    }
                },
                shape = CircleShape,
                tonalElevation = 4.dp,
                color = MaterialTheme.colorScheme.surfaceColorAtElevation(
                    4.dp
                ).copy(alpha = 0.65f)
            ) {
                Icon(
                    imageVector = HugeIcons.ArrowUp01,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(4.dp)
                )
            }
            Surface(
                onClick = {
                    scope.launch {
                        state.animateScrollToItem(state.firstVisibleItemIndex + 1)
                    }
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceColorAtElevation(
                    4.dp
                ).copy(alpha = 0.65f)
            ) {
                Icon(
                    imageVector = HugeIcons.ArrowDown01,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(4.dp)
                )
            }
            Surface(
                onClick = {
                    scope.launch {
                        state.scrollToItem(state.layoutInfo.totalItemsCount - 1)
                    }
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceColorAtElevation(
                    4.dp
                ).copy(alpha = 0.65f),
            ) {
                Icon(
                    imageVector = HugeIcons.ArrowDownDouble,
                    contentDescription = stringResource(R.string.chat_page_scroll_to_bottom),
                    modifier = Modifier
                        .padding(4.dp)
                )
            }
        }
    }
}

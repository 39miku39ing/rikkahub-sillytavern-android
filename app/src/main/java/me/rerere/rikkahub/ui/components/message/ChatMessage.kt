package me.rerere.rikkahub.ui.components.message

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.fastAll
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessageAnnotation
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.isEmptyUIMessage
import me.rerere.ai.ui.finishWarning
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.File02
import me.rerere.hugeicons.stroke.MusicNote03
import me.rerere.hugeicons.stroke.Video01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.TRANSPARENT_BUBBLE as TRANSPARENT_BUBBLE_SENTINEL
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.richtext.LocalMessageRenderPolicy
import me.rerere.rikkahub.ui.components.richtext.MessageRenderPolicy
import me.rerere.rikkahub.ui.components.richtext.ZoomableAsyncImage
import me.rerere.rikkahub.ui.components.richtext.buildMarkdownPreviewHtml
import me.rerere.rikkahub.ui.components.ui.ChainOfThought
import me.rerere.rikkahub.ui.components.ui.Favicon
import me.rerere.rikkahub.ui.components.ui.FaviconRow
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.modifier.shimmer
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.components.message.extractVideoCallArchiveSessionId
import me.rerere.rikkahub.ui.components.message.VideoCallArchiveCard
import me.rerere.rikkahub.ui.context.LocalWorkspaceId
import me.rerere.rikkahub.ui.theme.LocalChatFontFamily
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.TavernLayoutStyle
import me.rerere.rikkahub.data.datastore.resolveEffectivePersona
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.ui.components.ui.AutoAIIcon
import me.rerere.rikkahub.ui.components.ui.UIAvatar
import me.rerere.rikkahub.ui.hooks.rememberAvatarShape
import me.rerere.rikkahub.ui.theme.GlassTier
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.rikkahub.ui.theme.readableText
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.iosLiquidGlass
import me.rerere.rikkahub.ui.theme.isGlass
import me.rerere.rikkahub.ui.theme.isTranslucent
import me.rerere.rikkahub.ui.theme.liquidGlassFill
import me.rerere.rikkahub.ui.theme.liquidGlassHighlight
import me.rerere.rikkahub.ui.theme.rememberChatFontFamily
import me.rerere.rikkahub.ui.theme.vibrancyFill
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.utils.openUrl
import me.rerere.rikkahub.utils.toMessageTimeString
import me.rerere.rikkahub.utils.urlDecode
import coil3.compose.AsyncImage
import kotlinx.datetime.toJavaLocalDateTime
import me.rerere.ui.charts.ChartCard
import me.rerere.ui.charts.ChartSpec
import me.rerere.ui.webview.WebViewContentCache
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import me.rerere.rikkahub.data.st.regex.RegexPlacement
import me.rerere.rikkahub.data.st.regex.RegexScript
import me.rerere.rikkahub.data.st.regex.mergeActiveRegexScripts
import me.rerere.rikkahub.data.st.runtime.TavernRuntimeManager
import me.rerere.rikkahub.ui.components.richtext.LocalMessageWebViewPresence
import me.rerere.rikkahub.ui.components.richtext.MessageWebViewPresenceCounter
import me.rerere.rikkahub.ui.components.richtext.rememberStRegexedText
import kotlin.uuid.Uuid

@Composable
fun ChatMessage(
    node: MessageNode,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    model: Model? = null,
    assistant: Assistant? = null,
    // 会话级注入 ID（页面能拿到时传入，正则预设组靠它激活）
    extraModeInjectionIds: Set<Uuid> = emptySet(),
    extraLorebookIds: Set<Uuid> = emptySet(),
    lastMessage: Boolean = false,
    floorNumber: Int = 0,
    hideFloorNumber: Boolean = false,
    isSpeakerChange: Boolean = false,
    // 消息深度：0 = 最新一条，向前递增。正则脚本（尤其前端卡的 HTML 注入）
    // 用 minDepth/maxDepth 限定生效范围，必须传真实值，否则 maxDepth 失效、
    // 历史消息会被重复注入 HTML。
    messageDepth: Int = 0,
    onFork: () -> Unit,
    onRegenerate: () -> Unit,
    onImpersonate: (() -> Unit)? = null,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onUpdate: (MessageNode) -> Unit,
    onRequestMultiSelect: (() -> Unit)? = null,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onTranslate: ((UIMessage, Locale) -> Unit)? = null,
    onClearTranslation: (UIMessage) -> Unit = {},
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    /** 原生模式（NATIVE）传 false：不建 WebView，卡片按纯文本显示。 */
    renderCards: Boolean = true,
    /** 是否允许左右横滑切换分支（流式生成或多选模式下应禁用）。 */
    allowBranchSwipe: Boolean = true,
) {
    val message = node.messages[node.selectIndex]
    val policy = MessageRenderPolicy.forMessage(loading, renderCards, assistant?.frontendCardMode)
    val isStreamingMessage = policy.isStreaming
    val settings = LocalSettings.current.displaySetting
    val isGlass = LocalMaterialMode.current.isGlass
    val dark = LocalDarkMode.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val layoutStyle = settings.tavernLayoutStyle
    val chatFontFamily = LocalChatFontFamily.current ?: rememberChatFontFamily(settings)
    // 消息级实际 WebView 挂载计数器（由 TrackWebViewPresence 精确上报，完整覆盖原始与正则生成的 HTML 前端卡）
    val messageWebViewCounter = remember(node.id) { MessageWebViewPresenceCounter() }
    // 多分支左右横滑手势状态（仅 ASSISTANT 非流式、允许横滑、当前消息无 WebView 挂载且存在多分支时启用）
    val canSwipeBranch = allowBranchSwipe &&
        !messageWebViewCounter.hasWebView &&
        message.role == MessageRole.ASSISTANT &&
        !loading &&
        node.messages.size > 1
    val swipeOffsetX = remember(node.id) { Animatable(0f) }
    val swipeScope = rememberCoroutineScope()
    val swipeHaptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val latestNode by rememberUpdatedState(node)
    val latestOnUpdate by rememberUpdatedState(onUpdate)
    LaunchedEffect(canSwipeBranch) {
        if (!canSwipeBranch && swipeOffsetX.value != 0f) {
            swipeOffsetX.snapTo(0f)
        }
    }
    val branchSwipeModifier = if (canSwipeBranch) {
        val edgeExclusionPx = with(density) { 36.dp.toPx() }
        val maxOffsetPx = with(density) { 24.dp.toPx() }
        val boundaryMaxPx = with(density) { 10.dp.toPx() }
        val triggerThresholdPx = with(density) { 64.dp.toPx() }
        Modifier.pointerInput(node.id, isRtl, edgeExclusionPx, maxOffsetPx, boundaryMaxPx, triggerThresholdPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // 忽略左右边缘 36dp 内发起的滑动，放行给系统左右边缘返回手势与左侧抽屉
                if (down.position.x < edgeExclusionPx || down.position.x > size.width - edgeExclusionPx) {
                    return@awaitEachGesture
                }

                val touchSlop = viewConfiguration.touchSlop
                var totalDx = 0f
                var totalDy = 0f
                var lockedHorizontal = false
                var cancelled = false
                val pointerId = down.id

                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        if (event.changes.count { it.pressed } > 1) {
                            cancelled = true
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) break
                        if (change.isConsumed) {
                            cancelled = true
                            break
                        }

                        val delta = change.positionChange()
                        totalDx += delta.x
                        totalDy += delta.y

                        if (!lockedHorizontal) {
                            val absDx = abs(totalDx)
                            val absDy = abs(totalDy)
                            if (absDy > touchSlop && absDx <= absDy * 1.6f) {
                                // 判定为纵向滑动，直接放行给外层 LazyColumn
                                cancelled = true
                                break
                            }
                            if (absDx > touchSlop && absDx > absDy * 1.6f) {
                                lockedHorizontal = true
                            }
                        }

                        if (lockedHorizontal) {
                            change.consume()
                            val currentNode = latestNode
                            val count = currentNode.messages.size
                            val currentIdx = currentNode.selectIndex.coerceIn(0, (count - 1).coerceAtLeast(0))
                            val effectiveDx = if (isRtl) -totalDx else totalDx
                            val atBoundary = (effectiveDx > 0f && currentIdx <= 0) ||
                                (effectiveDx < 0f && currentIdx >= count - 1)
                            val damped = if (atBoundary) {
                                (totalDx * 0.10f).coerceIn(-boundaryMaxPx, boundaryMaxPx)
                            } else {
                                (totalDx * 0.28f).coerceIn(-maxOffsetPx, maxOffsetPx)
                            }
                            swipeScope.launch {
                                swipeOffsetX.snapTo(damped)
                            }
                        }
                    }

                    if (lockedHorizontal && !cancelled && !messageWebViewCounter.hasWebView && abs(totalDx) >= triggerThresholdPx) {
                        val currentNode = latestNode
                        val count = currentNode.messages.size
                        val currentIdx = currentNode.selectIndex.coerceIn(0, (count - 1).coerceAtLeast(0))
                        val effectiveDx = if (isRtl) -totalDx else totalDx
                        val nextIdx = if (effectiveDx < 0f) {
                            (currentIdx + 1).coerceAtMost(count - 1)
                        } else {
                            (currentIdx - 1).coerceAtLeast(0)
                        }
                        if (nextIdx != currentIdx) {
                            swipeHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnUpdate(currentNode.copy(selectIndex = nextIdx))
                        }
                    }
                } finally {
                    if (lockedHorizontal || swipeOffsetX.value != 0f) {
                        swipeScope.launch {
                            swipeOffsetX.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                            )
                        }
                    }
                }
            }
        }
    } else {
        Modifier
    }
    // Opus 5.5 长文阅读排版：液态玻璃酒馆模式下采用 16.5sp 正文 + 1.6 行高（约 26.4sp），阅读长楼层更舒展
    val textStyle = if (isGlass) {
        val baseSize = 16.5.sp * settings.fontSizeRatio
        LocalTextStyle.current.copy(
            fontSize = baseSize,
            lineHeight = baseSize * 1.6f,
            fontFamily = chatFontFamily,
        )
    } else {
        LocalTextStyle.current.copy(
            fontSize = LocalTextStyle.current.fontSize * settings.fontSizeRatio,
            lineHeight = LocalTextStyle.current.lineHeight * settings.fontSizeRatio,
            fontFamily = chatFontFamily,
        )
    }
    var showActionsSheet by remember { mutableStateOf(false) }
    var showSelectCopySheet by remember { mutableStateOf(false) }
    // 非最新楼层默认隐藏操作栏，点击或长按后浮出悬浮玻璃工具条（iOS context menu 思路）
    var revealFloatingActions by remember(node.id, lastMessage) { mutableStateOf(false) }
    val navController = LocalNavController.current
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val canShowActions = hasVisibleMessageActions(
        display = settings,
        role = message.role,
        hasBranches = node.messages.size > 1,
        hasImpersonate = onImpersonate != null,
        hasTranslate = onTranslate != null,
    )

    val showActions = canShowActions && if (lastMessage) {
        !loading
    } else if (isGlass) {
        revealFloatingActions && message.parts.isEmptyUIMessage().not()
    } else {
        message.parts.isEmptyUIMessage().not()
    }

    // CHAR 静态高可读“磨砂纸”材质（Opus 5.5 P0 #4：正文区绝不跑 AGSL 折射或色散，保障 120Hz 滚动与阅读舒适度）
    val staticCharBg = remember(dark, settings.assistantBubbleColor, settings.bubbleOpacity) {
        val custom = settings.assistantBubbleColor
        if (custom != null && custom == TRANSPARENT_BUBBLE_SENTINEL) {
            custom.toComposeColor()
        } else {
            val opacity = settings.bubbleOpacity.coerceIn(0f, 1f)
            custom?.toComposeColor()?.copy(alpha = opacity)
                ?: if (dark) Color(0xFF0E1424).copy(alpha = (opacity * 0.955f).coerceIn(0f, 1f))
                else Color.White.copy(alpha = opacity)
        }
    }
    val staticCharBorder = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
    val hasOpaqueAssistantBubble = settings.showAssistantBubble &&
        settings.assistantBubbleColor != null &&
        settings.assistantBubbleColor != TRANSPARENT_BUBBLE_SENTINEL &&
        settings.bubbleOpacity.coerceIn(0f, 1f) >= 0.45f
    val assistantSurfaceDark = if (hasOpaqueAssistantBubble) {
        settings.assistantBubbleColor!!.toComposeColor().luminance() <= 0.5f
    } else {
        dark
    }
    val assistantContentColor = settings.globalTextColor?.toComposeColor()?.readableText(assistantSurfaceDark)
        ?: if (settings.showAssistantBubble &&
            settings.assistantBubbleColor != null &&
            settings.assistantBubbleColor != TRANSPARENT_BUBBLE_SENTINEL
        ) {
            if (settings.assistantBubbleColor.toComposeColor().luminance() > 0.5f) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
        } else {
            MaterialTheme.colorScheme.onSurface
        }

    CompositionLocalProvider(
        LocalMessageWebViewPresence provides messageWebViewCounter,
        LocalMessageRenderPolicy provides policy,
    ) {
    if (isGlass && message.role == MessageRole.ASSISTANT &&
        (!message.parts.isEmptyUIMessage() || (!isStreamingMessage && message.finishReason.finishWarning() != null))
    ) {
        val showTheaterPortrait = settings.theaterPortraitAvatar &&
            settings.showModelIcon &&
            (floorNumber <= 1 || isSpeakerChange) &&
            layoutStyle != TavernLayoutStyle.WHISPER
        val timeText = remember(message.createdAt) {
            runCatching {
                val dt = message.createdAt.toJavaLocalDateTime()
                "%02d-%02d %02d:%02d".format(dt.monthValue, dt.dayOfMonth, dt.hour, dt.minute)
            }.getOrDefault("")
        }
        val bottomBarVisible = lastMessage && !loading && canShowActions
        val showHeaderTime = settings.showDateTimeInMessage && !settings.hideMessageTimeButton && !bottomBarVisible
        val showHeaderBranch = node.messages.size > 1 && !settings.hideMessageBranchButton && !bottomBarVisible
        val useAssistantAvatar = settings.useAssistantAvatar || assistant?.useAssistantAvatar == true
        val displayName = message.name?.takeIf { it.isNotBlank() }
            ?: if (useAssistantAvatar && assistant != null) {
                assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }
            } else {
                model?.displayName ?: assistant?.name?.ifBlank { null }
                    ?: stringResource(R.string.assistant_page_default_assistant)
            }

        Column(
            modifier = modifier
                .fillMaxWidth()
                .then(branchSwipeModifier)
                .graphicsLayer {
                    translationX = swipeOffsetX.value
                },
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (layoutStyle == TavernLayoutStyle.WHISPER) {
                // Whisper 书卷流：无外框连续轻小说排版 + 极细分隔线
                if (floorNumber > 1) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        thickness = 0.5.dp,
                        color = staticCharBorder,
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { if (!lastMessage && canShowActions) revealFloatingActions = !revealFloatingActions },
                            onLongClick = { if (canShowActions) revealFloatingActions = true },
                        )
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EchoCardHeaderRow(
                        displayName = displayName,
                        timeText = timeText,
                        floorNumber = if (hideFloorNumber) 0 else floorNumber,
                        node = node,
                        model = model,
                        assistant = assistant,
                        useAssistantAvatar = useAssistantAvatar,
                        loading = loading,
                        showAvatar = settings.showModelIcon,
                        showModelName = settings.showModelName,
                        showTime = showHeaderTime,
                        showBranch = showHeaderBranch,
                        globalTextColor = settings.globalTextColor,
                        onUpdate = onUpdate,
                    )
                    CompositionLocalProvider(
                        LocalTextStyle provides textStyle,
                        LocalWorkspaceId provides assistant?.workspaceId?.toString(),
                    ) {
                        MessagePartsBlock(
                            assistant = assistant,
                            extraModeInjectionIds = extraModeInjectionIds,
                            extraLorebookIds = extraLorebookIds,
                            messageDepth = messageDepth,
                            floorNumber = floorNumber,
                            role = message.role,
                            parts = message.parts,
                            annotations = message.annotations,
                            loading = loading,
                            isStreamingMessage = isStreamingMessage,
                            model = model,
                            onToolApproval = onToolApproval,
                            onToolAnswer = onToolAnswer,
                            onUserMessageClick = null,
                            renderCards = policy.renderCards,
                            messageKey = node.id.toString(),
                            suppressInnerAssistantCard = true,
                        )
                        FinishReasonNotice(message, isStreamingMessage)
                        message.translation?.let { translation ->
                            CollapsibleTranslationText(content = translation, onClickCitation = {})
                        }
                    }
                    // Whisper 书卷流最新楼层补回操作栏，与 Echo / Ripple 对齐
                    if (bottomBarVisible) {
                        ChatMessageActionButtons(
                            message = message,
                            onRegenerate = onRegenerate,
                            onImpersonate = onImpersonate,
                            node = node,
                            onUpdate = onUpdate,
                            onOpenActionSheet = { showActionsSheet = true },
                            onTranslate = onTranslate,
                            onClearTranslation = onClearTranslation,
                        )
                    }
                    EditedFilesList(parts = message.parts, assistant = assistant)
                    ProvideTextStyle(textStyle) { ChatMessageNerdLine(message = message) }
                }
            } else {
                // Echo 卡片头饰（默认全宽）或 Ripple 错落对话卡
                val showBubble = settings.showAssistantBubble
                val cardCornerRadius = settings.bubbleCornerRadius.coerceAtLeast(0f)
                val cardShape = RoundedCornerShape(cardCornerRadius.dp)
                val hasCustomBubbleBorder = settings.bubbleBorderColor != null && settings.bubbleBorderWidth > 0f
                val assistantCard: AssistantCardContent = { first, last, content ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (isStreamingMessage) Modifier else Modifier.animateContentSize())
                            .then(
                                if (showBubble) {
                                    Modifier.themeBubbleBorder(
                                        color = settings.bubbleBorderColor,
                                        width = settings.bubbleBorderWidth,
                                        shadowColor = settings.bubbleShadowColor,
                                        shadowWidth = settings.bubbleShadowWidth,
                                        cornerRadius = cardCornerRadius,
                                    )
                                } else Modifier
                            )
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { if (!lastMessage && canShowActions) revealFloatingActions = !revealFloatingActions },
                                onLongClick = { if (canShowActions) revealFloatingActions = true },
                            ),
                        shape = cardShape,
                        color = if (showBubble) staticCharBg else Color.Transparent,
                        contentColor = assistantContentColor,
                        border = when {
                            !showBubble -> null
                            hasCustomBubbleBorder -> null
                            else -> BorderStroke(0.5.dp, staticCharBorder)
                        },
                    ) {
                        Box {
                            if (showBubble) {
                                BubbleBackgroundImage(
                                    path = settings.assistantBubbleImagePath,
                                    overlayColor = if (settings.bubbleImageOverlayEnabled) {
                                        customBubbleColor(
                                            custom = settings.assistantBubbleColor,
                                            fallback = if (dark) Color(0xFF0E1424) else Color.White,
                                            alpha = 0.55f,
                                        )
                                    } else null,
                                    contentScale = bubbleContentScale(settings.bubbleBackgroundSize),
                                    modifier = Modifier.matchParentSize(),
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = if (showBubble) 18.dp else 6.dp,
                                        end = if (showBubble) 18.dp else 6.dp,
                                        top = if (first && showTheaterPortrait) 34.dp else if (showBubble) 12.dp else 4.dp,
                                        bottom = if (showBubble) 14.dp else 6.dp,
                                    ),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (first && showTheaterPortrait) {
                                    // Charites 剧场居中头栏
                                    val showTheaterMeta = (showHeaderTime && timeText.isNotBlank()) ||
                                        (floorNumber > 0 && !hideFloorNumber) ||
                                        showHeaderBranch
                                    if (settings.showModelName || showTheaterMeta) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            if (settings.showModelName) {
                                                Text(
                                                    text = displayName,
                                                    style = MaterialTheme.typography.titleSmall.copy(
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                    ),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            if (showTheaterMeta) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    if (showHeaderTime && timeText.isNotBlank()) {
                                                        Text(
                                                            text = timeText,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = (settings.globalTextColor?.toComposeColor()?.readableText(dark)
                                                                ?: MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.72f),
                                                        )
                                                    }
                                                    if (floorNumber > 0 && !hideFloorNumber) {
                                                        Text(
                                                            text = "#$floorNumber",
                                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                            color = (settings.globalTextColor?.toComposeColor()?.readableText(dark)
                                                                ?: MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.48f),
                                                        )
                                                    }
                                                    if (showHeaderBranch) {
                                                        Box(modifier = Modifier.vibrancyFill(CircleShape)) {
                                                            ChatMessageBranchSelector(node = node, onUpdate = onUpdate)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else if (first) {
                                    EchoCardHeaderRow(
                                        displayName = displayName,
                                        timeText = timeText,
                                        floorNumber = if (hideFloorNumber) 0 else floorNumber,
                                        node = node,
                                        model = model,
                                        assistant = assistant,
                                        useAssistantAvatar = useAssistantAvatar,
                                        loading = loading,
                                        showAvatar = settings.showModelIcon,
                                        showModelName = settings.showModelName,
                                        showTime = showHeaderTime,
                                        showBranch = showHeaderBranch,
                                        globalTextColor = settings.globalTextColor,
                                        onUpdate = onUpdate,
                                    )
                                }

                                // Opus 5.5：确保名字行与正文间距清晰舒展（8dp+）
                                if (first) Spacer(modifier = Modifier.height(2.dp))

                                CompositionLocalProvider(
                                    LocalTextStyle provides textStyle,
                                    LocalWorkspaceId provides assistant?.workspaceId?.toString(),
                                ) {
                                    content()
                                    if (last) {
                                        FinishReasonNotice(message, isStreamingMessage)
                                        message.translation?.let { translation ->
                                            CollapsibleTranslationText(content = translation, onClickCitation = {})
                                        }
                                    }
                                }

                                // 最新楼层：低调常驻卡片底部操作行
                                if (last && bottomBarVisible) {
                                    ChatMessageActionButtons(
                                        message = message,
                                        onRegenerate = onRegenerate,
                                        onImpersonate = onImpersonate,
                                        node = node,
                                        onUpdate = onUpdate,
                                        onOpenActionSheet = { showActionsSheet = true },
                                        onTranslate = onTranslate,
                                        onClearTranslation = onClearTranslation,
                                    )
                                }

                                if (last) {
                                    EditedFilesList(parts = message.parts, assistant = assistant)
                                    ProvideTextStyle(textStyle) { ChatMessageNerdLine(message = message) }
                                }
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (layoutStyle == TavernLayoutStyle.RIPPLE) Modifier.padding(end = 36.dp) else Modifier)
                        .then(if (showTheaterPortrait) Modifier.padding(top = 28.dp) else Modifier),
                ) {
                    MessagePartsBlock(
                        assistant = assistant,
                        extraModeInjectionIds = extraModeInjectionIds,
                        extraLorebookIds = extraLorebookIds,
                        messageDepth = messageDepth,
                        floorNumber = floorNumber,
                        role = message.role,
                        parts = message.parts,
                        annotations = message.annotations,
                        loading = loading,
                        isStreamingMessage = isStreamingMessage,
                        model = model,
                        onToolApproval = onToolApproval,
                        onToolAnswer = onToolAnswer,
                        renderCards = policy.renderCards,
                        messageKey = node.id.toString(),
                        suppressInnerAssistantCard = true,
                        assistantCard = assistantCard,
                    )

                    // Charites 56dp 剧场大头像：居中浮叠在卡片上沿一半（遵守 showModelIcon、circleAvatar 与酒馆头像框）
                    if (showTheaterPortrait) {
                        val portraitShape = rememberAvatarShape(loading)
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .offset(y = (-28).dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            FramedAvatar(
                                frameUrl = settings.themeIcons.avatarFrame(forUser = false),
                                frameScale = settings.themeIcons.avatarFrameScale,
                                avatarSize = 56.dp,
                                overflowOutside = true,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(portraitShape)
                                        .border(1.5.dp, Color.White.copy(alpha = if (dark) 0.28f else 0.78f), portraitShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (useAssistantAvatar && assistant != null) {
                                        UIAvatar(
                                            name = displayName,
                                            value = assistant.avatar,
                                            modifier = Modifier.size(56.dp),
                                            loading = loading,
                                            shape = portraitShape,
                                        )
                                    } else if (model != null) {
                                        AutoAIIcon(
                                            name = model.modelId,
                                            modifier = Modifier.size(56.dp),
                                            loading = loading,
                                        )
                                    } else {
                                        UIAvatar(
                                            name = displayName,
                                            value = Avatar.Dummy,
                                            modifier = Modifier.size(56.dp),
                                            loading = loading,
                                            shape = portraitShape,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 历史楼层点击/长按浮出的 L0 液态玻璃工具条（iOS context menu 思路）
            val motionScheme = MaterialTheme.motionScheme
            AnimatedVisibility(
                visible = !lastMessage && revealFloatingActions && canShowActions,
                enter = slideInVertically(motionScheme.defaultSpatialSpec()) { -it / 3 } + fadeIn(),
                exit = slideOutVertically(motionScheme.fastSpatialSpec()) { -it / 3 } + fadeOut(),
            ) {
                Box(
                    modifier = Modifier
                        .iosLiquidGlass(
                            shape = RoundedCornerShape(22.dp),
                            tier = GlassTier.L0_CHROME,
                            elevated = true,
                            smoothing = 0f,
                            blurRadius = 22.dp,
                        )
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Column {
                        ChatMessageActionButtons(
                            message = message,
                            onRegenerate = onRegenerate,
                            onImpersonate = onImpersonate,
                            node = node,
                            onUpdate = onUpdate,
                            onOpenActionSheet = {
                                revealFloatingActions = false
                                showActionsSheet = true
                            },
                            onTranslate = onTranslate,
                            onClearTranslation = onClearTranslation,
                        )
                    }
                }
            }
        }
    } else {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(branchSwipeModifier)
            .graphicsLayer {
                translationX = swipeOffsetX.value
            },
        horizontalAlignment = if (message.role == MessageRole.USER) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 液态玻璃模式下默认隐藏 USER 头像行以保持紧凑胶囊；
        // 若用户显式开启 showUserAvatar 或消息携带自定义 /send name=，则正常展示 ChatMessageUserAvatar。
        val showHeaderAvatarRow = !message.parts.isEmptyUIMessage() && (
            !(isGlass && message.role == MessageRole.USER) ||
                settings.showUserAvatar ||
                !message.name.isNullOrBlank()
        )
        if (showHeaderAvatarRow) {
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                ChatMessageAssistantAvatar(
                    message = message,
                    model = model,
                    assistant = assistant,
                    loading = loading,
                    modifier = Modifier.weight(1f)
                )
                ChatMessageUserAvatar(
                    message = message,
                    avatar = settings.userAvatar,
                    nickname = settings.userNickname,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        CompositionLocalProvider(
            LocalTextStyle provides textStyle,
            LocalWorkspaceId provides assistant?.workspaceId?.toString(),
        ) {
            MessagePartsBlock(
                assistant = assistant,
                extraModeInjectionIds = extraModeInjectionIds,
                extraLorebookIds = extraLorebookIds,
                messageDepth = messageDepth,
                role = message.role,
                parts = message.parts,
                annotations = message.annotations,
                loading = loading,
                isStreamingMessage = isStreamingMessage,
                model = model,
                onToolApproval = onToolApproval,
                onToolAnswer = onToolAnswer,
                onUserMessageClick = if (message.role == MessageRole.USER) onEdit else null,
                userActionsToggle = if (isGlass && message.role == MessageRole.USER &&
                    !settings.hideAllMessageActionBar &&
                    ((!lastMessage && canShowActions) || !settings.hideMessageTimeButton)
                ) {
                    {
                        IconToggleButton(
                            checked = revealFloatingActions,
                            onCheckedChange = { revealFloatingActions = it },
                        ) {
                            Icon(
                                imageVector = if (revealFloatingActions) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01,
                                contentDescription = stringResource(
                                    if (revealFloatingActions) R.string.slash_ui_collapse else R.string.slash_ui_expand
                                ) + " · " + stringResource(R.string.more_options),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else null,
                renderCards = policy.renderCards,
                messageKey = node.id.toString(),
            )

            FinishReasonNotice(message, isStreamingMessage)
            message.translation?.let { translation ->
                CollapsibleTranslationText(
                    content = translation,
                    onClickCitation = {}
                )
            }
        }

        // USER 消息展开时顺带露出静默楼层号与时间（类似 iMessage）
        if (isGlass && message.role == MessageRole.USER && revealFloatingActions && !settings.hideAllMessageActionBar && !settings.hideMessageTimeButton) {
            val timeText = remember(message.createdAt) {
                runCatching { message.createdAt.toJavaLocalDateTime().toMessageTimeString() }.getOrDefault("")
            }
            Text(
                text = buildString {
                    if (floorNumber > 0) append("#$floorNumber")
                    if (floorNumber > 0 && timeText.isNotBlank()) append(" · ")
                    append(timeText)
                },
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.padding(end = 6.dp),
            )
        }

        val motionScheme = MaterialTheme.motionScheme
        AnimatedVisibility(
            visible = showActions,
            enter = slideInVertically(motionScheme.defaultSpatialSpec()) { it / 2 } +
                fadeIn(motionScheme.defaultEffectsSpec()),
            exit = slideOutVertically(motionScheme.fastSpatialSpec()) { it / 2 } +
                fadeOut(motionScheme.fastEffectsSpec())
        ) {
            Box(
                modifier = if (isGlass && !lastMessage) {
                    Modifier
                        .iosLiquidGlass(
                            shape = RoundedCornerShape(22.dp),
                            tier = GlassTier.L0_CHROME,
                            elevated = true,
                            smoothing = 0f,
                            blurRadius = 22.dp,
                        )
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                } else Modifier
            ) {
                Column(
                    modifier = Modifier.animateContentSize()
                ) {
                    ChatMessageActionButtons(
                        message = message,
                        onRegenerate = onRegenerate,
                        onImpersonate = onImpersonate,
                        node = node,
                        onUpdate = onUpdate,
                        onOpenActionSheet = {
                            revealFloatingActions = false
                            showActionsSheet = true
                        },
                        onTranslate = onTranslate,
                        onClearTranslation = onClearTranslation
                    )
                }
            }
        }

        EditedFilesList(
            parts = message.parts,
            assistant = assistant,
        )

        ProvideTextStyle(textStyle) {
            ChatMessageNerdLine(message = message)
        }

    }
    }
    }
    if (showActionsSheet) {
        ChatMessageActionsSheet(
            message = message,
            onEdit = onEdit,
            onDelete = onDelete,
            onShare = onShare,
            onFork = onFork,
            model = model,
            onMultiSelect = onRequestMultiSelect,
            onSelectAndCopy = {
                showSelectCopySheet = true
            },
            isFavorite = isFavorite,
            onToggleFavorite = onToggleFavorite,
            onWebViewPreview = if (!policy.allowWebView) null else fun() {
                val textContent = message.parts
                    .filterIsInstance<UIMessagePart.Text>()
                    .joinToString("\n\n") { it.text }
                    .trim()
                if (textContent.isNotBlank()) {
                    val htmlContent = buildMarkdownPreviewHtml(
                        context = context,
                        markdown = textContent,
                        colorScheme = colorScheme
                    )
                    val contentId = WebViewContentCache.store(context.cacheDir, htmlContent)
                    navController.navigate(Screen.WebView(contentId = contentId))
                }
            },
            onDismissRequest = {
                showActionsSheet = false
            }
        )
    }

    if (showSelectCopySheet) {
        ChatMessageCopySheet(
            message = message,
            onDismissRequest = {
                showSelectCopySheet = false
            }
        )
    }
}

private fun hasVisibleMessageActions(
    display: DisplaySetting,
    role: MessageRole,
    hasBranches: Boolean,
    hasImpersonate: Boolean,
    hasTranslate: Boolean,
): Boolean {
    if (display.hideAllMessageActionBar) return false
    if (!display.hideMessageCopyButton) return true
    if (!display.hideMessageRegenerateButton) return true
    if (role == MessageRole.ASSISTANT) {
        if (!display.hideMessageTtsButton) return true
        if (hasImpersonate && !display.hideMessageImpersonateButton) return true
        if (hasTranslate && !display.hideMessageTranslateButton) return true
    }
    if (!display.hideMessageMoreButton) return true
    if (hasBranches && !display.hideMessageBranchButton) return true
    if (display.showDateTimeInMessage && !display.hideMessageTimeButton) return true
    return false
}

@Composable
private fun EchoCardHeaderRow(
    displayName: String,
    timeText: String,
    floorNumber: Int,
    node: MessageNode,
    model: Model?,
    assistant: Assistant?,
    useAssistantAvatar: Boolean,
    loading: Boolean,
    showAvatar: Boolean,
    showModelName: Boolean = true,
    showTime: Boolean = false,
    showBranch: Boolean = true,
    globalTextColor: Long? = null,
    onUpdate: (MessageNode) -> Unit,
) {
    val hasAvatar = showAvatar && ((useAssistantAvatar && assistant != null) || model != null)
    val hasTime = showTime && timeText.isNotBlank()
    val hasBranch = showBranch && node.messages.size > 1
    if (!hasAvatar && !showModelName && !hasTime && !hasBranch && floorNumber <= 0) return

    val darkHeader = LocalDarkMode.current
    val metaColor = globalTextColor?.toComposeColor()?.readableText(darkHeader)?.copy(alpha = 0.52f)
        ?: if (darkHeader) Color(0xFFEBEBF5).copy(alpha = 0.48f) else Color(0xFF3C3C43).copy(alpha = 0.45f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 34.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showAvatar) {
            val themeIcons = LocalSettings.current.displaySetting.themeIcons
            if (useAssistantAvatar && assistant != null) {
                FramedAvatar(
                    frameUrl = themeIcons.avatarFrame(forUser = false),
                    frameScale = themeIcons.avatarFrameScale,
                ) {
                    UIAvatar(
                        name = displayName,
                        modifier = Modifier.size(28.dp),
                        value = assistant.avatar,
                        loading = loading,
                    )
                }
            } else if (model != null) {
                FramedAvatar(
                    frameUrl = themeIcons.avatarFrame(forUser = false),
                    frameScale = themeIcons.avatarFrameScale,
                ) {
                    AutoAIIcon(
                        name = model.modelId,
                        modifier = Modifier.size(28.dp),
                        loading = loading,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showModelName) {
                Text(
                    text = displayName,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasTime) {
                Text(
                    text = if (showModelName) "· $timeText" else timeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        fontFeatureSettings = "tnum",
                    ),
                    color = metaColor,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (hasBranch) {
            Box(modifier = Modifier.vibrancyFill(CircleShape)) {
                ChatMessageBranchSelector(node = node, onUpdate = onUpdate)
            }
        }
        if (floorNumber > 0) {
            Text(
                text = "#$floorNumber",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.5.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = metaColor,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

// 思考链折叠时默认保留的尾部步骤数
private const val COLLAPSED_VISIBLE_STEPS = 2

internal typealias AssistantCardContent = @Composable (first: Boolean, last: Boolean, content: @Composable () -> Unit) -> Unit

@OptIn(FlowPreview::class)
@Composable
internal fun MessagePartsBlock(
    assistant: Assistant?,
    extraModeInjectionIds: Set<Uuid> = emptySet(),
    extraLorebookIds: Set<Uuid> = emptySet(),
    messageDepth: Int,
    floorNumber: Int = 0,
    role: MessageRole,
    model: Model?,
    parts: List<UIMessagePart>,
    annotations: List<UIMessageAnnotation>,
    loading: Boolean,
    // 仅当这条消息本身还在生成时为 true，历史消息恒为 false
    isStreamingMessage: Boolean = loading,
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    onUserMessageClick: (() -> Unit)? = null,
    userActionsToggle: (@Composable () -> Unit)? = null,
    messageKey: String = "",
    renderCards: Boolean = true,
    suppressInnerAssistantCard: Boolean = false,
    assistantCard: AssistantCardContent? = null,
) {
    val context = LocalContext.current
    // 消息输出HapticFeedback
    val hapticFeedback = LocalHapticFeedback.current
    val settings = LocalSettings.current
    val partsState by rememberUpdatedState(parts)

    val handleClickCitation: (String) -> Unit = remember {
        handler@{ citationId ->
            partsState.forEach { part ->
                if (part is UIMessagePart.Tool && part.toolName == "search_web" && part.isExecuted) {
                    val outputText = part.output.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }
                    val items =
                        runCatching { JsonInstant.parseToJsonElement(outputText).jsonObject["items"]?.jsonArray }.getOrNull()
                            ?: return@forEach
                    items.forEach { item ->
                        val id = item.jsonObject["id"]?.jsonPrimitive?.content ?: return@forEach
                        val url = item.jsonObject["url"]?.jsonPrimitive?.content ?: return@forEach
                        if (citationId == id) {
                            context.openUrl(url)
                            return@handler
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(settings.displaySetting) {
        snapshotFlow { partsState }
            .debounce(50.milliseconds)
            .collect { parts ->
                if (parts.isNotEmpty() && loading && settings.displaySetting.enableMessageGenerationHapticEffect) {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                }
            }
    }

    // Render parts in original order (group thinking/tool as chain-of-thought)
    val thoughtSettings = settings.displaySetting.customThought
    val groupedParts = remember(parts, settings.displaySetting.hideNativeReasoning, thoughtSettings, role, isStreamingMessage) {
        parts.groupMessageParts(
            isStreaming = isStreamingMessage,
            hideNativeReasoning = settings.displaySetting.hideNativeReasoning,
            customThought = if (role == MessageRole.ASSISTANT) thoughtSettings
                else me.rerere.rikkahub.data.model.CustomThoughtSettings(),
        )
    }

    // 三源合并的 ST 正则（全局 + 预设内嵌 + 卡内嵌）：显示层在此统一收口
    val stRegexScripts = remember(
        assistant?.id,
        assistant?.regexesEnabled,
        assistant?.modeInjectionIds,
        assistant?.lorebookIds,
        settings.lorebooks,
        extraLorebookIds,
        settings.regexGroups,
        settings.huadengSettings.enableConversationPromptBinding,
        assistant?.regexes,
        assistant?.tavernData,
        me.rerere.rikkahub.plugin.runtime.PluginRegexRegistry.regexesFor(assistant?.id),
        settings.modeInjections,
        settings.huadengSettings.tavernPresets,
        extraModeInjectionIds,
    ) {
        mergeActiveRegexScripts(settings, assistant, extraModeInjectionIds, conversationLorebookIds = extraLorebookIds)
    }
    val stUserName = remember(assistant?.id, settings.personas, settings.activePersonaId, settings.displaySetting.userNickname) {
        settings.resolveEffectivePersona(assistant?.id)?.name?.takeIf { it.isNotBlank() }
            ?: settings.displaySetting.userNickname.ifBlank { "User" }
    }
    val toggleAnchor = if (userActionsToggle != null) {
        remember(groupedParts) {
            groupedParts.lastOrNull { block ->
                val text = (block as? MessagePartBlock.ContentBlock)?.part as? UIMessagePart.Text
                text != null && extractVideoCallArchiveSessionId(text.text) == null
            }
        }
    } else null
    // 按原始文本块做一次显示正则和 HUD 解析，再决定气泡边界。引用、触感与操作仍共享整条消息。
    val split = settings.displaySetting.shouldSplitAssistantBubble(
        role = role,
        hasBubble = assistantCard != null || !suppressInnerAssistantCard,
    )
    val textByIndex = mutableMapOf<Int, List<ParsedTavernHudMessage>>()
    if (role != MessageRole.USER) {
        groupedParts.fastForEach { block ->
            if (block !is MessagePartBlock.ContentBlock) return@fastForEach
            val part = block.part as? UIMessagePart.Text ?: return@fastForEach
            key(block.index) {
                if (remember(part.text) { extractVideoCallArchiveSessionId(part.text) } == null) {
                    val displayContent = displayStRegexedText(
                        raw = part.text,
                        scripts = stRegexScripts,
                        assistant = assistant,
                        scope = AssistantAffectScope.ASSISTANT,
                        placement = RegexPlacement.AI_OUTPUT,
                        depth = messageDepth,
                        userName = stUserName,
                        isStreaming = isStreamingMessage,
                    )
                    val enableHud = settings.displaySetting.enableNativeTavernHud
                    textByIndex[block.index] = remember(displayContent, isStreamingMessage, enableHud, split) {
                        val hud = if (enableHud) TavernNativeHudParser.parse(displayContent, isStreamingMessage) else null
                        val body = hud ?: ParsedTavernHudMessage(null, displayContent, null)
                        if (split) body.paragraphs(isStreamingMessage) else listOf(body)
                    }
                }
            }
        }
    }
    val bubbles = remember(groupedParts, textByIndex, split) { groupMessageBubbles(groupedParts, textByIndex, split) }
    // 折叠状态属于消息中的每一段自定义思考。隐藏原生推理或重新分泡时，渲染位置会变化。
    val expandedThoughts = if (thoughtSettings.enabled) {
        val count = groupedParts.count { it is MessagePartBlock.CustomThoughtBlock }
        List(count) { remember(messageKey, thoughtSettings) { mutableStateOf(false) } }
    } else emptyList()
    val renderPart: @Composable (BubblePart) -> Unit = { item ->
        val block = item.block
        when (block) {
            is MessagePartBlock.CustomThoughtBlock -> key("custom-thought", block.index) {
                CustomThoughtCard(text = block.text, loading = block.streaming, expandedState = expandedThoughts[block.index])
            }
            is MessagePartBlock.ThinkingBlock -> {
                if (block.steps.isNotEmpty()) {
                    val isReasoningOnlyBlock = block.steps.fastAll { it is ThinkingStep.ReasoningStep }
                    // 等待审批的工具不能折叠起来，否则用户看不到审批按钮，这一轮会一直卡在等待审批
                    val firstPendingIndex = block.steps.indexOfFirst { it is ThinkingStep.ToolStep && it.tool.isPending }
                    val collapsedVisibleCount = if (firstPendingIndex == -1) {
                        COLLAPSED_VISIBLE_STEPS
                    } else {
                        maxOf(COLLAPSED_VISIBLE_STEPS, block.steps.size - firstPendingIndex)
                    }
                    ChainOfThought(
                        modifier = if (isStreamingMessage) Modifier else Modifier.animateContentSize(),
                        steps = block.steps,
                        collapsedVisibleCount = collapsedVisibleCount,
                        collapsedAdaptiveWidth = isReasoningOnlyBlock,
                        cardColors = CardDefaults.cardColors(
                            containerColor = customBubbleColor(
                                custom = settings.displaySetting.thinkingBubbleColor,
                                fallback = MaterialTheme.colorScheme.surfaceContainerHigh,
                                alpha = settings.displaySetting.bubbleOpacity,
                            ),
                        ),
                    ) { step ->
                        when (step) {
                            is ThinkingStep.ReasoningStep -> {
                                key(step.reasoning.createdAt) {
                                    ChatMessageReasoningStep(
                                        reasoning = step.reasoning,
                                        extraModeInjectionIds = extraModeInjectionIds,
                                        extraLorebookIds = extraLorebookIds,
                                        model = model,
                                        assistant = assistant,
                                        collapsedAdaptiveWidth = isReasoningOnlyBlock,
                                    )
                                }
                            }

                            is ThinkingStep.ToolStep -> {
                                key(step.tool.toolCallId.ifBlank { step.hashCode().toString() }) {
                                    ChatMessageToolStep(
                                        tool = step.tool,
                                        loading = loading && !step.tool.isExecuted,
                                        assistant = assistant,
                                        onToolApproval = onToolApproval,
                                        onToolAnswer = onToolAnswer,
                                    )
                                }
                            }

                            is ThinkingStep.ServerToolStep -> {
                                key(step.tool.toolCallId.ifBlank { step.hashCode().toString() }) {
                                    ChatMessageServerToolStep(tool = step.tool)
                                }
                            }
                        }
                    }
                }
            }

            is MessagePartBlock.ChartBlock -> key(block.index) {
                val spec = remember(block.tool.input) { ChartSpec.fromJson(block.tool.inputAsJson()) }
                spec?.let { ChartCard(spec = it) }
            }

            is MessagePartBlock.ContentBlock -> key(block.index) {
                when (val part = block.part) {
                    is UIMessagePart.Text -> {
                        val textContent = @Composable {
                            if (role == MessageRole.USER) {
                                val materialMode = LocalMaterialMode.current
                                val editLabel = stringResource(R.string.edit)
                                val isGlassBubble = materialMode.isGlass
                                val userBubbleColor = customBubbleColor(
                                    custom = settings.displaySetting.userBubbleColor,
                                    fallback = MaterialTheme.colorScheme.primaryContainer,
                                    alpha = settings.displaySetting.bubbleOpacity,
                                )
                                // Opus 5.5：液态玻璃模式下 USER 短消息采用右对齐实色 accent 小胶囊（≤80% 宽、不跑 AGSL 折射）
                                val glassUserFill = customBubbleColor(
                                    custom = settings.displaySetting.userBubbleColor,
                                    fallback = MaterialTheme.colorScheme.primary,
                                    alpha = settings.displaySetting.bubbleOpacity.coerceIn(0f, 1f),
                                )
                                val customUserBubble = settings.displaySetting.userBubbleColor
                                val userAlpha = settings.displaySetting.bubbleOpacity.coerceIn(0f, 1f)
                                val glassUserTextColor = when {
                                    customUserBubble == TRANSPARENT_BUBBLE_SENTINEL || userAlpha < 0.45f ->
                                        settings.displaySetting.globalTextColor?.toComposeColor()?.readableText(LocalDarkMode.current)
                                            ?: MaterialTheme.colorScheme.onSurface
                                    customUserBubble == null -> MaterialTheme.colorScheme.onPrimary
                                    else -> if (customUserBubble.toComposeColor().luminance() > 0.5f) {
                                        Color.Black
                                    } else {
                                        Color.White
                                    }
                                }
                                val flatUserTextColor = when {
                                    customUserBubble != null && customUserBubble != TRANSPARENT_BUBBLE_SENTINEL ->
                                        if (customUserBubble.toComposeColor().luminance() > 0.5f) Color.Black else Color.White
                                    else -> settings.displaySetting.globalTextColor?.toComposeColor()?.readableText(LocalDarkMode.current)
                                        ?: MaterialTheme.colorScheme.onSurface
                                }
                                Surface(
                                    modifier = Modifier
                                        .padding(start = if (isGlassBubble) 56.dp else 24.dp)
                                        .semantics { onClick(label = editLabel, action = null) }
                                        .then(if (isStreamingMessage) Modifier else Modifier.animateContentSize())
                                        .themeBubbleBorder(
                                            color = settings.displaySetting.bubbleBorderColor,
                                            width = settings.displaySetting.bubbleBorderWidth,
                                            shadowColor = settings.displaySetting.bubbleShadowColor,
                                            shadowWidth = settings.displaySetting.bubbleShadowWidth,
                                            cornerRadius = settings.displaySetting.bubbleCornerRadius,
                                        ),
                                    shape = RoundedCornerShape(settings.displaySetting.bubbleCornerRadius.dp),
                                    color = when {
                                        isGlassBubble -> glassUserFill
                                        materialMode.isTranslucent -> userBubbleColor.copy(alpha = userBubbleColor.alpha * 0.72f)
                                        else -> userBubbleColor
                                    },
                                    contentColor = if (isGlassBubble) glassUserTextColor else flatUserTextColor,
                                    onClick = { onUserMessageClick?.invoke() },
                                ) {
                                    Box {
                                        BubbleBackgroundImage(
                                            path = settings.displaySetting.userBubbleImagePath,
                                            overlayColor = if (settings.displaySetting.bubbleImageOverlayEnabled) {
                                                customBubbleColor(
                                                    custom = settings.displaySetting.userBubbleColor,
                                                    fallback = MaterialTheme.colorScheme.primaryContainer,
                                                    alpha = 0.55f,
                                                )
                                            } else null,
                                            contentScale = bubbleContentScale(
                                                settings.displaySetting.bubbleBackgroundSize
                                            ),
                                            modifier = Modifier.matchParentSize(),
                                        )
                                        if (!isGlassBubble && materialMode.isTranslucent) {
                                            Box(
                                                modifier = Modifier
                                                    .matchParentSize()
                                                    .liquidGlassHighlight(
                                                        intensity = 0.6f,
                                                        shape = RoundedCornerShape(settings.displaySetting.bubbleCornerRadius.dp),
                                                    )
                                            )
                                        }
                                        Column(
                                            modifier = Modifier.padding(
                                                horizontal = if (isGlassBubble) 14.dp else 8.dp,
                                                vertical = if (isGlassBubble) 10.dp else 8.dp,
                                            )
                                        ) {
                                            MarkdownBlock(
                                                content = displayStRegexedText(
                                                    raw = part.text,
                                                    scripts = stRegexScripts,
                                                    assistant = assistant,
                                                    scope = AssistantAffectScope.USER,
                                                    placement = RegexPlacement.USER_INPUT,
                                                    depth = messageDepth,
                                                    userName = stUserName,
                                                    isStreaming = isStreamingMessage,
                                                ),
                                                onClickCitation = handleClickCitation,
                                                renderCards = renderCards,
                                                messageKey = messageKey,
                                                textBlockIndex = block.index,
                                                // 生成中的半截 HTML 不交给 WebView，
                                                // 否则会渲染出残缺网页、观感像卡死
                                                isStreaming = isStreamingMessage,
                                            )
                                        }
                                    }
                                }
                            } else {
                                val innerCard = settings.displaySetting.showAssistantBubble && !suppressInnerAssistantCard
                                val assistantContent = @Composable {
                                    // 视频存档在选择容器外单独渲染，其余文本块已经完成显示转换。
                                    val paragraph = checkNotNull(item.paragraph)
                                    val sizeModifier = if (isStreamingMessage || innerCard) Modifier else Modifier.animateContentSize()
                                    val markdown = @Composable { modifier: Modifier ->
                                        MarkdownBlock(
                                            content = paragraph.bodyMarkdown,
                                            onClickCitation = handleClickCitation,
                                            renderCards = renderCards,
                                            messageKey = messageKey,
                                            textBlockIndex = block.index,
                                            isStreaming = isStreamingMessage,
                                            modifier = modifier,
                                        )
                                    }
                                    if (paragraph.scene == null && paragraph.status == null) {
                                        markdown(sizeModifier)
                                    } else {
                                        Column(modifier = sizeModifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            paragraph.scene?.let { NativeGlassSceneHeader(scene = it) }
                                            if (paragraph.bodyMarkdown.isNotBlank()) markdown(Modifier)
                                            paragraph.status?.let { status ->
                                                NativeGlassStatusDrawer(
                                                    status = status,
                                                    defaultExpanded = messageDepth == 0 && settings.displaySetting.expandLatestTavernHud,
                                                    floorNumber = 0,
                                                    isStreaming = isStreamingMessage,
                                                )
                                            }
                                        }
                                    }
                                }
                                if (innerCard) {
                                    val materialMode = LocalMaterialMode.current
                                    val isGlassBubble = materialMode.isGlass
                                    val assistantBubbleColor = customBubbleColor(
                                        custom = settings.displaySetting.assistantBubbleColor,
                                        fallback = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        alpha = settings.displaySetting.bubbleOpacity,
                                    )
                                    Surface(
                                        modifier = Modifier
                                            .then(if (isStreamingMessage) Modifier else Modifier.animateContentSize())
                                            .themeBubbleBorder(
                                                color = settings.displaySetting.bubbleBorderColor,
                                                width = settings.displaySetting.bubbleBorderWidth,
                                                shadowColor = settings.displaySetting.bubbleShadowColor,
                                                shadowWidth = settings.displaySetting.bubbleShadowWidth,
                                                cornerRadius = settings.displaySetting.bubbleCornerRadius,
                                            ),
                                        shape = RoundedCornerShape(settings.displaySetting.bubbleCornerRadius.dp),
                                        color = when {
                                            isGlassBubble -> Color.Transparent
                                            materialMode.isTranslucent -> assistantBubbleColor.copy(alpha = assistantBubbleColor.alpha * 0.72f)
                                            else -> assistantBubbleColor
                                        },
                                    ) {
                                        Box {
                                            BubbleBackgroundImage(
                                                path = settings.displaySetting.assistantBubbleImagePath,
                                                overlayColor = if (settings.displaySetting.bubbleImageOverlayEnabled) {
                                                    customBubbleColor(
                                                        custom = settings.displaySetting.assistantBubbleColor,
                                                        fallback = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                        alpha = 0.55f,
                                                    )
                                                } else null,
                                                contentScale = bubbleContentScale(
                                                    settings.displaySetting.bubbleBackgroundSize
                                                ),
                                                modifier = Modifier.matchParentSize(),
                                            )
                                            if (isGlassBubble) {
                                                val bubbleShape = RoundedCornerShape(settings.displaySetting.bubbleCornerRadius.dp)
                                                Box(
                                                    modifier = Modifier
                                                        .matchParentSize()
                                                        .liquidGlassFill(
                                                            tint = customBubbleColor(
                                                                custom = settings.displaySetting.assistantBubbleColor,
                                                                fallback = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                                alpha = 1f,
                                                            ),
                                                            intensity = 0.72f,
                                                            shape = bubbleShape,
                                                        )
                                                )
                                            } else if (materialMode.isTranslucent) {
                                                Box(
                                                    modifier = Modifier
                                                        .matchParentSize()
                                                        .liquidGlassHighlight(
                                                            intensity = 0.6f,
                                                            shape = RoundedCornerShape(settings.displaySetting.bubbleCornerRadius.dp),
                                                        )
                                                )
                                            }
                                            Column(modifier = Modifier.padding(8.dp)) {
                                                assistantContent()
                                            }
                                        }
                                    }
                                } else {
                                    assistantContent()
                                }
                            }
                        }

                        // 流式生成期间不启用 SelectionContainer：Markdown 在不断重渲染，
                        // 内部可选择的 Text 会频繁注册/注销，与 Compose 选择工具栏在绘制阶段
                        // 对 selectable 列表的排序产生并发修改，导致 ConcurrentModificationException。
                        // 生成结束后内容稳定，再启用文本选择。
                        // 视频通话存档卡片：[VIDEO_CALL_ARCHIVE:<id>] 标记用专用卡片渲染
                        val archiveSessionId = if (item.paragraph == null) {
                            remember(part.text) { extractVideoCallArchiveSessionId(part.text) }
                        } else null
                        val selectableContent = @Composable {
                            if (loading) {
                                textContent()
                            } else {
                                SelectionContainer { textContent() }
                            }
                        }
                        if (archiveSessionId != null) {
                            VideoCallArchiveCard(sessionId = archiveSessionId)
                        } else if (block == toggleAnchor && userActionsToggle != null) {
                            // 使用气泡起始侧预留的 56dp，按钮独立于选择容器，长按正文仍用于选字。
                            Box(contentAlignment = Alignment.BottomStart) {
                                selectableContent()
                                userActionsToggle()
                            }
                        } else {
                            selectableContent()
                        }
                    }
                    is UIMessagePart.Video -> {
                        ChatMessageMediaTile(
                            icon = HugeIcons.Video01,
                            onClick = { context.openLocalFile(part.url) },
                        )
                    }

                    is UIMessagePart.Audio -> {
                        ChatMessageMediaTile(
                            icon = HugeIcons.MusicNote03,
                            onClick = { context.openLocalFile(part.url) },
                        )
                    }

                    is UIMessagePart.Image -> {
                        val isImageLoading =
                            part.url.isBlank() || part.url.matches(Regex("^data:image/[^;]*;base64,\\s*$"))
                        if (isImageLoading) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(MaterialTheme.shapes.large)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .shimmer(isLoading = true)
                            )
                        } else {
                            ZoomableAsyncImage(
                                model = part.url,
                                contentDescription = null,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.large)
                                    .height(72.dp)
                            )
                        }
                    }

                    is UIMessagePart.Document -> {
                        ChatMessageFileChip(
                            text = part.fileName,
                            onClick = { context.openLocalFile(part.url) },
                            icon = {
                                when (part.mime) {
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> {
                                        Icon(
                                            painter = painterResource(R.drawable.docx),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    "application/pdf" -> {
                                        Icon(
                                            painter = painterResource(R.drawable.pdf),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    else -> {
                                        Icon(
                                            imageVector = HugeIcons.File02,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            },
                        )
                    }

                    else -> {
                        // Skip unknown part types (e.g., deprecated ToolCall, ToolResult, Search)
                    }
                }
            }
        }
    }

    val renderContent: @Composable (Int) -> Unit = { index ->
        bubbles[index].fastForEach { renderPart(it) }
        if (index == bubbles.lastIndex && annotations.isNotEmpty()) {
            ChatMessageCitations(annotations = annotations)
        }
    }
    if (assistantCard != null) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            bubbles.indices.forEach { index ->
                key(index) {
                    assistantCard(index == 0, index == bubbles.lastIndex) { renderContent(index) }
                }
            }
        }
    } else {
        bubbles.indices.forEach { index -> key(index) { renderContent(index) } }
    }
}

private val BubbleCorner = 24.dp
private val BubbleTailCorner = 6.dp
private val BubblePressedCorner = 12.dp

/**
 * 消息气泡：大圆角，靠头像一侧的顶角收紧；可点击时按下其余圆角也跟着收紧
 */
@Composable
private fun ChatMessageBubble(
    role: MessageRole,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressProgress by animatePressProgress(interactionSource)
    val corner = lerp(BubbleCorner, BubblePressedCorner, pressProgress)
    val shape = if (role == MessageRole.USER) {
        RoundedCornerShape(topStart = corner, topEnd = BubbleTailCorner, bottomEnd = corner, bottomStart = corner)
    } else {
        RoundedCornerShape(topStart = BubbleTailCorner, topEnd = corner, bottomEnd = corner, bottomStart = corner)
    }
    val contentColor = contentColorFor(color)
    Box(
        modifier = modifier
            .clipDrawing(shape)
            .background(color)
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = interactionSource, indication = ripple(), onClick = onClick)
                } else {
                    Modifier
                },
            )
            // MarkdownBlock 自带 4dp 的水平内边距
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) { content() }
    }
}

/**
 * 只裁剪绘制内容，不像 [clip] 那样把形状设成图层轮廓。
 *
 * 四个角半径不同时图层轮廓是 Path，Compose 判断触摸点是否落在轮廓内时用 Path 求交，
 * 坐标超过 8192px 后 float 精度不够，求交结果为空，长消息下半部分（例如展开的长代码块）就收不到触摸了。
 */
private fun Modifier.clipDrawing(shape: Shape): Modifier = drawWithCache {
    val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    onDrawWithContent {
        clipPath(path) { this@onDrawWithContent.drawContent() }
    }
}

@Composable
private fun ChatMessageCitations(annotations: List<UIMessageAnnotation>) {
    var expand by remember { mutableStateOf(false) }
    val urls = remember(annotations) {
        annotations.mapNotNull { annotation ->
            when (annotation) {
                is UIMessageAnnotation.UrlCitation -> annotation.url
                UIMessageAnnotation.CharacterCardData, UIMessageAnnotation.ExampleMessage, UIMessageAnnotation.Hidden -> null
            }
        }
    }
    Column(
        modifier = Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ChatMessageFileChip(
            text = stringResource(R.string.citations_count, annotations.size),
            onClick = { expand = !expand },
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = { FaviconRow(urls = urls, size = 18.dp) },
        )
        if (expand) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                ProvideTextStyle(
                    MaterialTheme.typography.labelMedium.copy(
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        annotations.fastForEachIndexed { index, annotation ->
                            when (annotation) {
                                is UIMessageAnnotation.UrlCitation -> {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Favicon(annotation.url, modifier = Modifier.size(20.dp))
                                        Text(
                                            text = buildAnnotatedString {
                                                append("${index + 1}. ")
                                                withLink(LinkAnnotation.Url(annotation.url)) {
                                                    append(annotation.title.urlDecode())
                                                }
                                            }
                                        )
                                    }
                                }

                                is UIMessageAnnotation.CharacterCardData -> Unit
                                is UIMessageAnnotation.ExampleMessage -> Unit
                                is UIMessageAnnotation.Hidden -> Unit
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 聊天外观自定义：气泡颜色覆盖（未设置时回退主题色，统一叠加气泡不透明度）。
 */
@Composable
private fun customBubbleColor(
    custom: Long?,
    fallback: Color,
    alpha: Float,
): Color {
    val base = custom?.toComposeColor() ?: fallback
    // 主题显式声明的气泡背景为 transparent 时，不能再用 bubbleOpacity 把 alpha 顶回去，
    // 否则作者刻意做的"文字浮在背景上"会被糊成一块实色气泡。
    if (custom != null && custom == TRANSPARENT_BUBBLE_SENTINEL) return base
    return base.copy(alpha = alpha)
}

/**
 * 气泡背景图：路径为空时不绘制；叠加遮罩颜色可空。
 * 放在 [BoxScope.matchParentSize] 内，不影响气泡按内容测量尺寸。
 */
@Composable
private fun BubbleBackgroundImage(
    path: String,
    overlayColor: Color?,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
) {
    if (path.isBlank()) return
    AsyncImage(
        model = path,
        contentDescription = null,
        contentScale = contentScale,
        modifier = modifier,
    )
    if (overlayColor != null) {
        Box(modifier = modifier.background(overlayColor))
    }
}

/**
 * 把主题里的 background-size 映射为 Compose 的 ContentScale。
 *
 * 官方主题普遍写 `.mes_block::before { width:100%; height:200px; background-size:cover }`，
 * 元素本身是固定高度的小条；而本地气泡高度由文字撑开，长消息会变成很高的条。
 * 此时若仍无条件 Crop，图片就被纵向拉伸——这正是「拉伸得太长、非常难看」的来源。
 * 因此默认改为 Fit（等比完整显示、不裁不拉），仅在主题明确要求时裁切。
 */
private fun bubbleContentScale(size: String?): ContentScale =
    if (size?.contains("cover", ignoreCase = true) == true) ContentScale.Crop else ContentScale.Fit

/**
 * 气泡外框与阴影：对齐官方 `--SmartThemeBorderColor` + `border` 简写、
 * `--SmartThemeShadowColor` + `--shadowWidth`。
 *
 * 实测 553 个主题里气泡边框出现 307 次（1px 110、2px 41）、阴影 337 次，
 * 是仅次于圆角与底图的视觉特征。Compose 的 Surface 不带边框/阴影参数，
 * 这里用 Modifier 按相同圆角绘制，保证边框贴合圆角形状。
 */
private fun Modifier.themeBubbleBorder(
    color: Long?,
    width: Float,
    shadowColor: Long?,
    shadowWidth: Float,
    cornerRadius: Float,
): Modifier {
    val shape = RoundedCornerShape(cornerRadius.dp)
    var m = this
    if (shadowColor != null && shadowWidth > 0f) {
        // 官方阴影是 `0 Ny blur`，向下偏移；这里同样下移，保持观感一致
        m = m.shadow(
            elevation = shadowWidth.dp,
            shape = shape,
            ambientColor = Color(shadowColor.toInt()),
            spotColor = Color(shadowColor.toInt()),
        )
    }
    if (color != null && width > 0f) {
        m = m.border(width = width.dp, color = Color(color.toInt()), shape = shape)
    }
    return m
}

// 显示层 ST 正则收口：输出作为 MarkdownBlock 的 content，先于其内部 splitMixedMessagePieces
@Composable
private fun displayStRegexedText(
    raw: String,
    scripts: List<RegexScript>,
    assistant: Assistant?,
    scope: AssistantAffectScope,
    placement: Int,
    depth: Int,
    userName: String,
    isStreaming: Boolean,
): String {
    val thoughtSettings = LocalSettings.current.displaySetting.customThought
    val rendered = rememberStRegexedText(
        text = raw,
        scripts = scripts,
        assistant = assistant,
        scope = scope,
        placement = placement,
        depth = depth,
        userName = userName,
        conversationId = TavernRuntimeManager.activeConversationId,
        isStreaming = isStreaming,
    )
    return me.rerere.rikkahub.data.ai.visibleThoughtTags(rendered, thoughtSettings)
}

package me.rerere.rikkahub.ui.pages.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.ModelType
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.finishWarning
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Settings03
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.transformers.PlaceholderTransformer
import me.rerere.rikkahub.service.ChatService
import me.rerere.rikkahub.service.withClientReference
import me.rerere.rikkahub.ui.components.ai.ChatInput
import me.rerere.rikkahub.ui.components.ai.ModelSelector
import me.rerere.rikkahub.ui.components.message.ChatMessage
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.UIAvatar
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.theme.LiquidGlassModalBottomSheet
import me.rerere.rikkahub.ui.theme.LocalBackdropOnlyHazeState
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.isGlass
import org.koin.compose.koinInject

private fun messageText(node: MessageNode): String =
    if (node.selectIndex in node.messages.indices) node.messages[node.selectIndex].toText()
    else node.messages.firstOrNull()?.toText() ?: ""

private fun buildHistoryWithNames(
    messageNodes: List<MessageNode>,
    speakerMap: Map<Uuid, Uuid>,
    members: List<Assistant>,
): List<UIMessage> {
    return messageNodes.map { node ->
        val speakerId = speakerMap[node.id]
        val name = members.find { it.id == speakerId }?.name ?: node.messages.getOrNull(node.selectIndex)?.name
        val namePrefix = if (!name.isNullOrBlank() && node.role != MessageRole.USER) {
            "$name:\n"
        } else ""
        val text = messageText(node)
        UIMessage(
            role = node.role,
            parts = listOf(UIMessagePart.Text("$namePrefix$text")),
        )
    }
}

/**
 * 按生成模式构造本次生成使用的助手（对齐酒馆）：
 * SWAP = 只用当前发言成员自己的角色卡；
 * APPEND / APPEND_DISABLED = 合并全体成员角色卡（禁言成员仅 APPEND_DISABLED 时包含）。
 */
private fun buildGenerationSpeaker(
    gc: GroupChat,
    members: List<Assistant>,
    speaker: Assistant,
): Assistant {
    val base = if (gc.chatModelId != null) speaker.copy(chatModelId = gc.chatModelId) else speaker
    if (gc.generationMode == GroupGenerationMode.SWAP) return base
    val tav = base.tavernData ?: return base
    val includeDisabled = gc.generationMode == GroupGenerationMode.APPEND_DISABLED
    val pool = members.filter { includeDisabled || it.id !in gc.disabledMemberIds }
    if (pool.size <= 1) return base

    fun join(getter: (TavernCharacterData) -> String): String =
        pool.mapNotNull { m -> m.tavernData?.let(getter) }
            .filter { it.isNotBlank() }
            .joinToString("\n")

    return base.copy(
        tavernData = tav.copy(
            description = join { it.description },
            personality = join { it.personality },
            scenario = join { it.scenario },
            mesExample = join { it.mesExample },
        )
    )
}

private suspend fun ChatService.generateGroupReply(
    turn: GroupTurn,
    conversation: Conversation,
    input: String?,
    regenerate: Boolean = false,
    preview: (UIMessage) -> Unit = {},
): UIMessage {
    val history = buildHistoryWithNames(conversation.messageNodes, conversation.speakerMap, turn.members)
    val prompt = input ?: history.last().toText()
    val promptIndex = if (input == null) history.lastIndex else history.indexOfLast { it.role == MessageRole.USER }
    val speaker = buildGenerationSpeaker(turn.group, turn.members, turn.speaker)
    var reply = UIMessage.assistant("").copy(name = speaker.name)
    var finishReason: String? = null
    val response = generateForAssistant(
        assistant = speaker,
        settings = turn.settings,
        prompt = prompt,
        history = history.filterIndexed { index, _ -> index != promptIndex },
        conversationId = conversation.id,
        generationType = if (regenerate) GenerationType.REGENERATE else GenerationType.NORMAL,
        onFinishReason = { finishReason = it },
        onChunk = { text, parts ->
            reply = reply.copy(parts = parts ?: listOf(UIMessagePart.Text(text)))
            preview(reply)
        },
    )
    check(response.isNotBlank()) { "回复为空" }
    if (regenerate) check(finishReason.finishWarning() == null) { "回复未完成：$finishReason" }
    if (reply.toText() != response) reply = reply.copy(parts = listOf(UIMessagePart.Text(response)))
    return reply.copy(finishReason = finishReason)
}

/** 群聊状态提示条：生成中/等待/失败统一样式 */
@Composable
private fun GroupChatStatusBar(
    status: String,
    modifier: Modifier = Modifier,
) {
    val isError = status.contains("失败") || status.contains("错误") || status.contains("fail", ignoreCase = true) || status.contains("error", ignoreCase = true)
    val isBusy = status.contains("正在") || status.contains("等待") || status.contains("typing", ignoreCase = true) || status.contains("waiting", ignoreCase = true)
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                CustomColors.listItemColors.containerColor
            },
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = if (isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun GroupChatPage(groupId: String) {
    val settingsStore: SettingsStore = koinInject()
    val chatService: ChatService = koinInject()
    val settings by settingsStore.settingsFlow.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val scope = rememberCoroutineScope()
    val navController = me.rerere.rikkahub.ui.context.LocalNavController.current
    val context = LocalContext.current
    val resources = LocalResources.current

    val gcId = Uuid.parse(groupId)
    val gc = settings.groupChats.find { it.id == gcId } ?: return
    val members = gc.memberIds.mapNotNull { id -> settings.assistants.find { it.id == id } }
    val enabledMembers = members.filter { it.id !in gc.disabledMemberIds }

    val draftId = remember(gcId) { Uuid.random() }
    val existingId = gc.conversationId ?: draftId
    DisposableEffect(chatService, existingId) {
        chatService.addConversationReference(existingId)
        onDispose { chatService.removeConversationReference(existingId) }
    }
    var convId by remember(chatService, existingId) { mutableStateOf<Uuid?>(null) }
    val currentConvId = convId
    val conversation by (currentConvId?.let { chatService.getConversationFlow(it) }?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(null) })

    LaunchedEffect(chatService, existingId) {
        if (gc.conversationId == null) {
            // 对齐酒馆：新群聊先加入每个成员的开场白（first_mes 或随机备选开场白）
            val greetingPairs = enabledMembers.mapNotNull { m ->
                val tav = m.tavernData ?: return@mapNotNull null
                val texts = listOfNotNull(tav.firstMessage.takeIf { it.isNotBlank() }) +
                    tav.alternateGreetings.filter { it.isNotBlank() }
                val chosen = texts.randomOrNull() ?: return@mapNotNull null
                // 开场白里的宏（{{user}} 等）在插入前替换
                val processed = PlaceholderTransformer.substituteGreetingMacros(
                    context = context,
                    settings = settings,
                    assistant = m,
                    text = chosen,
                    conversationId = existingId,
                    greetingId = "group",
                )
                val node = UIMessage.assistant(processed).copy(name = m.name).toMessageNode()
                node to m.id
            }
            val conv = Conversation(
                id = existingId,
                assistantId = gc.memberIds.firstOrNull() ?: Uuid.random(),
                messageNodes = greetingPairs.map { it.first },
                speakerMap = greetingPairs.associate { it.first.id to it.second },
            )
            chatService.initializeGroupConversation(conv)
            settingsStore.update { latest ->
                latest.copy(groupChats = latest.groupChats.map {
                    if (it.id == gcId && it.conversationId == null) it.copy(conversationId = existingId) else it
                })
            }
        } else {
            chatService.initializeConversation(existingId)
        }
        convId = existingId
    }

    if (currentConvId == null) return

    var selectedSpeakerId by remember { mutableStateOf(enabledMembers.firstOrNull()?.id) }
    var showSettings by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var isGenerating by remember { mutableStateOf(false) }
    var queueStatus by remember { mutableStateOf("") }
    var preview by remember(currentConvId) { mutableStateOf<Pair<MessageNode, Uuid>?>(null) }
    val listState = rememberLazyListState()
    val inputState = remember { ChatInputState() }
    val glass = LocalMaterialMode.current.isGlass
    val fallbackHaze = rememberHazeState()
    val hazeState = if (glass) LocalBackdropOnlyHazeState.current ?: fallbackHaze else fallbackHaze
    var generationJob by remember { mutableStateOf<Job?>(null) }
    var generationEpoch by remember { mutableStateOf(0) }

    // 退出页面时取消生成
    DisposableEffect(currentConvId) {
        onDispose {
            generationJob?.cancel()
        }
    }

    val history = conversation?.messageNodes.orEmpty()
    val messageNodes = preview?.let { history + it.first } ?: history
    val speakerMap = conversation?.speakerMap.orEmpty()

    fun live() = chatService.getConversationFlow(currentConvId).value
    val turns = GroupChatTurns(settingsStore.settingsFlow, gcId, currentConvId, ::live)

    fun launchGeneration(block: suspend () -> Unit) {
        val previous = generationJob
        val epoch = ++generationEpoch
        previous?.cancel()
        isGenerating = true
        queueStatus = ""
        preview = null
        generationJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            chatService.withClientReference(currentConvId) {
                var failure: String? = null
                try {
                    // 旧任务可能还在保存已完成的回复；重发前先等其收尾。
                    withContext(NonCancellable) { previous?.join() }
                    currentCoroutineContext().ensureActive()
                    check(!live().messageLoadIncomplete) { resources.getString(R.string.chat_history_incomplete) }
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure = resources.getString(
                        R.string.group_generation_failed, gc.name, e.message ?: resources.getString(R.string.group_unknown_error),
                    )
                } finally {
                    if (generationEpoch == epoch) {
                        isGenerating = false
                        queueStatus = failure.orEmpty()
                        preview = null
                    }
                }
            }
        }
    }

    suspend fun replyToUser(text: String, newMessage: UIMessage? = null) {
        var dirty = false
        try {
            if (newMessage != null) {
                chatService.updateConversationState(currentConvId) { latest ->
                    latest.copy(messageNodes = latest.messageNodes + newMessage.toMessageNode())
                }
                dirty = true
            }
            turns.replies(
                input = text,
                manualSpeakerId = selectedSpeakerId,
                onWaiting = { seconds -> queueStatus = resources.getString(R.string.group_waiting_auto, seconds) },
                onNoSpeaker = { muted ->
                    queueStatus = resources.getString(if (muted) R.string.group_all_muted else R.string.group_sent_no_speaker)
                    delay(1200)
                },
                generate = { turn, source ->
                    val name = turn.speaker.name
                    queueStatus = when {
                        turn.round == 0 -> resources.getString(R.string.group_typing_progress, name, turn.position, turn.count)
                        turn.group.autoChatRounds <= 0 -> resources.getString(R.string.group_auto_typing_round, name, turn.round)
                        else -> resources.getString(R.string.group_auto_typing_progress, name, turn.round, turn.group.autoChatRounds)
                    }
                    // 流式占位只用于展示，取消、失败或禁言都无需回滚会话。
                    val nodeId = Uuid.random()
                    val job = currentCoroutineContext()
                    try {
                        chatService.generateGroupReply(turn, source, text.takeIf { turn.round == 0 }) { partial ->
                            job.ensureActive()
                            preview = MessageNode(id = nodeId, messages = listOf(partial)) to turn.speaker.id
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        job.ensureActive()
                        queueStatus = resources.getString(
                            R.string.group_generation_failed, name, e.message ?: resources.getString(R.string.group_unknown_error),
                        )
                        delay(2000)
                        null
                    } finally {
                        preview = null
                    }
                },
                append = { speakerId, reply ->
                    val node = reply.toMessageNode()
                    chatService.updateConversationState(currentConvId) { latest ->
                        latest.copy(
                            messageNodes = latest.messageNodes + node,
                            speakerMap = latest.speakerMap + (node.id to speakerId),
                        )
                    }
                    dirty = true
                },
            )
        } finally {
            if (dirty) withContext(NonCancellable) { chatService.saveConversation(currentConvId, live()) }
        }
    }

    // 自动滚动
    LaunchedEffect(messageNodes.size) {
        if (messageNodes.isNotEmpty()) {
            listState.animateScrollToItem(messageNodes.size - 1)
        }
    }

    Scaffold(
        containerColor = CustomColors.topBarColors.containerColor,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(gc.name.ifBlank { stringResource(R.string.group_chat_title) }) },
                navigationIcon = { BackButton() },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(HugeIcons.Settings03, contentDescription = stringResource(R.string.group_chat_settings))
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors,
            )
        },
        bottomBar = {
            Surface(
                // ChatInput 自己处理玻璃和输入特效，外层不重复采样。
                tonalElevation = if (glass) 0.dp else 2.dp,
                color = if (glass) Color.Transparent else MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowElevation = if (glass) 0.dp else 4.dp,
            ) {
                Column {
                    // 排队状态
                    // 只要有状态提示就显示（含"等待自动接话""未选择发言人"等无成员名的情况）
                    AnimatedVisibility(visible = queueStatus.isNotEmpty()) {
                        GroupChatStatusBar(
                            status = queueStatus,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // MANUAL 模式：选人按钮
                        if (gc.activationStrategy == GroupActivationStrategy.MANUAL) {
                            var expanded by remember { mutableStateOf(false) }
                            Box(modifier = Modifier.padding(start = 4.dp)) {
                                val speaker = enabledMembers.find { it.id == selectedSpeakerId }
                                Surface(
                                    onClick = { expanded = true },
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        UIAvatar(
                                            value = speaker?.avatar ?: Avatar.Dummy,
                                            name = speaker?.name ?: stringResource(R.string.group_select_speaker),
                                            modifier = Modifier.size(20.dp),
                                        )
                                        if (!speaker?.name.isNullOrBlank()) {
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                speaker!!.name,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                modifier = Modifier.widthIn(max = 60.dp),
                                            )
                                        }
                                    }
                                }
                                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                    enabledMembers.forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text(m.name) },
                                            onClick = {
                                                selectedSpeakerId = m.id
                                                expanded = false
                                            },
                                            leadingIcon = {
                                                UIAvatar(value = m.avatar, name = m.name, modifier = Modifier.size(20.dp))
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        val inputAssistant = enabledMembers.firstOrNull { it.id == selectedSpeakerId } ?: settings.getCurrentAssistant()
                        ChatInput(
                            state = inputState,
                            loading = isGenerating,
                            settings = settings,
                            assistant = inputAssistant,
                            chatModel = settings.findModelById(gc.chatModelId ?: inputAssistant.chatModelId ?: settings.chatModelId),
                            hazeState = hazeState,
                            onUpdateSearchMode = {},
                            onUpdateChatModel = { model ->
                                scope.launch {
                                    settingsStore.update { s ->
                                        s.copy(groupChats = s.groupChats.map { if (it.id == gcId) it.copy(chatModelId = model.id) else it })
                                    }
                                }
                            },
                            onUpdateAssistant = {},
                            onUpdateSearchService = {},
                            onUpdateConversation = {},
                            onCompressContext = { _, _, _ -> scope.launch { } },
                            onCancelClick = { generationJob?.cancel() },
                            onSendClick = {
                                val inputContents = inputState.getContents()
                                val text = inputContents.joinToString("") { if (it is UIMessagePart.Text) it.text else "" }.trim()
                                if (text.isBlank() && inputContents.all { it is UIMessagePart.Text }) return@ChatInput
                                if (inputState.isEditing()) {
                                    launchGeneration {
                                        inputState.saveEdit { id, parts -> chatService.editMessage(currentConvId, id, parts) }
                                    }
                                } else {
                                    inputState.clearInput()
                                    launchGeneration { replyToUser(text, UIMessage(role = MessageRole.USER, parts = inputContents)) }
                                }
                            },
                            onLongSendClick = {
                                val contents = inputState.getContents()
                                inputState.clearInput()
                                launchGeneration { chatService.sendMessage(currentConvId, contents, answer = false) }
                            },
                            onMoreClick = {},
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            itemsIndexed(messageNodes, key = { _, n -> n.id }) { index, node ->
                val speakerId = speakerMap[node.id] ?: preview?.takeIf { it.first.id == node.id }?.second
                val speaker = members.find { it.id == speakerId }
                if (speaker != null && node.role != MessageRole.USER) {
                    Row(
                        modifier = Modifier.padding(start = 8.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UIAvatar(
                            value = speaker.avatar,
                            name = speaker.name,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(speaker.name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
                    }
                }
                ChatMessage(
                    node = node,
                    assistant = speaker ?: members.firstOrNull(),
                    model = null,
                    loading = isGenerating && index >= messageNodes.lastIndex - 2,
                    lastMessage = index == messageNodes.lastIndex,
                    onRegenerate = {
                        launchGeneration {
                            if (node.role == MessageRole.USER && live().messageNodes.lastOrNull() == node) {
                                replyToUser(messageText(node))
                            } else {
                                turns.regenerate(
                                    clicked = node,
                                    generate = { turn, prefix ->
                                        queueStatus = resources.getString(R.string.group_regenerating, turn.speaker.name)
                                        chatService.generateGroupReply(turn, prefix, input = null, regenerate = true)
                                    },
                                    commit = { originalId, reply ->
                                        // 服务按选中消息 ID 追加分支，保存失败只回滚该分支。
                                        checkNotNull(chatService.editMessage(currentConvId, originalId, reply.parts)) { "无法保存回复" }
                                    },
                                )
                            }
                        }
                    },
                    onEdit = {
                        val msg = node.messages[node.selectIndex]
                        inputState.beginEdit(msg)
                    },
                    onDelete = { launchGeneration { chatService.deleteMessage(currentConvId, node.currentMessage) } },
                    onShare = {},
                    onUpdate = { newNode ->
                        launchGeneration {
                            chatService.selectMessageNode(currentConvId, newNode.id, newNode.selectIndex, newNode.currentMessage.id)
                        }
                    },
                    onFork = {
                        scope.launch {
                            val fork = chatService.forkConversationAtMessage(currentConvId, node.messages[node.selectIndex].id)
                            me.rerere.rikkahub.utils.navigateToChatPage(navController, chatId = fork.id)
                        }
                    },
                    onImpersonate = if (inputState.isEditing()) null else { ->
                        inputState.draftWriter()?.invoke(messageText(node))
                    },
                    onTranslate = { msg, locale -> chatService.translateMessage(currentConvId, msg, locale) },
                    onClearTranslation = { chatService.clearTranslationField(currentConvId, it.id) },
                )
            }
        }
    }

    // —— 群聊设置对话框 ——
    if (showSettings) {
        LiquidGlassModalBottomSheet(
            onDismissRequest = { showSettings = false },
        ) {
            ScrollableColumn(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                    // 群名
                    Column {
                        Text(stringResource(R.string.group_chat_name), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = gc.name,
                            onValueChange = { v ->
                                scope.launch {
                                    settingsStore.update { s ->
                                        s.copy(groupChats = s.groupChats.map { if (it.id == gcId) it.copy(name = v) else it })
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    // 模型选择
                    Column {
                        Text(stringResource(R.string.group_model), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        ModelSelector(
                            modelId = gc.chatModelId,
                            providers = settings.providers,
                            type = ModelType.CHAT,
                            onSelect = { model ->
                                scope.launch {
                                    settingsStore.update { s ->
                                        s.copy(groupChats = s.groupChats.map { if (it.id == gcId) it.copy(chatModelId = model.id) else it })
                                    }
                                }
                            },
                        )
                    }

                    // 激活策略
                    CardGroup(title = { Text(stringResource(R.string.group_activation_strategy)) }) {
                        listOf(
                            GroupActivationStrategy.NATURAL to resources.getString(R.string.group_mode_natural),
                            GroupActivationStrategy.LIST to resources.getString(R.string.group_mode_list),
                            GroupActivationStrategy.MANUAL to resources.getString(R.string.group_mode_manual),
                            GroupActivationStrategy.POOLED to resources.getString(R.string.group_mode_pooled),
                        ).forEach { (strategy, label) ->
                            item(
                                onClick = {
                                    scope.launch {
                                        settingsStore.update { s ->
                                            s.copy(groupChats = s.groupChats.map {
                                                if (it.id == gcId) it.copy(activationStrategy = strategy) else it
                                            })
                                        }
                                    }
                                },
                                headlineContent = { Text(label, style = MaterialTheme.typography.bodyMedium) },
                                trailingContent = {
                                    RadioButton(
                                        selected = gc.activationStrategy == strategy,
                                        onClick = {
                                            scope.launch {
                                                settingsStore.update { s ->
                                                    s.copy(groupChats = s.groupChats.map {
                                                        if (it.id == gcId) it.copy(activationStrategy = strategy) else it
                                                    })
                                                }
                                            }
                                        },
                                    )
                                },
                            )
                        }
                    }

                    // 生成模式
                    CardGroup(title = { Text(stringResource(R.string.group_generation_mode)) }) {
                        listOf(
                            GroupGenerationMode.SWAP to resources.getString(R.string.group_gen_swap),
                            GroupGenerationMode.APPEND to resources.getString(R.string.group_gen_append),
                            GroupGenerationMode.APPEND_DISABLED to resources.getString(R.string.group_gen_append_disabled),
                        ).forEach { (mode, label) ->
                            item(
                                onClick = {
                                    scope.launch {
                                        settingsStore.update { s ->
                                            s.copy(groupChats = s.groupChats.map {
                                                if (it.id == gcId) it.copy(generationMode = mode) else it
                                            })
                                        }
                                    }
                                },
                                headlineContent = { Text(label, style = MaterialTheme.typography.bodyMedium) },
                                trailingContent = {
                                    RadioButton(
                                        selected = gc.generationMode == mode,
                                        onClick = {
                                            scope.launch {
                                                settingsStore.update { s ->
                                                    s.copy(groupChats = s.groupChats.map {
                                                        if (it.id == gcId) it.copy(generationMode = mode) else it
                                                    })
                                                }
                                            }
                                        },
                                    )
                                },
                            )
                        }
                    }

                    // 允许自回复
                    CardGroup {
                        item(
                            headlineContent = {
                                Text(stringResource(R.string.group_allow_self_reply), style = MaterialTheme.typography.bodyMedium)
                            },
                            supportingContent = {
                                Text(stringResource(R.string.group_self_reply_desc), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            },
                            trailingContent = {
                                Switch(
                                    checked = gc.allowSelfResponses,
                                    onCheckedChange = { v ->
                                        scope.launch {
                                            settingsStore.update { s ->
                                                s.copy(groupChats = s.groupChats.map { if (it.id == gcId) it.copy(allowSelfResponses = v) else it })
                                            }
                                        }
                                    }
                                )
                            },
                        )
                    }

                    // 自动接话延迟
                    Column {
                        Text(stringResource(R.string.group_auto_reply_delay, gc.autoModeDelay), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                        Text(stringResource(R.string.group_auto_reply_delay_desc), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Slider(
                            value = gc.autoModeDelay.toFloat(),
                            onValueChange = { v ->
                                scope.launch {
                                    settingsStore.update { s ->
                                        s.copy(groupChats = s.groupChats.map { if (it.id == gcId) it.copy(autoModeDelay = v.toInt()) else it })
                                    }
                                }
                            },
                            valueRange = 0f..30f,
                            steps = 29,
                        )
                    }

                    // 自动接话轮数
                    Column {
                        Text(
                            stringResource(R.string.group_auto_reply_rounds, if (gc.autoChatRounds <= 0) stringResource(R.string.group_unlimited) else gc.autoChatRounds.toString()),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            stringResource(R.string.group_auto_reply_rounds_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Slider(
                            value = gc.autoChatRounds.toFloat(),
                            onValueChange = { v ->
                                scope.launch {
                                    settingsStore.update { s ->
                                        s.copy(groupChats = s.groupChats.map { if (it.id == gcId) it.copy(autoChatRounds = v.toInt()) else it })
                                    }
                                }
                            },
                            valueRange = 0f..30f,
                            steps = 29,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(stringResource(R.string.group_rounds_unlimited), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("30", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    // 成员列表
                    Text(stringResource(R.string.group_member_settings), style = MaterialTheme.typography.titleMediumEmphasized)
                    members.forEach { m ->
                        val isEnabled = m.id !in gc.disabledMemberIds
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = CustomColors.listItemColors.containerColor,
                        ) {
                            Column(Modifier.padding(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    UIAvatar(
                                        value = m.avatar,
                                        name = m.name,
                                        modifier = Modifier.size(24.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(m.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                        Text(stringResource(if (isEnabled) R.string.group_member_enabled else R.string.group_member_disabled), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = isEnabled,
                                        onCheckedChange = { v ->
                                            scope.launch {
                                                settingsStore.update { s ->
                                                    s.copy(groupChats = s.groupChats.map { group ->
                                                        if (group.id != gcId) return@map group
                                                        val muted = group.disabledMemberIds.filterNot { it == m.id }
                                                        group.copy(disabledMemberIds = if (v) muted else muted + m.id)
                                                    })
                                                }
                                            }
                                        }
                                    )
                                }
                                if (isEnabled) {
                                    Spacer(Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(stringResource(R.string.group_talkativeness), style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(56.dp))
                                        Slider(
                                            value = m.talkativeness,
                                            onValueChange = { v ->
                                                scope.launch {
                                                settingsStore.update { s ->
                                                    s.copy(assistants = s.assistants.map { if (it.id == m.id) it.copy(talkativeness = v) else it })
                                                }
                                                }
                                            },
                                            valueRange = 0f..1f,
                                            steps = 19,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text("%.1f".format(m.talkativeness), style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(24.dp))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }

                    TextButton(
                        onClick = {
                            showSettings = false
                            showDeleteDialog = true
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.group_delete_title))
                    }
                }
            }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.group_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.group_delete_message,
                        gc.name.ifBlank { stringResource(R.string.group_unnamed) },
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        scope.launch {
                            // 先等 cancelled 的生成任务在 finally 里保存完，再删会话
                            generationJob?.cancel()
                            generationJob?.join()
                            if (!chatService.deleteConversation(live())) return@launch
                            settingsStore.update { current ->
                                current.copy(groupChats = current.groupChats.filterNot { it.id == gcId })
                            }
                            navController.popBackStack()
                        }
                    }
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(stringResource(R.string.group_cancel)) }
            },
        )
    }
}

/** 可滚动的设置面板 */
@Composable
private fun ScrollableColumn(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .imePadding(),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

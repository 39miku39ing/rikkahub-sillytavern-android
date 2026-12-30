package me.rerere.rikkahub.ui.components.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.isGlass
import me.rerere.rikkahub.ui.theme.liquidGlassPressScale
import me.rerere.rikkahub.ui.theme.vibrancyFill
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import me.rerere.ui.toast.ToastType
import kotlin.uuid.Uuid
import kotlinx.coroutines.Job
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Book02
import me.rerere.hugeicons.stroke.Camera01
import me.rerere.hugeicons.stroke.Codesandbox
import me.rerere.hugeicons.stroke.ComputerTerminal01
import me.rerere.hugeicons.stroke.Files02
import me.rerere.hugeicons.stroke.Folder01
import me.rerere.hugeicons.stroke.Image02
import me.rerere.hugeicons.stroke.MusicNote03
import me.rerere.hugeicons.stroke.Package
import me.rerere.hugeicons.stroke.Package01
import me.rerere.hugeicons.stroke.PaintBoard
import me.rerere.hugeicons.stroke.Puzzle
import me.rerere.hugeicons.stroke.Settings02
import me.rerere.hugeicons.stroke.Video01
import me.rerere.hugeicons.stroke.Voice
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.ai.mcp.McpManager
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.db.entity.WorkspaceEntity
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.countExtensions
import me.rerere.rikkahub.data.model.selectPrompts
import me.rerere.rikkahub.data.skills.SkillManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.ui.components.ui.ExtensionSelector
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.workspace.WorkspaceShellStatus
import org.koin.compose.koinInject
import kotlin.time.Duration.Companion.seconds


private enum class FilesPickerPage {
    MAIN,
    MCP,
    EXTENSIONS,
}

@Composable
internal fun FilesPicker(
    conversation: Conversation,
    // 会话视角下的助手和模型：会话开始后以会话上固定的配置为准
    assistant: Assistant,
    chatModel: Model?,
    state: ChatInputState,
    mcpManager: McpManager,
    onCompressContext: (additionalPrompt: String, targetTokens: Int, keepRecentMessages: Int, createBackup: Boolean) -> Job,
    onUpdateAssistant: (Assistant) -> Unit,
    onUpdateWorkspaceCwd: (String?) -> Unit,
    showCompressDialog: Boolean,
    onShowCompressDialogChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onTakePic: () -> Unit,
    onPickImage: () -> Unit,
    onPickVideo: () -> Unit,
    onPickAudio: () -> Unit,
    onPickFile: () -> Unit,
    onSketch: () -> Unit,
    onStartVoiceMode: (() -> Unit)? = null,
    onToggleTavernMode: ((Boolean) -> Unit)? = null,
    onUpdateConversationInjections: ((Set<Uuid>, Set<Uuid>) -> Unit)? = null,
) {
    val settings = LocalSettings.current
    val provider = chatModel?.findProvider(providers = settings.providers)
    val navController = LocalNavController.current
    val workspaceRepository: WorkspaceRepository = koinInject()
    val workspaces by workspaceRepository.listFlow().collectAsState(initial = emptyList())

    val boundWorkspace = remember(workspaces, assistant.workspaceId) {
        workspaces.find { it.id == assistant.workspaceId?.toString() }
    }
    val showCwd = boundWorkspace != null && boundWorkspace.shellStatus == WorkspaceShellStatus.READY.name
    var showCwdSheet by remember { mutableStateOf(false) }

    var page by remember { mutableStateOf(FilesPickerPage.MAIN) }
    // 在子页面时，返回键回到主页面而不是关闭 sheet
    BackHandler(enabled = page != FilesPickerPage.MAIN) {
        page = FilesPickerPage.MAIN
    }
    AnimatedContent(
        targetState = page,
        transitionSpec = {
            if (targetState != FilesPickerPage.MAIN) {
                slideInHorizontally { it } + fadeIn() togetherWith
                    slideOutHorizontally { -it } + fadeOut()
            } else {
                slideInHorizontally { -it } + fadeIn() togetherWith
                    slideOutHorizontally { it } + fadeOut()
            }
        },
        label = "FilesPickerPage"
    ) { currentPage ->
        when (currentPage) {
            FilesPickerPage.MCP -> McpPickerPage(
                assistant = assistant,
                servers = settings.mcpServers,
                mcpManager = mcpManager,
                onUpdateAssistant = onUpdateAssistant,
                onBack = { page = FilesPickerPage.MAIN },
            )

            FilesPickerPage.EXTENSIONS -> ExtensionPickerPage(
                conversation = conversation,
                assistant = assistant,
                settings = settings,
                onUpdateAssistant = onUpdateAssistant,
                onUpdateConversationInjections = onUpdateConversationInjections,
                onBack = { page = FilesPickerPage.MAIN },
                onDismissAll = onDismiss,
            )

            FilesPickerPage.MAIN -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val isGlass = LocalMaterialMode.current.isGlass
                val dark = LocalDarkMode.current
                AttachmentGrid(
                    actions = buildList {
                        add(AttachmentAction(HugeIcons.Camera01, R.string.take_picture, Color(0xFF007AFF), onTakePic))
                        add(AttachmentAction(HugeIcons.Image02, R.string.photo, Color(0xFFAF52DE), onPickImage))
                        add(AttachmentAction(HugeIcons.PaintBoard, R.string.sketch, Color(0xFFFF9500), onSketch))
                        if (provider != null && provider is ProviderSetting.Google) {
                            add(AttachmentAction(HugeIcons.Video01, R.string.video, Color(0xFFFF2D55), onPickVideo))
                            add(AttachmentAction(HugeIcons.MusicNote03, R.string.audio, Color(0xFFFF3B30), onPickAudio))
                        }
                        add(AttachmentAction(HugeIcons.Files02, R.string.upload_file, Color(0xFF30B0C7), onPickFile))
                        onStartVoiceMode?.let { start ->
                            add(AttachmentAction(HugeIcons.Voice, R.string.chat_page_voice_title, Color(0xFF34C759), start))
                        }
                    }
                )

                // 分段列表：液态玻璃模式下改为 L2 单层通透分组容器（0 额外 Haze，直接复用外层真液态玻璃折射）
                val showWorkspace = workspaces.isNotEmpty()
                val showMcp = settings.mcpServers.isNotEmpty()
                // 2 固定项 = 扩展 + 压缩，另有酒馆开关与插件入口两个本地固定项
                val itemCount = 4 + listOf(showWorkspace, showWorkspace && showCwd, showMcp).count { it }
                var itemIndex = 0
                val glassGroupShape = RoundedCornerShape(22.dp)
                val glassDividerColor = if (dark) Color.White.copy(alpha = 0.10f) else Color(0xFF0A1E38).copy(alpha = 0.08f)
                val listContainerModifier = if (isGlass) {
                    Modifier
                        .fillMaxWidth()
                        .clip(glassGroupShape)
                        .background(
                            if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.24f),
                            glassGroupShape,
                        )
                        .border(
                            width = 0.5.dp,
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = if (dark) 0.22f else 0.72f),
                                1f to if (dark) Color.White.copy(alpha = 0.05f) else Color(0xFF0A1E38).copy(alpha = 0.08f),
                            ),
                            shape = glassGroupShape,
                        )
                } else {
                    Modifier.fillMaxWidth()
                }
                val glassItemColors = if (isGlass) {
                    ListItemDefaults.segmentedColors(
                        containerColor = Color.Transparent,
                    )
                } else {
                    ListItemDefaults.segmentedColors()
                }
                Column(
                    modifier = listContainerModifier,
                    verticalArrangement = Arrangement.spacedBy(if (isGlass) 0.dp else ListItemDefaults.SegmentedGap),
                ) {
                    if (showWorkspace) {
                        WorkspacePickerListItem(
                            assistant = assistant,
                            workspaces = workspaces,
                            shapes = ListItemDefaults.segmentedShapes(index = itemIndex++, count = itemCount),
                            colors = glassItemColors,
                            isGlass = isGlass,
                            onUpdateAssistant = onUpdateAssistant,
                            onNavigateToDetail = { id ->
                                onDismiss()
                                navController.navigate(Screen.WorkspaceDetail(id))
                            },
                            onNavigateToTerminal = { id ->
                                onDismiss()
                                navController.navigate(Screen.WorkspaceTerminal(id))
                            },
                            onNavigateToManage = {
                                onDismiss()
                                navController.navigate(Screen.Workspaces)
                            },
                        )
                        if (isGlass) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 56.dp, end = 14.dp),
                                thickness = 0.5.dp,
                                color = glassDividerColor,
                            )
                        }

                        // Workspace CWD
                        if (showCwd) {
                            SegmentedListItem(
                                onClick = { showCwdSheet = true },
                                shapes = ListItemDefaults.segmentedShapes(index = itemIndex++, count = itemCount),
                                colors = glassItemColors,
                                leadingContent = {
                                    FilesPickerRowIcon(
                                        icon = HugeIcons.Folder01,
                                        tint = Color(0xFF007AFF),
                                        isGlass = isGlass,
                                        contentDescription = stringResource(R.string.workspace_cwd_select_directory),
                                    )
                                },
                                trailingContent = {
                                    Icon(HugeIcons.ArrowRight01, contentDescription = null)
                                },
                            ) {
                                Text(
                                    text = conversation.workspaceCwd ?: "/workspace",
                                    // 路径的末尾更有辨识度，放不下时省略开头
                                    maxLines = 1,
                                    overflow = TextOverflow.StartEllipsis,
                                )
                            }
                            if (isGlass) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 56.dp, end = 14.dp),
                                    thickness = 0.5.dp,
                                    color = glassDividerColor,
                                )
                            }
                        }
                    }

                    if (showMcp) {
                        McpPickerListItem(
                            assistant = assistant,
                            servers = settings.mcpServers,
                            mcpManager = mcpManager,
                            shapes = ListItemDefaults.segmentedShapes(index = itemIndex++, count = itemCount),
                            onClick = { page = FilesPickerPage.MCP },
                        )
                        if (isGlass) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 56.dp, end = 14.dp),
                                thickness = 0.5.dp,
                                color = glassDividerColor,
                            )
                        }
                    }

                    val skillManager: SkillManager = koinInject()
                    val skillNames by produceState<Set<String>>(emptySet(), skillManager, assistant.enabledSkills.isEmpty()) {
                        value = if (assistant.enabledSkills.isEmpty()) emptySet() else withContext(Dispatchers.IO) {
                            skillManager.listSkills().mapTo(mutableSetOf()) { it.enableKey }
                        }
                    }
                    val counts = settings.selectPrompts(
                        assistant, conversation.modeInjectionIds, conversation.lorebookIds,
                    ).countExtensions(assistant, settings.quickMessages, skillNames)
                    SegmentedListItem(
                        onClick = { page = FilesPickerPage.EXTENSIONS },
                        shapes = ListItemDefaults.segmentedShapes(index = itemIndex++, count = itemCount),
                        colors = glassItemColors,
                        leadingContent = {
                            FilesPickerRowIcon(
                                icon = HugeIcons.Package,
                                tint = Color(0xFF5856D6),
                                isGlass = isGlass,
                            )
                        },
                        supportingContent = {
                            Text(
                                "${stringResource(R.string.extension_selector_tab_quick_messages)} ${counts.quickMessages} · " +
                                    "${stringResource(R.string.extension_selector_tab_mode_injections)} ${counts.modes} · " +
                                    "${stringResource(R.string.extension_selector_tab_lorebooks)} ${counts.books} · " +
                                    "${stringResource(R.string.extension_selector_tab_skills)} ${counts.skills}",
                            )
                        },
                        trailingContent = {
                            if (counts.total > 0) {
                                CountBadge(count = counts.total)
                            }
                        },
                    ) {
                        Text(stringResource(R.string.assistant_page_tab_extensions))
                    }
                    if (isGlass) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 56.dp, end = 14.dp),
                            thickness = 0.5.dp,
                            color = glassDividerColor,
                        )
                    }

                    // Compress History Button
                    SegmentedListItem(
                        onClick = { onShowCompressDialogChange(true) },
                        shapes = ListItemDefaults.segmentedShapes(index = itemIndex++, count = itemCount),
                        colors = glassItemColors,
                        leadingContent = {
                            FilesPickerRowIcon(
                                icon = HugeIcons.Package01,
                                tint = Color(0xFFFF9500),
                                isGlass = isGlass,
                            )
                        },
                        trailingContent = {
                            if (conversation.messageNodes.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.chat_page_message_count, conversation.messageNodes.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    ) {
                        Text(stringResource(R.string.chat_page_compress_context))
                    }
                    if (isGlass) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 56.dp, end = 14.dp),
                            thickness = 0.5.dp,
                            color = glassDividerColor,
                        )
                    }

                    // 酒馆模式快捷开关：在发送栏就地切换，省去进设置页的往返
                    val toaster = LocalToaster.current
                    val tavernOnMsg = stringResource(R.string.tavern_quick_toggle_on)
                    val tavernOffMsg = stringResource(R.string.tavern_quick_toggle_off)
                    val tavernEnabled = settings.huadengSettings.enableTavernMode
                    SegmentedListItem(
                        onClick = {
                            val next = !tavernEnabled
                            onToggleTavernMode?.invoke(next)
                            toaster.show(
                                message = if (next) tavernOnMsg else tavernOffMsg,
                                duration = 1.seconds,
                                type = if (next) ToastType.Success else ToastType.Normal,
                            )
                        },
                        shapes = ListItemDefaults.segmentedShapes(index = itemIndex++, count = itemCount),
                        colors = glassItemColors,
                        leadingContent = {
                            FilesPickerRowIcon(
                                icon = HugeIcons.Book02,
                                tint = Color(0xFFAF52DE),
                                isGlass = isGlass,
                                contentDescription = stringResource(R.string.tavern_quick_toggle),
                            )
                        },
                        trailingContent = {
                            Switch(checked = tavernEnabled, onCheckedChange = null)
                        },
                    ) {
                        Text(stringResource(R.string.tavern_quick_toggle))
                    }
                    if (isGlass) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 56.dp, end = 14.dp),
                            thickness = 0.5.dp,
                            color = glassDividerColor,
                        )
                    }

                    // 插件管理入口
                    SegmentedListItem(
                        onClick = {
                            onDismiss()
                            navController.navigate(Screen.Plugins)
                        },
                        shapes = ListItemDefaults.segmentedShapes(index = itemIndex++, count = itemCount),
                        colors = glassItemColors,
                        leadingContent = {
                            FilesPickerRowIcon(
                                icon = HugeIcons.Puzzle,
                                tint = Color(0xFF34C759),
                                isGlass = isGlass,
                            )
                        },
                        trailingContent = {
                            Icon(HugeIcons.ArrowRight01, contentDescription = null)
                        },
                    ) {
                        Text(stringResource(R.string.plugin_manage))
                    }
                }
            }
        }
    }

    if (showCwdSheet && boundWorkspace != null) {
        WorkspaceCwdPickerSheet(
            workspaceId = boundWorkspace.id,
            currentCwd = conversation.workspaceCwd,
            onSelectCwd = { newCwd ->
                onUpdateWorkspaceCwd(newCwd)
            },
            onDismiss = { showCwdSheet = false },
        )
    }

    // Compress Context Dialog
    if (showCompressDialog) {
        CompressContextDialog(onDismiss = {
            onShowCompressDialogChange(false)
            onDismiss()
        }, onConfirm = onCompressContext)
    }
}

@Composable
private fun WorkspacePickerListItem(
    assistant: Assistant,
    workspaces: List<WorkspaceEntity>,
    shapes: ListItemShapes,
    colors: androidx.compose.material3.ListItemColors,
    isGlass: Boolean,
    onUpdateAssistant: (Assistant) -> Unit,
    onNavigateToDetail: (String) -> Unit,
    onNavigateToTerminal: (String) -> Unit,
    onNavigateToManage: () -> Unit,
) {
    var showSheet by remember { mutableStateOf(false) }
    val boundWorkspace = remember(workspaces, assistant.workspaceId) {
        workspaces.find { it.id == assistant.workspaceId?.toString() }
    }

    SegmentedListItem(
        onClick = { showSheet = true },
        shapes = shapes,
        colors = colors,
        leadingContent = {
            FilesPickerRowIcon(
                icon = HugeIcons.Codesandbox,
                tint = Color(0xFF007AFF),
                isGlass = isGlass,
            )
        },
        supportingContent = {
            Text(
                text = boundWorkspace?.name ?: stringResource(R.string.assistant_page_workspace_unbound),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (boundWorkspace != null) {
                    IconButton(onClick = { onNavigateToDetail(boundWorkspace.id) }) {
                        Icon(
                            imageVector = HugeIcons.Settings02,
                            contentDescription = stringResource(R.string.workspace_detail),
                        )
                    }
                    if (boundWorkspace.shellStatus != WorkspaceShellStatus.DISABLED.name) {
                        IconButton(onClick = { onNavigateToTerminal(boundWorkspace.id) }) {
                            Icon(
                                imageVector = HugeIcons.ComputerTerminal01,
                                contentDescription = stringResource(R.string.workspace_terminal),
                            )
                        }
                    }
                }
            }
        },
    ) {
        Text(stringResource(R.string.assistant_page_workspace))
    }

    if (showSheet) {
        WorkspaceSelectSheet(
            assistant = assistant,
            workspaces = workspaces,
            onSelect = { workspaceId ->
                val newId = workspaceId?.let { Uuid.parse(it) }
                if (newId != assistant.workspaceId) {
                    // 会话的工作目录随工作区一并重置
                    onUpdateAssistant(assistant.copy(workspaceId = newId))
                }
                showSheet = false
            },
            onManage = {
                showSheet = false
                onNavigateToManage()
            },
            onDismiss = { showSheet = false },
        )
    }
}

// 扩展选择页，作为子页面嵌在加号 sheet 里
@Composable
private fun ExtensionPickerPage(
    conversation: Conversation,
    assistant: Assistant,
    settings: Settings,
    onUpdateAssistant: (Assistant) -> Unit,
    onUpdateConversationInjections: ((Set<Uuid>, Set<Uuid>) -> Unit)?,
    onBack: () -> Unit,
    onDismissAll: () -> Unit,
) {
    val navController = LocalNavController.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.75f)
            .padding(horizontal = 16.dp),
    ) {
        SheetHeader(
            title = stringResource(R.string.assistant_page_tab_extensions),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(HugeIcons.ArrowLeft01, contentDescription = stringResource(R.string.back))
                }
            },
        )
        ExtensionSelector(
            assistant = assistant,
            settings = settings,
            onUpdate = onUpdateAssistant,
            modifier = Modifier.weight(1f),
            conversationModeInjectionIds = conversation.modeInjectionIds,
            conversationLorebookIds = conversation.lorebookIds,
            onToggleConversationModeInjection = { id, checked ->
                val ids = if (checked) conversation.modeInjectionIds + id else conversation.modeInjectionIds - id
                onUpdateConversationInjections?.invoke(ids, conversation.lorebookIds)
            },
            onToggleConversationLorebook = { id, checked ->
                val ids = if (checked) conversation.lorebookIds + id else conversation.lorebookIds - id
                onUpdateConversationInjections?.invoke(conversation.modeInjectionIds, ids)
            },
            onNavigateToQuickMessages = {
                onDismissAll()
                navController.navigate(Screen.QuickMessages)
            },
            onNavigateToPrompts = {
                onDismissAll()
                navController.navigate(Screen.Prompts)
            },
            onNavigateToSkills = {
                onDismissAll()
                navController.navigate(Screen.Skills)
            })

        Spacer(modifier = Modifier.height(16.dp))
    }
}

private class AttachmentAction(
    val icon: ImageVector,
    @param:StringRes val label: Int,
    val accent: Color,
    val onClick: () -> Unit,
)

@Composable
private fun FilesPickerRowIcon(
    icon: ImageVector,
    tint: Color,
    isGlass: Boolean,
    contentDescription: String? = null,
) {
    if (isGlass) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(tint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(17.dp),
            )
        }
    } else {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
        )
    }
}

// 附件入口：一行最多四个，再多就均分成两行
@Composable
private fun AttachmentGrid(
    actions: List<AttachmentAction>,
    modifier: Modifier = Modifier,
) {
    val perRow = if (actions.size <= 4) actions.size else (actions.size + 1) / 2
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        actions.chunked(perRow).fastForEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.fastForEach { action ->
                    AttachmentTile(
                        action = action,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun AttachmentTile(
    action: AttachmentAction,
    modifier: Modifier = Modifier,
) {
    val isGlass = LocalMaterialMode.current.isGlass
    if (isGlass) {
        val dark = LocalDarkMode.current
        val interactionSource = remember { MutableInteractionSource() }
        val tileShape = RoundedCornerShape(22.dp)
        val tileBg = if (dark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.24f)
        val borderBrush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (dark) 0.24f else 0.78f),
            1f to if (dark) Color.White.copy(alpha = 0.05f) else Color(0xFF0A1E38).copy(alpha = 0.09f),
        )
        Box(
            modifier = modifier
                .heightIn(min = 86.dp)
                .liquidGlassPressScale(interactionSource, pressedScale = 0.94f)
                .clip(tileShape)
                .background(tileBg, tileShape)
                .border(BorderStroke(0.5.dp, borderBrush), tileShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = action.onClick,
                )
                .padding(horizontal = 8.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(action.accent.copy(alpha = if (dark) 0.22f else 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = null,
                        tint = if (dark) action.accent.copy(alpha = 0.95f) else action.accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = stringResource(action.label),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelMedium,
                    autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 13.sp),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        return
    }
    FilledTonalButton(
        onClick = action.onClick,
        // 按下时圆角收紧
        shapes = ButtonDefaults.shapes(
            shape = MaterialTheme.shapes.extraLarge,
            pressedShape = MaterialTheme.shapes.medium,
        ),
        modifier = modifier.heightIn(min = 88.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 16.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = action.icon,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = stringResource(action.label),
                // 四个并排时较长的译文放不下，自动缩小字号
                autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 14.sp),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// 列表项尾部的已启用数量
@Composable
internal fun CountBadge(count: Int) {
    Badge(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Text(count.toString())
    }
}

@Preview(showBackground = true)
@Composable
private fun AttachmentGridPreview() {
    AttachmentGrid(
        actions = listOf(
            AttachmentAction(HugeIcons.Camera01, R.string.take_picture, Color(0xFF007AFF)) {},
            AttachmentAction(HugeIcons.Image02, R.string.photo, Color(0xFFAF52DE)) {},
            AttachmentAction(HugeIcons.Video01, R.string.video, Color(0xFFFF2D55)) {},
            AttachmentAction(HugeIcons.MusicNote03, R.string.audio, Color(0xFFFF3B30)) {},
            AttachmentAction(HugeIcons.Files02, R.string.upload_file, Color(0xFF30B0C7)) {},
        ),
        modifier = Modifier.padding(16.dp),
    )
}

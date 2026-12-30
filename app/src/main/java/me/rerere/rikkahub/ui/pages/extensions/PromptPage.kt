package me.rerere.rikkahub.ui.pages.extensions

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.Book01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.CancelCircle
import me.rerere.hugeicons.stroke.CheckmarkCircle02
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.FileImport
import me.rerere.hugeicons.stroke.Folder01
import me.rerere.hugeicons.stroke.MagicWand01
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Setting07
import me.rerere.hugeicons.stroke.Share03
import me.rerere.hugeicons.stroke.Tools
import me.rerere.rikkahub.data.datastore.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingToolbarDefaults.ScreenOffset
import androidx.compose.material3.FloatingToolbarDefaults.floatingToolbarVerticalNestedScroll
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.ModelType
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.export.LorebookSerializer
import me.rerere.rikkahub.data.export.ModeInjectionSerializer
import me.rerere.rikkahub.ui.hooks.readBooleanPreference
import me.rerere.rikkahub.ui.hooks.rememberExporter
import me.rerere.rikkahub.ui.hooks.rememberImporter
import me.rerere.rikkahub.data.model.InjectionPosition
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.data.model.SelectiveLogic
import me.rerere.rikkahub.ui.components.ai.ExtensionEmptyState
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroupIcon
import me.rerere.rikkahub.ui.components.ui.ExportDialog
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.IntTextField
import me.rerere.rikkahub.ui.components.ui.NullableIntTextField
import me.rerere.rikkahub.ui.components.ui.InsertionStrategySelector
import me.rerere.rikkahub.ui.components.ai.ModelSelector
import me.rerere.rikkahub.ui.components.ui.ItemAction
import me.rerere.rikkahub.ui.components.ui.ItemActionMenu
import me.rerere.rikkahub.ui.components.ui.PagerTab
import me.rerere.rikkahub.ui.components.ui.PagerTabs
import me.rerere.rikkahub.ui.components.ui.Tag
import me.rerere.rikkahub.ui.components.ui.TagType
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.hooks.useEditState
import me.rerere.rikkahub.ui.hooks.writeBooleanPreference
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.plus
import me.rerere.ui.components.FormItem
import me.rerere.ui.components.RikkaConfirmDialog
import me.rerere.ui.components.Select
import org.koin.androidx.compose.koinViewModel
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private enum class PromptTab(
    override val icon: ImageVector,
    @param:StringRes private val labelRes: Int,
) : PagerTab {
    MODE_INJECTIONS(HugeIcons.MagicWand01, R.string.prompt_page_mode_injection_tab),
    LOREBOOKS(HugeIcons.Book01, R.string.prompt_page_lorebook_tab),
    SEARCH(HugeIcons.Search01, R.string.prompt_search_tab);

    override val label: String
        @Composable get() = stringResource(labelRes)
}

private const val KEY_PRESET_NOTICE_DISMISSED = "preset_third_party_notice_dismissed"

@Composable
fun PromptPage(vm: PromptVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState { PromptTab.entries.size }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val context = LocalContext.current
    // 第三方内容提示每次进页面弹一次，「不再提示」后永久关闭
    var showNotice by remember { mutableStateOf(!context.readBooleanPreference(KEY_PRESET_NOTICE_DISMISSED)) }

    if (showNotice) {
        AlertDialog(
            onDismissRequest = { showNotice = false },
            title = { Text(stringResource(R.string.preset_page_notice_title)) },
            text = {
                Text(
                    text = stringResource(R.string.preset_page_third_party_notice),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(onClick = { showNotice = false }) {
                    Text(stringResource(R.string.preset_page_notice_got_it))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        context.writeBooleanPreference(KEY_PRESET_NOTICE_DISMISSED, true)
                        showNotice = false
                    }
                ) {
                    Text(stringResource(R.string.preset_page_notice_never))
                }
            },
        )
    }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                navigationIcon = { BackButton() },
                title = { Text(stringResource(R.string.prompt_page_title)) },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors,
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.topBarColors.containerColor,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            PagerTabs(
                pagerState = pagerState,
                tabs = PromptTab.entries,
                modifier = Modifier.padding(bottom = 4.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
            )

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { page ->
                when (PromptTab.entries[page]) {
                    PromptTab.MODE_INJECTIONS -> ModeInjectionTab(
                        modeInjections = settings.modeInjections,
                        onUpdate = { vm.updateSettings { latest -> latest.copy(modeInjections = it) } }
                    )

                    PromptTab.LOREBOOKS -> LorebookTab(
                        lorebooks = settings.lorebooks,
                        onUpdate = { newLorebooks ->
                            // 内嵌世界书随卡存储、注入时自动合并，无需再回写角色卡
                            vm.updateSettings { latest -> latest.copy(lorebooks = newLorebooks) }
                        },
                        settings = settings,
                        onSettingsUpdate = { fn -> vm.updateSettings(fn) }
                    )

                    PromptTab.SEARCH -> PromptSearchTab(settings, vm::saveSearchEdit)
                }
            }
        }
    }
}

@Composable
private fun ModeInjectionTab(
    modeInjections: List<PromptInjection.ModeInjection>,
    onUpdate: (List<PromptInjection.ModeInjection>) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    val lazyListState = rememberLazyListState()
    val toaster = LocalToaster.current
    val currentModeInjections by rememberUpdatedState(modeInjections)
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(modeInjections, query) { modeInjections.searchModeInjections(query) }
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        currentModeInjections.moveModeInjection(query, from.key, to.key)?.let(onUpdate)
    }
    val editState = useEditState<PromptInjection.ModeInjection> { edited ->
        val index = modeInjections.indexOfFirst { it.id == edited.id }
        if (index >= 0) {
            onUpdate(modeInjections.toMutableList().apply { set(index, edited) })
        } else {
            onUpdate(modeInjections + edited)
        }
    }
    val importSuccessMsg = stringResource(R.string.export_import_success)
    val importFailedMsg = stringResource(R.string.export_import_failed)
    val importer = rememberImporter(ModeInjectionSerializer) { result ->
        result.onSuccess { imported ->
            onUpdate(currentModeInjections + imported)
            toaster.show(importSuccessMsg)
        }.onFailure { error ->
            toaster.show(importFailedMsg.format(error.message))
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (modeInjections.isNotEmpty() || query.isNotEmpty()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                label = { Text("搜索预设分组、标题或内容") },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(HugeIcons.Cancel01, contentDescription = "清空搜索")
                        }
                    }
                },
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (matches.isEmpty() && query.isNotBlank()) {
                Text("没有匹配的预设", modifier = Modifier.align(Alignment.Center))
            } else if (modeInjections.isEmpty()) {
                ExtensionEmptyState(
                    message = stringResource(R.string.prompt_page_mode_injection_empty),
                    description = stringResource(R.string.prompt_page_empty_hint),
                    icon = HugeIcons.MagicWand01,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .floatingToolbarVerticalNestedScroll(
                            expanded = expanded,
                            onExpand = { expanded = true },
                            onCollapse = { expanded = false }
                        ),
                    contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 128.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    state = lazyListState
                ) {
                    items(matches, key = { it.id }) { injection ->
                        if (query.isNotBlank()) {
                            injection.presetGroup?.takeIf { it.isNotBlank() }?.let { group ->
                                Text(
                                    text = group,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        ReorderableItem(
                            state = reorderableState,
                            key = injection.id
                        ) { isDragging ->
                            ModeInjectionCard(
                                injection = injection,
                                modifier = Modifier
                                    .longPressDraggableHandle(enabled = query.isBlank())
                                    .graphicsLayer {
                                        if (isDragging) {
                                            scaleX = 1.05f
                                            scaleY = 1.05f
                                        }
                                    },
                                onEdit = { editState.open(injection) },
                                onDelete = { onUpdate(currentModeInjections.filterNot { it.id == injection.id }) }
                            )
                        }
                    }
                }
            }

            HorizontalFloatingToolbar(
                expanded = expanded,
                colors = CustomColors.floatingToolbarColors,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = -ScreenOffset),
                leadingContent = {
                    IconButton(onClick = { importer.importFromFile() }) {
                        Icon(HugeIcons.FileImport, null)
                    }
                    if (matches.isNotEmpty()) {
                        IconButton(onClick = { onUpdate(currentModeInjections.setModesEnabled(matches, true)) }) {
                            Icon(
                                HugeIcons.CheckmarkCircle02,
                                if (query.isBlank()) stringResource(R.string.prompt_page_enable_all) else "启用搜索结果",
                            )
                        }
                        IconButton(onClick = { onUpdate(currentModeInjections.setModesEnabled(matches, false)) }) {
                            Icon(
                                HugeIcons.CancelCircle,
                                if (query.isBlank()) stringResource(R.string.prompt_page_disable_all) else "停用搜索结果",
                            )
                        }
                    }
                },
            ) {
                Button(onClick = { editState.open(PromptInjection.ModeInjection()) }) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(HugeIcons.Add01, null)
                        AnimatedVisibility(expanded) {
                            Row {
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(stringResource(R.string.prompt_page_add_mode_injection))
                            }
                        }
                    }
                }
            }
        }
    }

    if (editState.isEditing) {
        editState.currentState?.let { state ->
            ModeInjectionEditSheet(
                injection = state,
                onDismiss = { editState.dismiss() },
                onConfirm = { editState.confirm() },
                onEdit = { editState.currentState = it }
            )
        }
    }
}

@Composable
private fun ModeInjectionCard(
    injection: PromptInjection.ModeInjection,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var showExportDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    val exporter = rememberExporter(injection, ModeInjectionSerializer)

    Card(
        onClick = onEdit,
        modifier = modifier.fillMaxWidth().extensionCardGlass(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = CustomColors.listItemColors.containerColor.extensionCardFill()
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 停用的条目图标褪成中性色
            CardGroupIcon(
                icon = HugeIcons.MagicWand01,
                containerColor = if (injection.enabled) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (injection.enabled) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = injection.name.ifEmpty { stringResource(R.string.prompt_page_unnamed) },
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Tag(type = TagType.INFO) {
                        Text(getPositionLabel(injection.position))
                    }
                    Tag(type = TagType.DEFAULT) {
                        Text(stringResource(R.string.prompt_page_priority_format, injection.priority))
                    }
                    if (!injection.enabled) {
                        Tag(type = TagType.WARNING) {
                            Text(stringResource(R.string.prompt_page_disabled))
                        }
                    }
                }
            }
            ItemActionMenu(
                actions = listOf(
                    ItemAction(
                        text = stringResource(R.string.export_title),
                        icon = HugeIcons.Share03,
                        onClick = { showExportDialog = true },
                    ),
                    ItemAction(
                        text = stringResource(R.string.prompt_page_delete),
                        icon = HugeIcons.Delete01,
                        destructive = true,
                        onClick = { showDeleteDialog = true },
                    ),
                )
            )
        }
    }

    RikkaConfirmDialog(
        show = showDeleteDialog,
        title = stringResource(R.string.confirm_delete),
        confirmText = stringResource(R.string.delete),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            showDeleteDialog = false
            onDelete()
        },
        onDismiss = { showDeleteDialog = false },
    ) {
        Text(stringResource(R.string.common_delete_confirm_message, injection.name))
    }

    if (showExportDialog) {
        ExportDialog(
            exporter = exporter,
            onDismiss = { showExportDialog = false }
        )
    }
}

@Composable
internal fun ModeInjectionEditSheet(
    injection: PromptInjection.ModeInjection,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    initialContentMatch: IntRange? = null,
    onEdit: (PromptInjection.ModeInjection) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetGesturesEnabled = false,
        dragHandle = {
            IconButton(onClick = {
                scope.launch {
                    sheetState.hide()
                    onDismiss()
                }
            }) {
                Icon(HugeIcons.ArrowDown01, null)
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.prompt_page_edit_mode_injection),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedTextField(
                    value = injection.name,
                    onValueChange = { onEdit(injection.copy(name = it)) },
                    label = { Text(stringResource(R.string.prompt_page_name)) },
                    modifier = Modifier.fillMaxWidth()
                )

                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_enabled)) },
                    tail = {
                        Switch(
                            checked = injection.enabled,
                            onCheckedChange = { onEdit(injection.copy(enabled = it)) }
                        )
                    }
                )

                IntTextField(
                    value = injection.priority,
                    onValueChange = { onEdit(injection.copy(priority = it)) },
                    label = { Text(stringResource(R.string.prompt_page_priority_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )

                Text(
                    stringResource(R.string.prompt_page_injection_position),
                    style = MaterialTheme.typography.titleSmall
                )
                InjectionPositionSelector(
                    position = injection.position,
                    onSelect = { onEdit(injection.copy(position = it)) }
                )

                AnimatedVisibility(visible = injection.position == InjectionPosition.AT_DEPTH) {
                    IntTextField(
                        value = injection.injectDepth,
                        onValueChange = { onEdit(injection.copy(injectDepth = it)) },
                        label = { Text(stringResource(R.string.prompt_page_inject_depth)) },
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }

                AnimatedVisibility(visible = injection.position.usesStandaloneMessage()) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            stringResource(R.string.prompt_page_injection_role),
                            style = MaterialTheme.typography.titleSmall
                        )
                        InjectionRoleSelector(
                            role = injection.role,
                            onSelect = { onEdit(injection.copy(role = it)) }
                        )
                    }
                }

                PromptContentField(
                    value = injection.content,
                    onValueChange = { onEdit(injection.copy(content = it)) },
                    initialMatch = initialContentMatch,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    minLines = 5
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.prompt_page_cancel))
                }
                Button(onClick = onConfirm) {
                    Text(stringResource(R.string.prompt_page_confirm))
                }
            }
        }
    }
}

@Composable
private fun InjectionPositionSelector(
    position: InjectionPosition,
    onSelect: (InjectionPosition) -> Unit
) {
    Select(
        options = InjectionPosition.entries,
        selectedOption = position,
        onOptionSelected = onSelect,
        optionToString = { getPositionLabel(it) },
        modifier = Modifier.fillMaxWidth()
    )
}

private fun InjectionPosition.usesStandaloneMessage(): Boolean = when (this) {
    InjectionPosition.BEFORE_SYSTEM_PROMPT,
    InjectionPosition.AFTER_SYSTEM_PROMPT,
    InjectionPosition.BEFORE_CHARACTER,
    InjectionPosition.AFTER_CHARACTER,
    // outlet 不注入任何位置，仅经 {{outlet::name}} 宏引用展开
    InjectionPosition.OUTLET -> false

    InjectionPosition.ANTAGONIZE,
    InjectionPosition.TOP_OF_CHAT,
    InjectionPosition.BOTTOM_OF_CHAT,
    InjectionPosition.AFTER_DIALOG,
    InjectionPosition.AT_DEPTH,
    InjectionPosition.AUTHOR_NOTE,
    InjectionPosition.BEFORE_AUTHOR_NOTE,
    InjectionPosition.AFTER_AUTHOR_NOTE,
    InjectionPosition.EM_TOP,
    InjectionPosition.EM_BOTTOM -> true
}

@Composable
private fun getPositionLabel(position: InjectionPosition): String = when (position) {
    InjectionPosition.BEFORE_SYSTEM_PROMPT -> stringResource(R.string.prompt_page_position_before_system)
    InjectionPosition.AFTER_SYSTEM_PROMPT -> stringResource(R.string.prompt_page_position_after_system)
    InjectionPosition.BEFORE_CHARACTER -> stringResource(R.string.prompt_page_position_before_character)
    InjectionPosition.AFTER_CHARACTER -> stringResource(R.string.prompt_page_position_after_character)
    InjectionPosition.ANTAGONIZE -> stringResource(R.string.prompt_page_position_antagonize)
    InjectionPosition.TOP_OF_CHAT -> stringResource(R.string.prompt_page_position_top_of_chat)
    InjectionPosition.BOTTOM_OF_CHAT -> stringResource(R.string.prompt_page_position_bottom_of_chat)
    InjectionPosition.AFTER_DIALOG -> stringResource(R.string.prompt_page_position_after_dialog)
    InjectionPosition.AT_DEPTH -> stringResource(R.string.prompt_page_position_at_depth)
    InjectionPosition.AUTHOR_NOTE -> stringResource(R.string.prompt_page_position_author_note)
    InjectionPosition.BEFORE_AUTHOR_NOTE -> stringResource(R.string.prompt_page_position_before_author_note)
    InjectionPosition.AFTER_AUTHOR_NOTE -> stringResource(R.string.prompt_page_position_after_author_note)
    InjectionPosition.EM_TOP -> stringResource(R.string.prompt_page_pos_em_top)
    InjectionPosition.EM_BOTTOM -> stringResource(R.string.prompt_page_pos_em_bottom)
    InjectionPosition.OUTLET -> stringResource(R.string.prompt_page_pos_outlet)
}

@Composable
private fun InjectionRoleSelector(
    role: MessageRole,
    onSelect: (MessageRole) -> Unit,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    Select(
        options = listOf(MessageRole.SYSTEM, MessageRole.USER, MessageRole.ASSISTANT),
        selectedOption = role,
        onOptionSelected = onSelect,
        optionToString = { getRoleLabel(it) },
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun getRoleLabel(role: MessageRole): String = when (role) {
    MessageRole.SYSTEM -> stringResource(R.string.prompt_page_role_system)
    MessageRole.USER -> stringResource(R.string.prompt_page_role_user)
    MessageRole.ASSISTANT -> stringResource(R.string.prompt_page_role_assistant)
    else -> role.name
}

// ==================== Lorebook Tab ====================

@Composable
private fun LorebookTab(
    lorebooks: List<Lorebook>,
    onUpdate: (List<Lorebook>) -> Unit,
    settings: Settings,
    onSettingsUpdate: ((Settings) -> Settings) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    val lazyListState = rememberLazyListState()
    val toaster = LocalToaster.current
    val currentLorebooks by rememberUpdatedState(lorebooks)
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        // 用最新列表而非首次组合的快照，拖拽中列表变化不再越界
        val current = currentLorebooks
        if (from.index in current.indices && to.index in 0..current.size) {
            val newList = current.toMutableList()
            val item = newList.removeAt(from.index)
            newList.add(to.index, item)
            onUpdate(newList)
        }
    }
    val editState = useEditState<Lorebook> { edited ->
        val index = lorebooks.indexOfFirst { it.id == edited.id }
        if (index >= 0) {
            onUpdate(lorebooks.toMutableList().apply { set(index, edited) })
        } else {
            onUpdate(lorebooks + edited)
        }
    }
    val importSuccessMsg = stringResource(R.string.export_import_success)
    val importFailedMsg = stringResource(R.string.export_import_failed)
    val presetFolderName = stringResource(R.string.tavern_regex_preset_folder)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 自定义导入流程：世界书/预设（prompts）→ 世界书，预设里的正则脚本 → 全局正则分组。
    // 走 LorebookSerializer 的通用导入拿不到正则，故这里读一次 JSON 两处都用。
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()?.use { it.readText() }
                        ?: error(importFailedMsg)
                    val fileName = LorebookSerializer.getUriFileName(context, uri)?.removeSuffix(".json")
                    LorebookSerializer.importWithPresetRegexes(json, fileName, presetFolderName)
                }
            }
            result.onSuccess { imported ->
                onSettingsUpdate(imported::applyTo)
                toaster.show(importSuccessMsg)
            }.onFailure { error ->
                toaster.show(importFailedMsg.format(error.message))
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 全局世界书设置：放在 LazyColumn 外面。LazyColumn item 内的高度动画不会逐帧
        // 传播给列表布局（动画结束瞬间高度突变，下方条目会弹一下）；移出来用普通 Column
        // 布局，AnimatedVisibility 标准高度动画逐帧生效，列表只随视口高度平滑变化。
        var worldInfoSettingsExpanded by rememberSaveable { mutableStateOf(false) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TextButton(
                onClick = { worldInfoSettingsExpanded = !worldInfoSettingsExpanded },
            ) {
                Icon(
                    imageVector = HugeIcons.Setting07,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    text = stringResource(R.string.prompt_page_world_info_settings_button),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            AnimatedVisibility(
                visible = worldInfoSettingsExpanded,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            ) {
            // 限高 + 可滚动：设置项多（尤其向量存储展开后）会超出视口，
            // 不限高会把下方列表挤没且自身无法滚动，表现为"卡死"
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
            CardGroup(
                modifier = Modifier.animateContentSize(animationSpec = tween(durationMillis = 200)),
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.prompt_page_world_info_global_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = stringResource(R.string.prompt_page_world_info_global_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.prompt_page_world_info_depth_title), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.prompt_page_world_info_depth_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IntTextField(
                            value = settings.worldInfoDepth,
                            onValueChange = { v -> onSettingsUpdate { it.copy(worldInfoDepth = v.coerceIn(0, 1000)) } },
                            modifier = Modifier.width(84.dp),
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.prompt_page_world_info_budget_title), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.prompt_page_world_info_budget_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IntTextField(
                            value = settings.worldInfoBudget,
                            onValueChange = { v -> onSettingsUpdate { it.copy(worldInfoBudget = v.coerceIn(0, 100)) } },
                            modifier = Modifier.width(84.dp),
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.prompt_page_world_info_budget_cap_title), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.prompt_page_world_info_budget_cap_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IntTextField(
                            value = settings.worldInfoBudgetCap,
                            onValueChange = { v -> onSettingsUpdate { it.copy(worldInfoBudgetCap = v.coerceIn(0, 100000)) } },
                            modifier = Modifier.width(84.dp),
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.prompt_page_world_info_min_activations_title), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.prompt_page_world_info_min_activations_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IntTextField(
                            value = settings.worldInfoMinActivations,
                            onValueChange = { v -> onSettingsUpdate { it.copy(worldInfoMinActivations = v.coerceIn(0, 50)) } },
                            modifier = Modifier.width(84.dp),
                        )
                    }
                }
                if (settings.worldInfoMinActivations > 0) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.prompt_page_world_info_min_activations_depth_title), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    stringResource(R.string.prompt_page_world_info_min_activations_depth_desc),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IntTextField(
                                value = settings.worldInfoMinActivationsDepthMax,
                                onValueChange = { v -> onSettingsUpdate { it.copy(worldInfoMinActivationsDepthMax = v.coerceIn(0, 1000)) } },
                                modifier = Modifier.width(84.dp),
                            )
                        }
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.prompt_page_world_info_recursive_title), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.prompt_page_world_info_recursive_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.worldInfoRecursive,
                            onCheckedChange = { v -> onSettingsUpdate { it.copy(worldInfoRecursive = v) } },
                        )
                    }
                }
                if (settings.worldInfoRecursive) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.prompt_page_world_info_max_recursion_title), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    stringResource(R.string.prompt_page_world_info_max_recursion_desc),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IntTextField(
                                value = settings.worldInfoMaxRecursionSteps,
                                onValueChange = { v -> onSettingsUpdate { it.copy(worldInfoMaxRecursionSteps = v.coerceIn(0, 20)) } },
                                modifier = Modifier.width(84.dp),
                            )
                        }
                    }
                }
                item {
                    // 插入策略选项较多，放到整行选择区，避免在行尾被挤压换行
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.prompt_page_world_info_strategy_title),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(R.string.prompt_page_world_info_strategy_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        InsertionStrategySelector(
                            selected = settings.worldInfoCharacterStrategy,
                            onSelect = { v -> onSettingsUpdate { it.copy(worldInfoCharacterStrategy = v) } },
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.prompt_page_world_info_overflow_title), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.prompt_page_world_info_overflow_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.worldInfoOverflowAlert,
                            onCheckedChange = { v -> onSettingsUpdate { it.copy(worldInfoOverflowAlert = v) } },
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.prompt_page_world_info_group_scoring_title), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.prompt_page_world_info_group_scoring_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.worldInfoUseGroupScoring,
                            onCheckedChange = { v -> onSettingsUpdate { it.copy(worldInfoUseGroupScoring = v) } },
                        )
                    }
                }
                item {
                    // 向量检索（Vector Storage）：vectorized 条目按语义相似度激活
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.prompt_page_vector_storage_title), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.prompt_page_vector_storage_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.vectorStorageEnabled,
                            onCheckedChange = { v -> onSettingsUpdate { it.copy(vectorStorageEnabled = v) } },
                        )
                    }
                }
                if (settings.vectorStorageEnabled) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.prompt_page_vector_storage_model),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = stringResource(R.string.prompt_page_vector_storage_model_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ModelSelector(
                                modelId = settings.vectorStorageModelId,
                                providers = settings.providers,
                                type = ModelType.EMBEDDING,
                                onSelect = { v -> onSettingsUpdate { it.copy(vectorStorageModelId = v.id) } },
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.prompt_page_vector_storage_scan_depth), style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        stringResource(R.string.prompt_page_vector_storage_scan_depth_desc),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IntTextField(
                                    value = settings.vectorStorageScanDepth,
                                    onValueChange = { v -> onSettingsUpdate { it.copy(vectorStorageScanDepth = v.coerceIn(1, 100)) } },
                                    modifier = Modifier.width(84.dp),
                                )
                            }
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = stringResource(R.string.prompt_page_vector_storage_threshold, (settings.vectorStorageThreshold * 100).roundToInt()),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = stringResource(R.string.prompt_page_vector_storage_threshold_desc),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Slider(
                                    value = settings.vectorStorageThreshold,
                                    onValueChange = { v -> onSettingsUpdate { it.copy(vectorStorageThreshold = (v * 100).roundToInt() / 100f) } },
                                    valueRange = 0.05f..0.95f,
                                    steps = 17,
                                )
                            }
                        }
                    }
                }
            }
            }
            }
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .floatingToolbarVerticalNestedScroll(
                    expanded = expanded,
                    onExpand = { expanded = true },
                    onCollapse = { expanded = false }
                ),
            contentPadding = PaddingValues(16.dp) + PaddingValues(bottom = 128.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            state = lazyListState
        ) {
            if (lorebooks.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillParentMaxHeight(0.8f)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.prompt_page_lorebook_empty),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.prompt_page_empty_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            } else {
                items(lorebooks, key = { it.id }) { book ->
                    ReorderableItem(
                        state = reorderableState,
                        key = book.id
                    ) { isDragging ->
                        LorebookCard(
                            book = book,
                            modifier = Modifier
                                .longPressDraggableHandle()
                                .graphicsLayer {
                                    if (isDragging) {
                                        scaleX = 1.05f
                                        scaleY = 1.05f
                                    }
                                },
                            onEdit = { editState.open(book) },
                            onDelete = { onUpdate(lorebooks - book) }
                        )
                    }
                }
            }
        }
        }

        HorizontalFloatingToolbar(
            expanded = expanded,
            colors = CustomColors.floatingToolbarColors,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = -ScreenOffset),
            leadingContent = {
                IconButton(onClick = { importer.launch(arrayOf("*/*")) }) {
                    Icon(HugeIcons.FileImport, null)
                }
            },
        ) {
            Button(onClick = { editState.open(Lorebook()) }) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(HugeIcons.Add01, null)
                    AnimatedVisibility(expanded) {
                        Row {
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(stringResource(R.string.prompt_page_add_lorebook))
                        }
                    }
                }
            }
        }
    }

    if (editState.isEditing) {
        editState.currentState?.let { state ->
            LorebookEditSheet(
                book = state,
                onDismiss = { editState.dismiss() },
                onConfirm = { editState.confirm() },
                onEdit = { editState.currentState = it }
            )
        }
    }
}

@Composable
private fun LorebookCard(
    book: Lorebook,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var showExportDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    val exporter = rememberExporter(book, LorebookSerializer)

    Card(
        onClick = onEdit,
        modifier = modifier.fillMaxWidth().extensionCardGlass(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = CustomColors.listItemColors.containerColor.extensionCardFill()
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 停用的条目图标褪成中性色
            CardGroupIcon(
                icon = HugeIcons.Book01,
                containerColor = if (book.enabled) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (book.enabled) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = book.name.ifEmpty { stringResource(R.string.prompt_page_unnamed_lorebook) },
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (book.description.isNotEmpty()) {
                    Text(
                        text = book.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Tag(type = TagType.INFO) {
                        Text(
                            stringResource(
                                R.string.prompt_page_entries_count_format,
                                book.entries.size
                            )
                        )
                    }
                    if (!book.enabled) {
                        Tag(type = TagType.WARNING) {
                            Text(stringResource(R.string.prompt_page_disabled))
                        }
                    }
                }
            }
            ItemActionMenu(
                actions = listOf(
                    ItemAction(
                        text = stringResource(R.string.export_title),
                        icon = HugeIcons.Share03,
                        onClick = { showExportDialog = true },
                    ),
                    ItemAction(
                        text = stringResource(R.string.prompt_page_delete),
                        icon = HugeIcons.Delete01,
                        destructive = true,
                        onClick = { showDeleteDialog = true },
                    ),
                )
            )
        }
    }

    RikkaConfirmDialog(
        show = showDeleteDialog,
        title = stringResource(R.string.confirm_delete),
        confirmText = stringResource(R.string.delete),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            showDeleteDialog = false
            onDelete()
        },
        onDismiss = { showDeleteDialog = false },
    ) {
        Text(stringResource(R.string.common_delete_confirm_message, book.name))
    }

    if (showExportDialog) {
        ExportDialog(
            exporter = exporter,
            onDismiss = { showExportDialog = false }
        )
    }
}

internal fun mergeLorebookGroupEdits(
    entries: List<PromptInjection.RegexInjection>,
    selected: List<PromptInjection.RegexInjection>,
    edited: PromptInjection.RegexInjection,
): List<PromptInjection.RegexInjection> {
    val original = selected.firstOrNull() ?: return entries
    if (original == edited) return entries
    val ids = selected.mapTo(hashSetOf()) { it.id }
    return entries.map { entry ->
        if (entry.id !in ids) return@map entry
        // Compare against the opening template, preserving each entry's other values.
        fun <T> merge(field: (PromptInjection.RegexInjection) -> T): T =
            if (field(original) == field(edited)) field(entry) else field(edited)

        entry.copy(
            group = merge { it.group },
            enabled = merge { it.enabled },
            priority = merge { it.priority },
            position = merge { it.position },
            injectDepth = merge { it.injectDepth },
            useGroupScoring = merge { it.useGroupScoring },
            automationId = merge { it.automationId },
            displayIndex = merge { it.displayIndex },
            displayPosition = merge { it.displayPosition },
            triggers = merge { it.triggers },
            ignoreBudget = merge { it.ignoreBudget },
            matchCharacterDescription = merge { it.matchCharacterDescription },
            matchCharacterPersonality = merge { it.matchCharacterPersonality },
            matchCharacterDepthPrompt = merge { it.matchCharacterDepthPrompt },
            matchScenario = merge { it.matchScenario },
            matchCreatorNotes = merge { it.matchCreatorNotes },
            matchPersonaDescription = merge { it.matchPersonaDescription },
            useProbability = merge { it.useProbability },
            probability = merge { it.probability },
            sticky = merge { it.sticky },
            cooldown = merge { it.cooldown },
            role = merge { it.role },
            content = merge { it.content },
            groupWeight = merge { it.groupWeight },
            groupOverride = merge { it.groupOverride },
            constantActive = merge { it.constantActive },
            scanDepth = merge { it.scanDepth },
            useRegex = merge { it.useRegex },
            caseSensitive = merge { it.caseSensitive },
            matchWholeWords = merge { it.matchWholeWords },
            selective = merge { it.selective },
            selectiveLogic = merge { it.selectiveLogic },
            delay = merge { it.delay },
            excludeRecursion = merge { it.excludeRecursion },
            preventRecursion = merge { it.preventRecursion },
            delayUntilRecursion = merge { it.delayUntilRecursion },
            outletName = merge { it.outletName },
            vectorized = merge { it.vectorized },
        )
    }
}

private fun Pair<Int, String>?.activeFor(current: String): String? =
    this?.takeIf { it.first == current.hashCode() }?.second

internal fun mergeLorebookInlineDrafts(
    book: Lorebook,
    inlineDrafts: Map<kotlin.uuid.Uuid, Pair<Int, String>>,
    nameDrafts: Map<kotlin.uuid.Uuid, Pair<Int, String>>,
): Lorebook {
    if (inlineDrafts.isEmpty() && nameDrafts.isEmpty()) return book
    var changed = false
    val entries = book.entries.map { entry ->
        val content = inlineDrafts[entry.id].activeFor(entry.content) ?: entry.content
        val name = nameDrafts[entry.id].activeFor(entry.name) ?: entry.name
        if (content == entry.content && name == entry.name) return@map entry
        changed = true
        entry.copy(content = content, name = name)
    }
    return if (changed) book.copy(entries = entries) else book
}

private enum class EntryOrder(val label: String) {
    ORIGINAL("原顺序"), NAME("名称 ↑"), PRIORITY("优先级 ↓")
}

@Composable
internal fun LorebookEditSheet(
    book: Lorebook,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    onEdit: (Lorebook) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf(EntryOrder.ORIGINAL) }
    var expandedGroups by rememberSaveable { mutableStateOf(listOf<String>()) }
    // 名称和正文分别按条目保存原值哈希和草稿，滚出视口后仍能一起提交。
    val draftSaver = remember {
        Saver<SnapshotStateMap<kotlin.uuid.Uuid, Pair<Int, String>>, ArrayList<String>>(
            save = { map ->
                val out = ArrayList<String>(map.size * 3)
                var chars = 0
                for ((id, pair) in map) {
                    val draft = pair.second
                    if (chars + draft.length > 32_768) continue
                    out.add(id.toString())
                    out.add(pair.first.toString())
                    out.add(draft)
                    chars += draft.length
                }
                out
            },
            restore = { saved ->
                mutableStateMapOf<kotlin.uuid.Uuid, Pair<Int, String>>().apply {
                    var i = 0
                    while (i + 2 < saved.size) {
                        val id = kotlin.uuid.Uuid.parseOrNull(saved[i])
                        val hash = saved[i + 1].toIntOrNull()
                        if (id != null && hash != null) {
                            put(id, hash to saved[i + 2])
                        }
                        i += 3
                    }
                }
            },
        )
    }
    val inlineDrafts = rememberSaveable(book.id, saver = draftSaver) { mutableStateMapOf() }
    val nameDrafts = rememberSaveable(book.id, saver = draftSaver) { mutableStateMapOf() }
    val groups = remember(book.entries) {
        book.entries.groupBy { it.group.ifBlank { "" } }
    }
    val search = query.trim()
    var collapsedResults by remember(search) { mutableStateOf(emptySet<String>()) }
    var matches by remember(book.entries, search) {
        mutableStateOf<Set<kotlin.uuid.Uuid>?>(if (search.isEmpty()) null else emptySet())
    }
    LaunchedEffect(book.entries, search) {
        matches = if (search.isEmpty()) null else withContext(Dispatchers.Default) {
            book.entries.filter { entry ->
                ensureActive()
                entry.name.contains(search, ignoreCase = true) ||
                    entry.group.contains(search, ignoreCase = true) ||
                    entry.keywords.any { it.contains(search, ignoreCase = true) } ||
                    entry.secondaryKeys.any { it.contains(search, ignoreCase = true) } ||
                    entry.content.contains(search, ignoreCase = true)
            }.mapTo(mutableSetOf()) { it.id }
        }
    }
    val sections = remember(groups, matches, order) {
        val ids = matches
        groups.mapNotNull { (name, entries) ->
            val filtered = if (ids == null) entries else entries.filter { it.id in ids }
            if (filtered.isEmpty()) return@mapNotNull null
            name to when (order) {
                EntryOrder.ORIGINAL -> filtered
                EntryOrder.NAME -> filtered.sortedBy { it.name }
                EntryOrder.PRIORITY -> filtered.sortedByDescending { it.priority }
            }
        }.sortedBy { it.first.isEmpty() }
    }
    val entryEditState = useEditState<PromptInjection.RegexInjection> { edited ->
        val index = book.entries.indexOfFirst { it.id == edited.id }
        if (index >= 0) {
            onEdit(book.copy(entries = book.entries.toMutableList().apply { set(index, edited) }))
        } else {
            onEdit(book.copy(entries = book.entries + edited))
        }
    }
    var groupEditState by remember {
        mutableStateOf<List<PromptInjection.RegexInjection>?>(null)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetGesturesEnabled = false,
        dragHandle = {
            IconButton(onClick = {
                scope.launch {
                    sheetState.hide()
                    onDismiss()
                }
            }) {
                Icon(HugeIcons.ArrowDown01, null)
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.95f)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.prompt_page_edit_lorebook),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("lorebook-detail"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "metadata") {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        OutlinedTextField(
                            value = book.name,
                            onValueChange = { onEdit(book.copy(name = it)) },
                            label = { Text(stringResource(R.string.prompt_page_name)) },
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = book.description,
                            onValueChange = { onEdit(book.copy(description = it)) },
                            label = { Text(stringResource(R.string.prompt_page_description)) },
                            modifier = Modifier.fillMaxWidth()
                        )

                        FormItem(
                            label = { Text(stringResource(R.string.prompt_page_enabled)) },
                            tail = {
                                Switch(
                                    checked = book.enabled,
                                    onCheckedChange = { onEdit(book.copy(enabled = it)) }
                                )
                            }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                stringResource(R.string.prompt_page_entries_format, book.entries.size),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            if (book.entries.isNotEmpty()) {
                                IconButton(
                                    onClick = { onEdit(book.copy(entries = book.entries.map { it.copy(enabled = true) })) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        HugeIcons.CheckmarkCircle02,
                                        stringResource(R.string.prompt_page_enable_all_entries),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { onEdit(book.copy(entries = book.entries.map { it.copy(enabled = false) })) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        HugeIcons.CancelCircle,
                                        stringResource(R.string.prompt_page_disable_all_entries),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            FilledTonalIconButton(onClick = {
                                entryEditState.open(PromptInjection.RegexInjection())
                            }) {
                                Icon(HugeIcons.Add01, stringResource(R.string.prompt_page_add_entry))
                            }
                        }
                    }
                }
                item(key = "filter") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text("搜索条目") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Select(
                            options = EntryOrder.entries,
                            selectedOption = order,
                            onOptionSelected = { order = it },
                            optionToString = { it.label },
                            modifier = Modifier.width(132.dp),
                        )
                    }
                }
                sections.forEachIndexed { index, (name, entries) ->
                    val expanded = when {
                        name.isEmpty() -> true
                        search.isNotEmpty() && matches != null -> name !in collapsedResults
                        else -> name in expandedGroups
                    }
                    item(key = "group:$name", contentType = "header") {
                        if (name.isEmpty()) {
                            Text(
                                text = stringResource(R.string.prompt_page_no_group),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        } else {
                            LorebookGroupHeader(
                                groupName = name,
                                groupIndex = index,
                                entries = entries,
                                expanded = expanded,
                                onToggle = {
                                    if (search.isNotEmpty()) {
                                        collapsedResults = if (expanded) collapsedResults + name else collapsedResults - name
                                    } else {
                                        expandedGroups = if (expanded) expandedGroups - name else expandedGroups + name
                                    }
                                },
                                onGroupSettings = { groupEditState = entries },
                                onAddEntry = { entryEditState.open(PromptInjection.RegexInjection(group = name)) },
                            )
                        }
                    }
                    if (expanded) {
                        items(entries, key = { "entry:${it.id}" }, contentType = { "entry" }) { entry ->
                            Box(Modifier.padding(start = if (name.isEmpty()) 0.dp else 8.dp)) {
                                RegexInjectionEntryCard(
                                    entry = entry,
                                    nameDraft = nameDrafts[entry.id].activeFor(entry.name),
                                    onNameDraftChange = { name ->
                                        if (name == null) nameDrafts.remove(entry.id)
                                        else nameDrafts[entry.id] = entry.name.hashCode() to name
                                    },
                                    inlineDraft = inlineDrafts[entry.id].activeFor(entry.content),
                                    onStartInlineDraft = {
                                        inlineDrafts[entry.id] = entry.content.hashCode() to entry.content
                                    },
                                    onChangeInlineDraft = { next ->
                                        inlineDrafts[entry.id] = entry.content.hashCode() to next
                                    },
                                    onClearInlineDraft = {
                                        inlineDrafts.remove(entry.id)
                                    },
                                    onEdit = { entryEditState.open(entry) },
                                    onDelete = {
                                        inlineDrafts.remove(entry.id)
                                        nameDrafts.remove(entry.id)
                                        onEdit(book.copy(entries = book.entries - entry))
                                    },
                                    onUpdate = { edited ->
                                        if (edited.content != entry.content) {
                                            inlineDrafts.remove(entry.id)
                                        }
                                        val idx = book.entries.indexOfFirst { it.id == edited.id }
                                        if (idx >= 0) {
                                            onEdit(book.copy(entries = book.entries.toMutableList().apply { set(idx, edited) }))
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                if (sections.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = stringResource(R.string.prompt_page_no_entries),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.prompt_page_cancel))
                }
                Button(onClick = {
                    val merged = mergeLorebookInlineDrafts(book, inlineDrafts, nameDrafts)
                    if (merged !== book) onEdit(merged)
                    onConfirm()
                }) {
                    Text(stringResource(R.string.prompt_page_confirm))
                }
            }
        }
    }

    if (entryEditState.isEditing) {
        entryEditState.currentState?.let { state ->
            RegexInjectionEditDialog(
                entry = state,
                onDismiss = { entryEditState.dismiss() },
                onConfirm = { entryEditState.confirm() },
                onEdit = { entryEditState.currentState = it }
            )
        }
    }
    groupEditState?.let { selected ->
        GroupSettingsDialog(
            groupName = selected.first().group,
            entries = selected,
            onDismiss = { groupEditState = null },
            onConfirm = { newGroupName, template ->
                val updated = mergeLorebookGroupEdits(book.entries, selected, template.copy(group = newGroupName))
                onEdit(book.copy(entries = updated))
                groupEditState = null
            },
        )
    }
}

@Composable
private fun RegexInjectionEntryCard(
    entry: PromptInjection.RegexInjection,
    nameDraft: String?,
    onNameDraftChange: (String?) -> Unit,
    inlineDraft: String? = null,
    onStartInlineDraft: () -> Unit = {},
    onChangeInlineDraft: (String) -> Unit = {},
    onClearInlineDraft: () -> Unit = {},
    shape: Shape = RoundedCornerShape(20.dp),
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onUpdate: (PromptInjection.RegexInjection) -> Unit = {},
) {
    Card(
        modifier = if (!entry.enabled) Modifier.fillMaxWidth().alpha(0.5f) else Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = CustomColors.listItemColors.containerColor.extensionCardFill(0.22f)
        ),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            // 左侧 4dp 彩色装饰线
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(12.dp)
            ) {
            // 第一行：名称 + 启用开关 + 操作按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 条目名称（可点击编辑）
                if (nameDraft != null) {
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = onNameDraftChange,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        textStyle = MaterialTheme.typography.bodyMedium,
                    )
                    IconButton(
                        onClick = {
                            onUpdate(entry.copy(name = nameDraft))
                            onNameDraftChange(null)
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            HugeIcons.Add01,
                            stringResource(R.string.prompt_page_confirm),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                } else {
                    Text(
                        text = entry.name.ifEmpty { stringResource(R.string.prompt_page_unnamed_entry) },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onNameDraftChange(entry.name) },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Switch(
                    checked = entry.enabled,
                    onCheckedChange = { onUpdate(entry.copy(enabled = it)) },
                    modifier = Modifier.size(32.dp),
                )
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(HugeIcons.Tools, stringResource(R.string.prompt_page_edit), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(HugeIcons.Delete01, stringResource(R.string.prompt_page_delete), modifier = Modifier.size(18.dp))
                }
            }

            // 触发词（紧凑显示）
            if (entry.keywords.isNotEmpty() || entry.secondaryKeys.isNotEmpty()) {
                Text(
                    text = entry.keywords.joinToString(", ").let {
                        if (it.length > 100) it.take(100) + "…" else it
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            // 状态信息行: 概率 + 分组 + 权重
            Row(
                modifier = Modifier.padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "P${entry.probability}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (entry.group.isNotBlank()) {
                    Text(
                        entry.group,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    Text(
                        stringResource(R.string.prompt_page_group_weight_preview, entry.groupWeight),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
                if (entry.constantActive) {
                    Text(
                        stringResource(R.string.prompt_page_constant_preview),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            }

            // 注入内容预览（可展开编辑）：草稿由外层 Sheet 持有，滚动与重建均不丢失；外部改 content 后自动失效收起。
            val contentExpanded = inlineDraft != null
            val editContent = inlineDraft ?: ""
            Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                if (contentExpanded) {
                    OutlinedTextField(
                        value = editContent,
                        onValueChange = onChangeInlineDraft,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 80.dp, max = 200.dp),
                        textStyle = MaterialTheme.typography.bodySmall,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = onClearInlineDraft,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text(stringResource(R.string.prompt_page_cancel), style = MaterialTheme.typography.labelSmall)
                        }
                        Spacer(Modifier.width(4.dp))
                        TextButton(
                            onClick = {
                                onUpdate(entry.copy(content = editContent))
                                onClearInlineDraft()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text(stringResource(R.string.prompt_page_confirm), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                } else if (entry.content.isNotBlank()) {
                    Surface(
                        onClick = onStartInlineDraft,
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = remember(entry.content) {
                                entry.content.take(512).lineSequence().take(3).joinToString("\n")
                                    .let { if (it.length < entry.content.length) "$it…" else it }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                } else {
                    Surface(
                        onClick = onStartInlineDraft,
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.prompt_page_add_content),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}

}

@Composable
private fun LorebookGroupHeader(
    groupName: String,
    entries: List<PromptInjection.RegexInjection>,
    onGroupSettings: () -> Unit,
    expanded: Boolean,
    onToggle: () -> Unit,
    onAddEntry: () -> Unit,
    groupIndex: Int = 0,
) {
    val rotationAngle by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = tween(200),
    )

    val folderColors = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary,
    )
    val folderColor = folderColors[groupIndex % folderColors.size]

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 组头
        Card(
            colors = CardDefaults.cardColors(
                containerColor = CustomColors.listItemColors.containerColor.extensionCardFill(0.22f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    HugeIcons.ArrowRight01,
                    contentDescription = null,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = rotationAngle },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    HugeIcons.Folder01,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = folderColor,
                )
                Text(
                    text = groupName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        "${entries.size}",
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                IconButton(onClick = onGroupSettings, modifier = Modifier.size(28.dp)) {
                    Icon(HugeIcons.Tools, null, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onAddEntry, modifier = Modifier.size(28.dp)) {
                    Icon(HugeIcons.Add01, null, modifier = Modifier.size(16.dp))
                }
            }
        }

    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupSettingsDialog(
    groupName: String,
    entries: List<PromptInjection.RegexInjection>,
    onDismiss: () -> Unit,
    onConfirm: (String, PromptInjection.RegexInjection) -> Unit,
) {
    val template = remember(entries) { entries.firstOrNull() ?: PromptInjection.RegexInjection() }
    var edited by remember { mutableStateOf(template) }
    var editGroupName by remember { mutableStateOf(groupName) }
    var newKeyword by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.prompt_page_group_settings, groupName))
                IconButton(onClick = onDismiss) {
                    Icon(HugeIcons.Cancel01, null, modifier = Modifier.size(20.dp))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 组名称
                OutlinedTextField(
                    value = editGroupName,
                    onValueChange = { editGroupName = it },
                    label = { Text(stringResource(R.string.prompt_page_group)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                // 启用
                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_enabled)) },
                    tail = {
                        Switch(
                            checked = edited.enabled,
                            onCheckedChange = { edited = edited.copy(enabled = it) }
                        )
                    }
                )

                // 优先级
                IntTextField(
                    value = edited.priority,
                    onValueChange = { edited = edited.copy(priority = it) },
                    label = { Text(stringResource(R.string.prompt_page_priority_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )

                // 注入位置
                Text(stringResource(R.string.prompt_page_injection_position), style = MaterialTheme.typography.titleSmall)
                InjectionPositionSelector(
                    position = edited.position,
                    onSelect = { edited = edited.copy(position = it) }
                )

                // 深度 (depth) — 始终显示
                IntTextField(
                    value = edited.injectDepth,
                    onValueChange = { edited = edited.copy(injectDepth = it) },
                    label = { Text(stringResource(R.string.prompt_page_inject_depth)) },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )

                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_use_group_scoring)) },
                    tail = {
                        Switch(
                            checked = edited.useGroupScoring,
                            onCheckedChange = { edited = edited.copy(useGroupScoring = it) }
                        )
                    }
                )
                OutlinedTextField(
                    value = edited.automationId,
                    onValueChange = { edited = edited.copy(automationId = it) },
                    label = { Text(stringResource(R.string.prompt_page_automation_id)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    supportingText = { Text(stringResource(R.string.tavern_card_automation_id_desc)) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IntTextField(
                        value = edited.displayIndex,
                        onValueChange = { edited = edited.copy(displayIndex = it) },
                        label = { Text(stringResource(R.string.prompt_page_display_index)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                    IntTextField(
                        value = edited.displayPosition,
                        onValueChange = { edited = edited.copy(displayPosition = it) },
                        label = { Text(stringResource(R.string.prompt_page_display_position)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                }
                OutlinedTextField(
                    value = edited.triggers.joinToString(", "),
                    onValueChange = { text ->
                        edited = edited.copy(triggers = text.split(",").map { it.trim() }.filter { it.isNotBlank() })
                    },
                    label = { Text(stringResource(R.string.prompt_page_triggers)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    supportingText = { Text(stringResource(R.string.prompt_page_triggers_desc)) },
                )
                // 官方生成类型快捷多选
                val triggerOptions = listOf(
                    "normal" to stringResource(R.string.prompt_page_trigger_normal),
                    "continue" to stringResource(R.string.prompt_page_trigger_continue),
                    "impersonate" to stringResource(R.string.prompt_page_trigger_impersonate),
                    "swipe" to stringResource(R.string.prompt_page_trigger_swipe),
                    "regenerate" to stringResource(R.string.prompt_page_trigger_regenerate),
                    "quiet" to stringResource(R.string.prompt_page_trigger_quiet),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    triggerOptions.forEach { (value, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Checkbox(
                                checked = value in edited.triggers,
                                onCheckedChange = { checked ->
                                    val newTriggers = edited.triggers.toMutableSet().apply {
                                        if (checked) add(value) else remove(value)
                                    }
                                    edited = edited.copy(triggers = newTriggers.toList())
                                },
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }

                // 预算豁免（官方 ignore_budget）
                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_ignore_budget)) },
                    description = { Text(stringResource(R.string.prompt_page_ignore_budget_desc)) },
                    tail = {
                        Switch(
                            checked = edited.ignoreBudget,
                            onCheckedChange = { edited = edited.copy(ignoreBudget = it) }
                        )
                    }
                )

                // 官方 match_*：关键词扫描范围（默认只扫聊天）
                Text(
                    stringResource(R.string.prompt_page_match_scope),
                    style = MaterialTheme.typography.titleSmall,
                )
                val matchOptions = listOf(
                    "matchCharacterDescription" to stringResource(R.string.prompt_page_match_char_description),
                    "matchCharacterPersonality" to stringResource(R.string.prompt_page_match_char_personality),
                    "matchCharacterDepthPrompt" to stringResource(R.string.prompt_page_match_char_depth_prompt),
                    "matchScenario" to stringResource(R.string.prompt_page_match_scenario),
                    "matchCreatorNotes" to stringResource(R.string.prompt_page_match_creator_notes),
                    "matchPersonaDescription" to stringResource(R.string.prompt_page_match_persona),
                )
                matchOptions.forEach { (field, label) ->
                    val checked = when (field) {
                        "matchCharacterDescription" -> edited.matchCharacterDescription
                        "matchCharacterPersonality" -> edited.matchCharacterPersonality
                        "matchCharacterDepthPrompt" -> edited.matchCharacterDepthPrompt
                        "matchScenario" -> edited.matchScenario
                        "matchCreatorNotes" -> edited.matchCreatorNotes
                        else -> edited.matchPersonaDescription
                    }
                    FormItem(
                        label = { Text(label) },
                        tail = {
                            Switch(
                                checked = checked,
                                onCheckedChange = {
                                    edited = edited.copy(
                                        matchCharacterDescription = if (field == "matchCharacterDescription") it else edited.matchCharacterDescription,
                                        matchCharacterPersonality = if (field == "matchCharacterPersonality") it else edited.matchCharacterPersonality,
                                        matchCharacterDepthPrompt = if (field == "matchCharacterDepthPrompt") it else edited.matchCharacterDepthPrompt,
                                        matchScenario = if (field == "matchScenario") it else edited.matchScenario,
                                        matchCreatorNotes = if (field == "matchCreatorNotes") it else edited.matchCreatorNotes,
                                        matchPersonaDescription = if (field == "matchPersonaDescription") it else edited.matchPersonaDescription,
                                    )
                                }
                            )
                        }
                    )
                }

                // 概率
                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_probability_label)) },
                    tail = {
                        Switch(
                            checked = edited.useProbability,
                            onCheckedChange = { edited = edited.copy(useProbability = it) }
                        )
                    }
                )
                AnimatedVisibility(visible = edited.useProbability) {
                    Column {
                        Text(
                            stringResource(R.string.prompt_page_probability, edited.probability),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Slider(
                            value = edited.probability.toFloat(),
                            onValueChange = { edited = edited.copy(probability = it.toInt()) },
                            valueRange = 0f..100f,
                            steps = 99,
                        )
                    }
                }

                // 粘性 + 冷却
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IntTextField(
                        value = edited.sticky,
                        onValueChange = { edited = edited.copy(sticky = it) },
                        label = { Text(stringResource(R.string.prompt_page_sticky)) },
                        supportingText = { Text(stringResource(R.string.prompt_page_sticky_desc)) },
                        suffix = { Text(stringResource(R.string.prompt_page_rounds_suffix), style = MaterialTheme.typography.bodySmall) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                    )
                    IntTextField(
                        value = edited.cooldown,
                        onValueChange = { edited = edited.copy(cooldown = it) },
                        label = { Text(stringResource(R.string.prompt_page_cooldown)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                }

                // 注入角色
                AnimatedVisibility(visible = edited.position.usesStandaloneMessage()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.prompt_page_injection_role), style = MaterialTheme.typography.titleSmall)
                        InjectionRoleSelector(
                            role = edited.role,
                            onSelect = { edited = edited.copy(role = it) }
                        )
                    }
                }

                // 注入内容
                OutlinedTextField(
                    value = edited.content,
                    onValueChange = { edited = edited.copy(content = it) },
                    label = { Text(stringResource(R.string.prompt_page_injection_content)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    minLines = 3,
                )

                // 组权重 + 覆盖
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IntTextField(
                        value = edited.groupWeight,
                        onValueChange = { edited = edited.copy(groupWeight = it) },
                        label = { Text(stringResource(R.string.prompt_page_group_weight)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                    FormItem(
                        modifier = Modifier.weight(1f),
                        label = { Text(stringResource(R.string.prompt_page_group_override)) },
                        tail = {
                            Switch(
                                checked = edited.groupOverride,
                                onCheckedChange = { edited = edited.copy(groupOverride = it) }
                            )
                        }
                    )
                }

                // 常驻激活
                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_constant_active)) },
                    description = { Text(stringResource(R.string.prompt_page_constant_active_desc)) },
                    tail = {
                        Switch(
                            checked = edited.constantActive,
                            onCheckedChange = { edited = edited.copy(constantActive = it) }
                        )
                    }
                )

                // 扫描深度（留空 = 用全局默认，官方 world_info_depth=2）
                NullableIntTextField(
                    value = edited.scanDepth,
                    onValueChange = { edited = edited.copy(scanDepth = it) },
                    label = { Text(stringResource(R.string.prompt_page_scan_depth)) },
                    placeholder = { Text(stringResource(R.string.prompt_page_scan_depth_global)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(editGroupName, edited) }) {
                Text(stringResource(R.string.prompt_page_apply_to_group, entries.size))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.prompt_page_cancel))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RegexInjectionEditDialog(
    entry: PromptInjection.RegexInjection,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    initialMatch: PromptMatch? = null,
    onEdit: (PromptInjection.RegexInjection) -> Unit
) {
    var newKeyword by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.prompt_page_edit_entry)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = entry.name,
                    onValueChange = { onEdit(entry.copy(name = it)) },
                    label = { Text(stringResource(R.string.prompt_page_name)) },
                    modifier = Modifier.fillMaxWidth()
                )

                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_enabled)) },
                    tail = {
                        Switch(
                            checked = entry.enabled,
                            onCheckedChange = { onEdit(entry.copy(enabled = it)) }
                        )
                    }
                )

                IntTextField(
                    value = entry.priority,
                    onValueChange = { onEdit(entry.copy(priority = it)) },
                    label = { Text(stringResource(R.string.prompt_page_priority_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )

                Text(
                    stringResource(R.string.prompt_page_injection_position),
                    style = MaterialTheme.typography.titleSmall
                )
                InjectionPositionSelector(
                    position = entry.position,
                    onSelect = { onEdit(entry.copy(position = it)) }
                )

                // 深度 (depth) — 始终显示
                IntTextField(
                    value = entry.injectDepth,
                    onValueChange = { onEdit(entry.copy(injectDepth = it)) },
                    label = { Text(stringResource(R.string.prompt_page_inject_depth)) },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )

                // 关键词
                Text(
                    stringResource(R.string.prompt_page_keywords_label),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.revealPromptField(initialMatch?.field == PromptField.KEYWORD),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    entry.keywords.forEach { keyword ->
                        InputChip(
                            selected = false,
                            onClick = {},
                            label = { Text(keyword) },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        onEdit(entry.copy(keywords = entry.keywords - keyword))
                                    },
                                    modifier = Modifier.size(16.dp)
                                ) {
                                    Icon(HugeIcons.Cancel01, null, modifier = Modifier.size(12.dp))
                                }
                            }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newKeyword,
                        onValueChange = { newKeyword = it },
                        label = { Text(stringResource(R.string.prompt_page_new_keyword)) },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    IconButton(
                        onClick = {
                            if (newKeyword.isNotBlank()) {
                                onEdit(entry.copy(keywords = entry.keywords + newKeyword.trim()))
                                newKeyword = ""
                            }
                        }
                    ) {
                        Icon(HugeIcons.Add01, stringResource(R.string.prompt_page_add))
                    }
                }

                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_use_regex)) },
                    tail = {
                        Switch(
                            checked = entry.useRegex,
                            onCheckedChange = { onEdit(entry.copy(useRegex = it)) }
                        )
                    }
                )

                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_case_sensitive)) },
                    tail = {
                        Switch(
                            checked = entry.caseSensitive,
                            onCheckedChange = { onEdit(entry.copy(caseSensitive = it)) }
                        )
                    }
                )

                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_match_whole_words)) },
                    tail = {
                        Switch(
                            checked = entry.matchWholeWords,
                            onCheckedChange = { onEdit(entry.copy(matchWholeWords = it)) }
                        )
                    }
                )

                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_exclude_recursion)) },
                    tail = {
                        Switch(
                            checked = entry.excludeRecursion,
                            onCheckedChange = { onEdit(entry.copy(excludeRecursion = it)) }
                        )
                    }
                )

                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_prevent_recursion)) },
                    tail = {
                        Switch(
                            checked = entry.preventRecursion,
                            onCheckedChange = { onEdit(entry.copy(preventRecursion = it)) }
                        )
                    }
                )

                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_delay_until_recursion)) },
                    tail = {
                        Switch(
                            checked = entry.delayUntilRecursion > 0,
                            onCheckedChange = { onEdit(entry.copy(delayUntilRecursion = if (it) 1 else 0)) }
                        )
                    }
                )
                AnimatedVisibility(visible = entry.delayUntilRecursion > 0) {
                    IntTextField(
                        value = entry.delayUntilRecursion,
                        onValueChange = { onEdit(entry.copy(delayUntilRecursion = it)) },
                        validate = { it > 0 },
                        label = { Text(stringResource(R.string.prompt_page_delay_until_recursion_level)) },
                        supportingText = { Text(stringResource(R.string.prompt_page_delay_until_recursion_level_desc)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // 次级关键词
                var newSecKey by remember { mutableStateOf("") }
                Text(
                    stringResource(R.string.prompt_page_secondary_keys_label),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.revealPromptField(initialMatch?.field == PromptField.SECONDARY_KEY),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    entry.secondaryKeys.forEach { keyword ->
                        InputChip(
                            selected = false,
                            onClick = {},
                            label = { Text(keyword) },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        onEdit(entry.copy(secondaryKeys = entry.secondaryKeys - keyword))
                                    },
                                    modifier = Modifier.size(16.dp)
                                ) {
                                    Icon(HugeIcons.Cancel01, null, modifier = Modifier.size(12.dp))
                                }
                            }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newSecKey,
                        onValueChange = { newSecKey = it },
                        label = { Text(stringResource(R.string.prompt_page_new_keyword)) },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    IconButton(
                        onClick = {
                            if (newSecKey.isNotBlank()) {
                                onEdit(entry.copy(secondaryKeys = entry.secondaryKeys + newSecKey.trim()))
                                newSecKey = ""
                            }
                        }
                    ) {
                        Icon(HugeIcons.Add01, stringResource(R.string.prompt_page_add))
                    }
                }

                // Selective mode
                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_selective)) },
                    description = { Text(stringResource(R.string.prompt_page_selective_desc)) },
                    tail = {
                        Switch(
                            checked = entry.selective,
                            onCheckedChange = { onEdit(entry.copy(selective = it)) }
                        )
                    }
                )

                // 当 selective 启用时，显示 selectiveLogic
                AnimatedVisibility(visible = entry.selective) {
                    CardGroup(title = { Text(stringResource(R.string.prompt_page_selective_logic)) }) {
                        // 官方 world-info.js 仅 4 档：AND_ANY / AND_ALL / NOT_ALL / NOT_ANY（主键必须先命中）
                        listOf(
                            SelectiveLogic.AND_ANY,
                            SelectiveLogic.AND_ALL,
                            SelectiveLogic.NOT_ALL,
                            SelectiveLogic.NOT_ANY,
                        ).forEach { logic ->
                            item(
                                onClick = { onEdit(entry.copy(selectiveLogic = logic)) },
                                headlineContent = {
                                    Text(
                                        when (logic) {
                                            SelectiveLogic.AND_ANY -> stringResource(R.string.prompt_page_logic_and_any)
                                            SelectiveLogic.AND_ALL -> stringResource(R.string.prompt_page_logic_and_all)
                                            SelectiveLogic.NOT_ALL -> stringResource(R.string.prompt_page_logic_not_all)
                                            SelectiveLogic.NOT_ANY -> stringResource(R.string.prompt_page_logic_not_any)
                                            SelectiveLogic.OR_ANY -> stringResource(R.string.prompt_page_logic_or_any)
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                },
                                trailingContent = {
                                    RadioButton(
                                        selected = entry.selectiveLogic == logic,
                                        onClick = { onEdit(entry.copy(selectiveLogic = logic)) },
                                    )
                                },
                            )
                        }
                    }
                }

                // 分组设置
                OutlinedTextField(
                    value = entry.group,
                    onValueChange = { onEdit(entry.copy(group = it)) },
                    label = { Text(stringResource(R.string.prompt_page_group)) },
                    modifier = Modifier.fillMaxWidth().revealPromptField(initialMatch?.field == PromptField.GROUP),
                    singleLine = true
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IntTextField(
                        value = entry.groupWeight,
                        onValueChange = { onEdit(entry.copy(groupWeight = it)) },
                        label = { Text(stringResource(R.string.prompt_page_group_weight)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    FormItem(
                        modifier = Modifier.weight(1f),
                        label = { Text(stringResource(R.string.prompt_page_group_override)) },
                        tail = {
                            Switch(
                                checked = entry.groupOverride,
                                onCheckedChange = { onEdit(entry.copy(groupOverride = it)) }
                            )
                        }
                    )
                }

                // 概率
                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_probability_label)) },
                    tail = {
                        Switch(
                            checked = entry.useProbability,
                            onCheckedChange = { onEdit(entry.copy(useProbability = it)) }
                        )
                    }
                )
                AnimatedVisibility(visible = entry.useProbability) {
                    Column {
                        Text(
                            stringResource(R.string.prompt_page_probability, entry.probability),
                            style = MaterialTheme.typography.titleSmall
                        )
                        var localProb by remember { mutableFloatStateOf(entry.probability.toFloat()) }
                        Slider(
                            value = localProb,
                            onValueChange = { localProb = it },
                            onValueChangeFinished = { onEdit(entry.copy(probability = localProb.toInt())) },
                            valueRange = 0f..100f,
                            steps = 99
                        )
                    }
                }

                // 粘性 + 冷却
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IntTextField(
                        value = entry.sticky,
                        onValueChange = { onEdit(entry.copy(sticky = it)) },
                        label = { Text(stringResource(R.string.prompt_page_sticky)) },
                        supportingText = { Text(stringResource(R.string.prompt_page_sticky_desc)) },
                        suffix = { Text(stringResource(R.string.prompt_page_rounds_suffix), style = MaterialTheme.typography.bodySmall) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                    )
                    IntTextField(
                        value = entry.cooldown,
                        onValueChange = { onEdit(entry.copy(cooldown = it)) },
                        label = { Text(stringResource(R.string.prompt_page_cooldown)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IntTextField(
                        value = entry.delay,
                        onValueChange = { onEdit(entry.copy(delay = it)) },
                        label = { Text(stringResource(R.string.prompt_page_delay)) },
                        supportingText = { Text(stringResource(R.string.prompt_page_delay_until_recursion_desc)) },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                    Spacer(Modifier.weight(1f))
                }

                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_constant_active)) },
                    description = { Text(stringResource(R.string.prompt_page_constant_active_desc)) },
                    tail = {
                        Switch(
                            checked = entry.constantActive,
                            onCheckedChange = { onEdit(entry.copy(constantActive = it)) }
                        )
                    }
                )

                // 向量检索激活（官方 vectorized）：开启后按语义相似度激活，无关键词也可
                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_vectorized)) },
                    description = { Text(stringResource(R.string.prompt_page_vectorized_desc)) },
                    tail = {
                        Switch(
                            checked = entry.vectorized,
                            onCheckedChange = { onEdit(entry.copy(vectorized = it)) }
                        )
                    }
                )

                NullableIntTextField(
                    value = entry.scanDepth,
                    onValueChange = { onEdit(entry.copy(scanDepth = it)) },
                    label = { Text(stringResource(R.string.prompt_page_scan_depth)) },
                    placeholder = { Text(stringResource(R.string.prompt_page_scan_depth_global)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                // 条目级组评分开关（官方 extensions.use_group_scoring）
                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_use_group_scoring)) },
                    description = { Text(stringResource(R.string.prompt_page_use_group_scoring_desc)) },
                    tail = {
                        Switch(
                            checked = entry.useGroupScoring,
                            onCheckedChange = { onEdit(entry.copy(useGroupScoring = it)) }
                        )
                    }
                )

                // 忽略预算（官方 extensions.ignore_budget）：溢出时仍注入
                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_ignore_budget)) },
                    description = { Text(stringResource(R.string.prompt_page_ignore_budget_desc)) },
                    tail = {
                        Switch(
                            checked = entry.ignoreBudget,
                            onCheckedChange = { onEdit(entry.copy(ignoreBudget = it)) }
                        )
                    }
                )

                // Automation ID（官方 extensions.automation_id，仅保存透传）
                OutlinedTextField(
                    value = entry.automationId,
                    onValueChange = { onEdit(entry.copy(automationId = it)) },
                    label = { Text(stringResource(R.string.prompt_page_automation_id)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                // 扫描范围（官方 extensions.match_*：把角色卡/人设字段纳入关键词扫描源）
                Text(stringResource(R.string.prompt_page_match_scope), style = MaterialTheme.typography.titleSmall)
                listOf(
                    "matchPersonaDescription" to stringResource(R.string.prompt_page_match_persona),
                    "matchCharacterDescription" to stringResource(R.string.prompt_page_match_char_description),
                    "matchCharacterPersonality" to stringResource(R.string.prompt_page_match_char_personality),
                    "matchCharacterDepthPrompt" to stringResource(R.string.prompt_page_match_char_depth_prompt),
                    "matchScenario" to stringResource(R.string.prompt_page_match_scenario),
                    "matchCreatorNotes" to stringResource(R.string.prompt_page_match_creator_notes),
                ).forEach { (field, label) ->
                    val checked = when (field) {
                        "matchPersonaDescription" -> entry.matchPersonaDescription
                        "matchCharacterDescription" -> entry.matchCharacterDescription
                        "matchCharacterPersonality" -> entry.matchCharacterPersonality
                        "matchCharacterDepthPrompt" -> entry.matchCharacterDepthPrompt
                        "matchScenario" -> entry.matchScenario
                        else -> entry.matchCreatorNotes
                    }
                    FormItem(
                        label = { Text(label) },
                        tail = {
                            Switch(
                                checked = checked,
                                onCheckedChange = {
                                    onEdit(
                                        when (field) {
                                            "matchPersonaDescription" -> entry.copy(matchPersonaDescription = it)
                                            "matchCharacterDescription" -> entry.copy(matchCharacterDescription = it)
                                            "matchCharacterPersonality" -> entry.copy(matchCharacterPersonality = it)
                                            "matchCharacterDepthPrompt" -> entry.copy(matchCharacterDepthPrompt = it)
                                            "matchScenario" -> entry.copy(matchScenario = it)
                                            else -> entry.copy(matchCreatorNotes = it)
                                        }
                                    )
                                }
                            )
                        }
                    )
                }

                AnimatedVisibility(visible = entry.position.usesStandaloneMessage()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            stringResource(R.string.prompt_page_injection_role),
                            style = MaterialTheme.typography.titleSmall
                        )
                        InjectionRoleSelector(
                            role = entry.role,
                            onSelect = { onEdit(entry.copy(role = it)) },
                            // 对话框底色和默认的按钮底色一样，换一个能分开的
                            containerColor = MaterialTheme.colorScheme.surfaceBright,
                        )
                    }
                }

                PromptContentField(
                    value = entry.content,
                    onValueChange = { onEdit(entry.copy(content = it)) },
                    initialMatch = initialMatch?.takeIf { it.field == PromptField.CONTENT }?.range,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp),
                    minLines = 4
                )
            }
        },
        confirmButton = {
            val canSave = entry.keywords.isNotEmpty() || entry.constantActive || entry.vectorized
            TextButton(
                onClick = onConfirm,
                enabled = canSave
            ) {
                Text(stringResource(R.string.prompt_page_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.prompt_page_cancel))
            }
        }
    )
}

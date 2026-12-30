package me.rerere.rikkahub.ui.components.ai

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastFilter
import androidx.compose.ui.util.fastForEach
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import me.rerere.ai.provider.Modality
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ModelType
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.filterByKeywords
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Brain02
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.DragDropHorizontal
import me.rerere.hugeicons.stroke.Favourite
import me.rerere.hugeicons.stroke.Image03
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Text
import me.rerere.hugeicons.stroke.Tools
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.ui.components.ui.AutoAIIcon
import me.rerere.rikkahub.ui.components.ui.Tag
import me.rerere.rikkahub.ui.components.ui.TagType
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.hooks.rememberSharedPreferenceString
import me.rerere.rikkahub.ui.theme.extendColors
import me.rerere.rikkahub.ui.theme.isGlass
import me.rerere.rikkahub.utils.toDp
import me.rerere.ui.icons.HeartIcon
import org.koin.compose.koinInject
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.uuid.Uuid
import me.rerere.rikkahub.ui.components.ui.ThemedIcon
import me.rerere.rikkahub.ui.context.LocalSettings

class ModelListState internal constructor(
    modelId: Uuid?,
    providers: List<ProviderSetting>,
    type: ModelType,
    fallbackToAllTypes: Boolean = false,
) {

    var modelId by mutableStateOf(modelId)
        private set

    var providers by mutableStateOf(providers)
        private set

    var type by mutableStateOf(type)
        private set

    var visible by mutableStateOf(false)
        private set

    /**
     * 实际参与过滤的模型类型集合。
     *
     * 供应商的 `/models` 接口只返回模型 id，拉回来的模型类型一律默认成 [ModelType.CHAT]，
     * 除非用户在供应商详情页手动改过。生图页若严格按 [ModelType.IMAGE] 过滤，绝大多数用户
     * 看到的会是一个空列表——"选不了模型"就是这么来的。开启 fallbackToAllTypes 后，
     * 只有当全局确实不存在该类型的模型时才退化成"除嵌入模型外全部可选"；一旦用户标了
     * 任意一个 IMAGE 模型，就恢复严格过滤，不会污染正常用法。
     *
     * 在 [update] 里算好存字段，而不是用 getter 现算：下游 `remember(providers, modelTypes)`
     * 靠引用相等判缓存，每次重组返回新 Set 会让所有过滤每帧重算。
     */
    var effectiveTypes: Set<ModelType> = setOf(type)
        private set

    /** 是否因兜底而放宽了类型过滤（列表里混着非目标类型的模型），用于给用户一句说明 */
    val isTypeFilterRelaxed: Boolean
        get() = effectiveTypes.size > 1

    val currentModel: Model?
        get() = modelId?.let { providers.findModelById(it) }

    val filteredProviders: List<ProviderSetting>
        get() = providers.fastFilter { provider ->
            provider.enabled && provider.models.fastAny { model -> model.type in effectiveTypes }
        }

    fun open() {
        visible = true
    }

    fun close() {
        visible = false
    }

    internal fun update(
        modelId: Uuid?,
        providers: List<ProviderSetting>,
        type: ModelType,
        fallbackToAllTypes: Boolean = false,
    ) {
        this.modelId = modelId
        this.providers = providers
        this.type = type
        this.effectiveTypes = resolveEffectiveTypes(providers, type, fallbackToAllTypes)
    }

    private fun resolveEffectiveTypes(
        providers: List<ProviderSetting>,
        type: ModelType,
        fallbackToAllTypes: Boolean,
    ): Set<ModelType> {
        if (!fallbackToAllTypes) return setOf(type)
        val hasExactType = providers.fastAny { provider ->
            provider.models.fastAny { it.type == type }
        }
        if (hasExactType) return setOf(type)
        return ModelType.entries.filterTo(mutableSetOf()) { it != ModelType.EMBEDDING }
    }
}

@Composable
fun rememberModelListState(
    modelId: Uuid?,
    providers: List<ProviderSetting>,
    type: ModelType,
    fallbackToAllTypes: Boolean = false,
): ModelListState {
    return remember {
        ModelListState(
            modelId = modelId,
            providers = providers,
            type = type,
            fallbackToAllTypes = fallbackToAllTypes,
        )
    }.also {
        it.update(
            modelId = modelId,
            providers = providers,
            type = type,
            fallbackToAllTypes = fallbackToAllTypes,
        )
    }
}

@Composable
fun ModelSelector(
    modelId: Uuid?,
    providers: List<ProviderSetting>,
    type: ModelType,
    modifier: Modifier = Modifier,
    onlyIcon: Boolean = false,
    allowClear: Boolean = false,
    fallbackToAllTypes: Boolean = false,
    onSelect: (Model) -> Unit
) {
    val state = rememberModelListState(
        modelId = modelId,
        providers = providers,
        type = type,
        fallbackToAllTypes = fallbackToAllTypes,
    )

    ModelSelectorButton(
        state = state,
        modifier = modifier,
        onlyIcon = onlyIcon,
        allowClear = allowClear,
        onClear = { onSelect(Model()) },
    )

    ModelListSheet(
        state = state,
        onSelect = onSelect,
    )
}

@Composable
internal fun ModelSelectorButton(
    state: ModelListState,
    modifier: Modifier = Modifier,
    onlyIcon: Boolean = false,
    allowClear: Boolean = false,
    onClear: () -> Unit = {},
    // WebView 工具条代理点击：外部要求打开原生选择器
    forceShow: Boolean = false,
    onForceShowHandled: () -> Unit = {},
) {
    // WebView 工具条代理点击：原生菜单由外部请求打开
    LaunchedEffect(forceShow) {
        if (forceShow) {
            state.open()
            onForceShowHandled()
        }
    }
    val model = state.currentModel

    if (!onlyIcon) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = {
                    state.open()
                },
                modifier = modifier
            ) {
                model?.modelId?.let {
                    AutoAIIcon(
                        it, Modifier
                            .padding(end = 4.dp)
                            .size(36.dp),
                        color = Color.Transparent
                    )
                }
                Text(
                    text = model?.displayName ?: stringResource(R.string.model_list_select_model),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (allowClear && model != null) {
                IconButton(
                    onClick = onClear,
                ) {
                    Icon(
                        imageVector = HugeIcons.Cancel01,
                        contentDescription = "Clear"
                    )
                }
            }
        }
    } else {
        // 主题可换模型选择图标（官方对应 #options_button / 模型下拉区域）
        val themeIcons = LocalSettings.current.displaySetting.themeIcons
        IconButton(
            onClick = {
                state.open()
            },
            modifier = modifier,
        ) {
            ModelSelectorOnlyIconContent(
                modelId = model?.modelId,
                themeIcons = themeIcons,
                contentDescription = stringResource(R.string.setting_model_page_chat_model),
            )
        }
    }
}

/** 纯视觉模型选择图标内容（不含点击与状态，供紧凑态退场镜像与真实按钮共享，确保 100% 视觉等价）。 */
@Composable
internal fun ModelSelectorOnlyIconContent(
    modelId: String?,
    themeIcons: me.rerere.rikkahub.data.model.ThemeIconSet,
    contentDescription: String?,
) {
    if (modelId != null) {
        AutoAIIcon(
            modifier = Modifier.size(36.dp),
            name = modelId,
            color = Color.Transparent,
        )
    } else {
        ThemedIcon(
            imageVector = HugeIcons.Brain02,
            contentDescription = contentDescription,
            imageUrl = themeIcons.effectiveModelImageUrl,
            tint = themeIcons.effectiveModelTint?.let { Color(it) },
            scale = themeIcons.effectiveModelScale,
        )
    }
}

// 显示当前模型的胶囊按钮，样式和 Select 保持一致，点击后由调用方打开模型列表
// 给了 onClear 时，选了模型后右侧显示清除按钮；placeholder 是没选模型时显示的文字
@Composable
internal fun ModelField(
    model: Model?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.model_list_select_model),
    onClear: (() -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        tonalElevation = 4.dp,
        shape = CircleShape,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (model != null) {
                AutoAIIcon(
                    name = model.modelId,
                    modifier = Modifier.size(24.dp),
                    color = Color.Transparent,
                )
            }
            Text(
                text = model?.displayName ?: placeholder,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onClear != null && model != null) {
                Icon(
                    imageVector = HugeIcons.Cancel01,
                    contentDescription = "Clear",
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onClear),
                )
            } else {
                Icon(
                    imageVector = HugeIcons.ArrowDown01,
                    contentDescription = null,
                )
            }
        }
    }
}

@Composable
fun ModelListSheet(
    state: ModelListState,
    onSelect: (Model) -> Unit,
) {
    if (!state.visible) return

    val coroutineScope = rememberCoroutineScope()
    val isGlass = me.rerere.rikkahub.ui.theme.LocalMaterialMode.current.isGlass
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    fun dismiss() {
        coroutineScope.launch {
            if (!isGlass) {
                runCatching { sheetState.hide() }
            }
            state.close()
        }
    }

    me.rerere.rikkahub.ui.theme.LiquidGlassModalBottomSheet(
        onDismissRequest = {
            state.close()
        },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .padding(8.dp)
                .fillMaxHeight(0.8f)
                // 液态玻璃同 Window 浮层外层已应用 imePadding()，内层仅在原生 ModalBottomSheet 时保留，避免双重键盘留白
                .then(if (isGlass) Modifier else Modifier.imePadding()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // 兜底放开了类型过滤，列表里会混进聊天模型——不说明的话用户不知道自己在选什么。
            if (state.isTypeFilterRelaxed) {
                Text(
                    text = stringResource(R.string.model_list_type_filter_relaxed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }

            ModelList(
                currentModel = state.modelId,
                providers = state.filteredProviders,
                modelTypes = state.effectiveTypes,
                onSelect = {
                    onSelect(it)
                    dismiss()
                },
                onDismiss = {
                    dismiss()
                }
            )
        }
    }
}

@Composable
private fun ColumnScope.ModelList(
    currentModel: Uuid? = null,
    providers: List<ProviderSetting>,
    modelTypes: Set<ModelType>,
    onSelect: (Model) -> Unit,
    onDismiss: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val settingsStore = koinInject<SettingsStore>()
    val settings = settingsStore.settingsFlow
        .collectAsStateWithLifecycle()

    // 拖动只改本地顺序、松手再写回设置，否则异步回流的设置会被拖拽库按旧布局反复改回去，看起来是来回抽搐
    var draggingFavoriteOrder by remember { mutableStateOf<List<Uuid>?>(null) }
    val favoriteModels = (draggingFavoriteOrder ?: settings.value.favoriteModels).mapNotNull { modelId ->
        val model = settings.value.providers.findModelById(modelId) ?: return@mapNotNull null
        if (model.type !in modelTypes) return@mapNotNull null
        val provider = model.findProvider(providers = settings.value.providers, checkOverwrite = false) ?: return@mapNotNull null
        model to provider
    }

    var searchKeywords by remember { mutableStateOf("") }

    // 上游 2.5.6：折叠的供应商（持久化），搜索时全部展开
    // 本地 modelTypes 为多选集合，故沿用本地命名，仅移植折叠逻辑
    var collapsedProvidersPref by rememberSharedPreferenceString("model_list_collapsed_providers", "")
    val collapsedProviders = remember(collapsedProvidersPref) {
        collapsedProvidersPref.orEmpty().split(",").filter { it.isNotBlank() }.toSet()
    }
    fun isCollapsed(provider: ProviderSetting): Boolean =
        searchKeywords.isBlank() && provider.id.toString() in collapsedProviders

    fun toggleCollapsed(provider: ProviderSetting) {
        val id = provider.id.toString()
        collapsedProvidersPref = (if (id in collapsedProviders) collapsedProviders - id else collapsedProviders + id)
            .joinToString(",")
    }

    val typeFilteredModelsByProvider = remember(providers, modelTypes) {
        providers.associate { provider ->
            provider.id to provider.models.fastFilter { it.type in modelTypes }
        }
    }

    val searchFilteredModelsByProvider = remember(typeFilteredModelsByProvider, searchKeywords) {
        typeFilteredModelsByProvider.mapValues { (_, models) -> models.filterByKeywords(searchKeywords) }
    }

    val visibleModelsByProvider = remember(providers, searchFilteredModelsByProvider, collapsedProviders, searchKeywords) {
        providers.associate { provider ->
            provider.id to if (isCollapsed(provider)) emptyList() else searchFilteredModelsByProvider[provider.id].orEmpty()
        }
    }

    // 计算当前选中模型的位置
    val selectedModelPosition = remember(currentModel, favoriteModels, providers, typeFilteredModelsByProvider) {
        // 仅用于初始定位，搜索关键词此时为空
        if (currentModel == null) return@remember 0

        var position = 0

        // 跳过无providers提示
        if (providers.isEmpty()) {
            position += 1
        }

        // 检查是否在收藏列表中
        val favoriteIndex = favoriteModels.indexOfFirst { it.first.id == currentModel }
        if (favoriteIndex >= 0) {
            if (favoriteModels.isNotEmpty()) {
                position += 1 // favorite header
            }
            position += favoriteIndex
            return@remember position
        }

        // 跳过收藏列表
        if (favoriteModels.isNotEmpty()) {
            position += 1 // favorite header
            position += favoriteModels.size
        }

        // 在providers中查找
        for (provider in providers) {
            val headerPos = position
            position += 1 // provider header
            val models = typeFilteredModelsByProvider[provider.id].orEmpty()
            val modelIndex = models.indexOfFirst { it.id == currentModel }
            val collapsed = isCollapsed(provider)
            if (modelIndex >= 0) {
                // 折叠或位于该供应商首项时定位到供应商标题，避免 stickyHeader 压切首张模型卡片顶部
                if (collapsed || modelIndex == 0) return@remember headerPos
                position += modelIndex
                return@remember position
            }
            if (!collapsed) position += models.size
        }

        0
    }

    val lazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = selectedModelPosition
    )
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        // 列表里只显示当前类型的收藏，下标和完整的收藏列表对不上，按 key 找到对应的模型再移动
        val ids = (draggingFavoriteOrder ?: settings.value.favoriteModels).toMutableList()
        val fromPos = ids.indexOfFirst { "favorite:$it" == from.key }
        val toPos = ids.indexOfFirst { "favorite:$it" == to.key }
        if (fromPos >= 0 && toPos >= 0) {
            ids.add(toPos, ids.removeAt(fromPos))
            draggingFavoriteOrder = ids
        }
    }
    val haptic = LocalHapticFeedback.current

    val providerPositions = remember(providers, favoriteModels, visibleModelsByProvider) {
        var currentIndex = 0
        if (providers.isEmpty()) {
            currentIndex = 1 // no providers item
        }
        if (favoriteModels.isNotEmpty()) {
            currentIndex += 1 // favorite header
            currentIndex += favoriteModels.size // favorite models
        }

        providers.map { provider ->
            val position = currentIndex
            currentIndex += 1 // provider header
            currentIndex += visibleModelsByProvider[provider.id].orEmpty().size
            provider.id to position
        }.toMap()
    }

    val isGlassList = me.rerere.rikkahub.ui.theme.LocalMaterialMode.current.isGlass
    val darkList = me.rerere.rikkahub.ui.theme.LocalDarkMode.current
    Surface(
        shape = RoundedCornerShape(50),
        color = if (isGlassList) {
            if (darkList) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
    ) {
        OutlinedTextField(
            value = searchKeywords,
            onValueChange = { searchKeywords = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    text = stringResource(R.string.model_list_search_placeholder),
                )
            },
            shape = RoundedCornerShape(50),
            colors = TextFieldDefaults.colors(
                unfocusedIndicatorColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
            ),
            leadingIcon = {
                val modelSearchIcons = settings.value.displaySetting.themeIcons
                ThemedIcon(
                    imageVector = HugeIcons.Search01,
                    contentDescription = null,
                    imageUrl = modelSearchIcons.effectiveSearchImageUrl,
                    tint = modelSearchIcons.effectiveSearchTint?.let { Color(it) },
                    scale = modelSearchIcons.effectiveSearchScale,
                )
            },
            maxLines = 1,
        )
    }

    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
    ) {
    LazyColumn(
        state = lazyListState,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = if (isGlassList) 28.dp else 8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (providers.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.model_list_no_providers),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.extendColors.gray6,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }

        if (favoriteModels.isNotEmpty()) {
            stickyHeader {
                Text(
                    text = stringResource(R.string.model_list_favorite),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(bottom = 4.dp, top = 8.dp)
                )
            }

            items(
                items = favoriteModels,
                key = { "favorite:" + it.first.id.toString() }
            ) { (model, provider) ->
                ReorderableItem(
                    state = reorderableState,
                    key = "favorite:" + model.id.toString()
                ) { isDragging ->
                    ModelItem(
                        model = model,
                        onSelect = onSelect,
                        modifier = Modifier
                            .scale(if (isDragging) 0.95f else 1f)
                            .animateItem(),
                        providerSetting = provider,
                        select = model.id == currentModel,
                        onDismiss = {
                            onDismiss()
                        },
                        tail = {
                            IconButton(
                                onClick = {
                                    coroutineScope.launch {
                                        settingsStore.update { settings ->
                                            settings.copy(
                                                favoriteModels = settings.favoriteModels.filter { it != model.id }
                                            )
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    HeartIcon,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        },
                        dragHandle = {
                            Icon(
                                imageVector = HugeIcons.DragDropHorizontal,
                                contentDescription = null,
                                modifier = Modifier.longPressDraggableHandle(
                                    onDragStarted = {
                                        haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                    },
                                    onDragStopped = {
                                        haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                        val order = draggingFavoriteOrder ?: return@longPressDraggableHandle
                                        coroutineScope.launch {
                                            settingsStore.update { it.copy(favoriteModels = order) }
                                            // 界面已收到新设置，撤掉本地顺序不会闪回；期间已开始下一次拖动时保留它
                                            if (draggingFavoriteOrder === order) draggingFavoriteOrder = null
                                        }
                                    }
                                )
                            )
                        }
                    )
                }
            }
        }

        providers.fastForEach { providerSetting ->
            val collapsed = isCollapsed(providerSetting)
            val providerModels = visibleModelsByProvider[providerSetting.id].orEmpty()
            // 计算当前供应商下有区分度的能力标签（消除全列表每项都贴 4 个一模一样标签的噪点）
            val distinguishingTags = if (providerModels.size <= 1) {
                emptySet()
            } else {
                buildSet {
                    val hasVision = providerModels.count { Modality.IMAGE in it.inputModalities }
                    if (hasVision in 1 until providerModels.size) add("视觉")
                    val hasReasoning = providerModels.count { ModelAbility.REASONING in it.abilities }
                    if (hasReasoning in 1 until providerModels.size) add("推理")
                    val hasTool = providerModels.count { ModelAbility.TOOL in it.abilities }
                    if (hasTool in 1 until providerModels.size) add("工具")
                    val hasNonChat = providerModels.any { it.type != ModelType.CHAT }
                    if (hasNonChat) add("TYPE")
                }
            }
            val headerContent: @Composable androidx.compose.foundation.lazy.LazyItemScope.() -> Unit = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (isGlassList) 4.dp else 0.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { toggleCollapsed(providerSetting) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (collapsed) HugeIcons.ArrowRight01 else HugeIcons.ArrowDown01,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )

                        Text(
                            text = providerSetting.name,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                        )

                        Spacer(modifier = Modifier.weight(1f))

                        ProviderQuotaText(
                            providerSetting = providerSetting,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (isGlassList) {
                        androidx.compose.material3.HorizontalDivider(
                            thickness = 0.5.dp,
                            color = if (darkList) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f),
                        )
                    }
                }
            }
            if (isGlassList) {
                // 玻璃弹窗内使用普通分组头（底部已有服务商快捷栏），彻底杜绝 stickyHeader 压切首张模型卡片顶部
                item(key = "header:${providerSetting.id}") { headerContent() }
            } else {
                stickyHeader(key = "header:${providerSetting.id}") { headerContent() }
            }

            items(
                items = providerModels,
                key = { it.id }
            ) { model ->
                val isFirstInProvider = providerModels.firstOrNull()?.id == model.id
                val favorite = settings.value.favoriteModels.contains(model.id)
                ModelItem(
                    model = model,
                    onSelect = onSelect,
                    modifier = Modifier
                        .then(if (isGlassList && isFirstInProvider) Modifier.padding(top = 4.dp) else Modifier)
                        .animateItem(),
                    providerSetting = providerSetting,
                    select = currentModel == model.id,
                    distinguishingTags = distinguishingTags,
                    onDismiss = {
                        onDismiss()
                    },
                    tail = {
                        IconButton(
                            onClick = {
                                coroutineScope.launch {
                                    // 按最新设置判断是否已收藏，连点时界面上的 favorite 还没刷新，会重复追加
                                    settingsStore.update { settings ->
                                        if (model.id in settings.favoriteModels) {
                                            settings.copy(
                                                favoriteModels = settings.favoriteModels.filter { it != model.id }
                                            )
                                        } else {
                                            settings.copy(
                                                favoriteModels = settings.favoriteModels + model.id
                                            )
                                        }
                                    }
                                }
                            }
                        ) {
                            if (favorite) {
                                Icon(
                                    HeartIcon,
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp),
                                    tint = if (isGlassList) Color(0xFFFF2D55) else MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                Icon(
                                    imageVector = HugeIcons.Favourite,
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp),
                                    tint = if (isGlassList) {
                                        if (darkList) Color(0xFFEBEBF5).copy(alpha = 0.35f)
                                        else Color(0xFF3C3C43).copy(alpha = 0.35f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                )
            }
        }
    }
    // 底部 24dp 自然淡出遮罩，让列表滚到服务商胶囊上方时平滑衔接
    if (isGlassList && providers.isNotEmpty()) {
        val fadeColor = if (darkList) Color(0xFF1C1C1E) else Color.White
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(24.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, fadeColor.copy(alpha = 0.72f))
                    )
                ),
        )
    }
    }

    // 供应商Badge行
    val providerBadgeListState = rememberLazyListState()
    LaunchedEffect(lazyListState) {
        // 当LazyColumn滚动时，LazyRow也跟随滚动
        snapshotFlow { lazyListState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .debounce(100) // 防抖处理
            .collect { index ->
                if (index > 0) {
                    val currentProvider = providerPositions.entries.findLast {
                        index > it.value
                    }
                    val index = providers.indexOfFirst { it.id == currentProvider?.key }
                    if (index >= 0) {
                        providerBadgeListState.animateScrollToItem(index)
                    } else {
                        providerBadgeListState.requestScrollToItem(0)
                    }
                } else {
                    providerBadgeListState.requestScrollToItem(0)
                }
            }
    }
    if (providers.isNotEmpty()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 8.dp, end = if (isGlassList) 28.dp else 8.dp),
                state = providerBadgeListState
            ) {
                items(providers) { provider ->
                    AssistChip(
                        onClick = {
                            val position = providerPositions[provider.id] ?: 0
                            coroutineScope.launch {
                                lazyListState.animateScrollToItem(position)
                            }
                        },
                        label = {
                            Text(provider.name)
                        },
                        leadingIcon = {
                            AutoAIIcon(name = provider.name, modifier = Modifier.size(16.dp))
                        },
                    )
                }
            }
            // 右侧 24dp 水平渐隐遮罩，消除末尾供应商胶囊被硬截断感
            if (isGlassList) {
                val edgeFadeColor = if (darkList) Color(0xFF2C2C2E) else Color.White
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(24.dp)
                        .height(44.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, edgeFadeColor.copy(alpha = 0.85f))
                            )
                        ),
                )
            }
        }
    }
}

private val FREE_TAG_REGEX = Regex("""\s*[（(]([^()（）]*免费[^()（）]*)[)）]\s*$""")

private fun splitFreeBadgeFromName(rawName: String): Pair<String, String?> {
    val m = FREE_TAG_REGEX.find(rawName) ?: return rawName to null
    val cleaned = rawName.removeRange(m.range).trim()
    val badge = m.groupValues[1].trim()
    return (cleaned.ifBlank { rawName }) to badge.takeIf { it.isNotBlank() }
}

@Composable
private fun ModelItem(
    model: Model,
    providerSetting: ProviderSetting,
    select: Boolean,
    onSelect: (Model) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    distinguishingTags: Set<String> = emptySet(),
    tail: @Composable RowScope.() -> Unit = {},
    dragHandle: @Composable (RowScope.() -> Unit)? = null
) {
    val navController = LocalNavController.current
    val interactionSource = remember { MutableInteractionSource() }
    val isGlass = me.rerere.rikkahub.ui.theme.LocalMaterialMode.current.isGlass
    val dark = me.rerere.rikkahub.ui.theme.LocalDarkMode.current
    val (cleanTitle, freeBadgeText) = remember(model.displayName, isGlass) {
        if (isGlass) splitFreeBadgeFromName(model.displayName) else model.displayName to null
    }
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(if (isGlass) 16.dp else 18.dp),
        colors = if (isGlass) {
            CardDefaults.cardColors(
                // Opus 5.5 Round 3：选中态底色降至 #007AFF α 0.06，配合 60% 高度圆头主色条更轻盈高级
                containerColor = when {
                    select -> MaterialTheme.colorScheme.primary.copy(alpha = if (dark) 0.12f else 0.06f)
                    dark -> Color(0xFF2C2C2E).copy(alpha = 0.82f)
                    else -> Color.White.copy(alpha = 0.86f)
                },
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        } else {
            CardDefaults.cardColors(
                containerColor = if (select) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                contentColor = if (select) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            )
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isGlass) 60.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 选中态左侧 3dp × 34dp 圆头主色指示条（固定高度避免 IntrinsicSize.Min 裁切两行标题）
            if (isGlass && select) {
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .width(3.dp)
                        .height(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 10.dp, horizontal = 14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .combinedClickable(
                            enabled = true,
                            onLongClick = {
                                onDismiss()
                                navController.navigate(
                                    Screen.SettingProviderDetail(
                                        providerSetting.id.toString()
                                    )
                                )
                            },
                            onClick = { onSelect(model) },
                            interactionSource = interactionSource,
                            indication = LocalIndication.current
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (isGlass) {
                        AutoAIIcon(
                            name = model.modelId,
                            modifier = Modifier.size(34.dp),
                        )
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            AutoAIIcon(
                                name = model.modelId,
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(32.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = cleanTitle,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        if (isGlass) {
                            // 只显示有区分度的能力标签（最多 2 个）+ 绿字"(免费)"胶囊，既保留完整模型名又避免 4 标签噪点
                            val glassLabels = remember(model, distinguishingTags) {
                                buildList {
                                    if ("TYPE" in distinguishingTags && model.type != ModelType.CHAT) {
                                        when (model.type) {
                                            ModelType.EMBEDDING -> add("嵌入")
                                            ModelType.IMAGE -> add("生图")
                                            ModelType.CHAT -> Unit
                                        }
                                    }
                                    if ("视觉" in distinguishingTags && Modality.IMAGE in model.inputModalities) add("视觉")
                                    if ("推理" in distinguishingTags && ModelAbility.REASONING in model.abilities) add("推理")
                                    if ("工具" in distinguishingTags && ModelAbility.TOOL in model.abilities) add("工具")
                                }.distinct().take(2)
                            }
                            if (freeBadgeText != null || glassLabels.isNotEmpty()) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    if (freeBadgeText != null) {
                                        val greenText = if (dark) Color(0xFF30D158) else Color(0xFF248A3D)
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(Color(0xFF34C759).copy(alpha = if (dark) 0.18f else 0.12f))
                                                .padding(horizontal = 6.dp, vertical = 1.5.dp),
                                        ) {
                                            Text(
                                                text = freeBadgeText,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = greenText,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        }
                                    }
                                    glassLabels.fastForEach { label ->
                                        Tag(type = TagType.DEFAULT) {
                                            Text(
                                                text = label,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                ModelTypeTag(model = model)

                                ModelModalityTag(model = model)

                                ModelAbilityTag(model = model)
                            }
                        }
                    }
                    tail()
                }
                dragHandle?.let { it() }
            }
        }
    }
}

@Composable
fun ModelTypeTag(model: Model) {
    Tag(
        type = TagType.INFO
    ) {
        Text(
            text = stringResource(
                when (model.type) {
                    ModelType.CHAT -> R.string.setting_provider_page_chat_model
                    ModelType.EMBEDDING -> R.string.setting_provider_page_embedding_model
                    ModelType.IMAGE -> R.string.setting_provider_page_image_model
                }
            )
        )
    }
}

@Composable
fun ModelModalityTag(model: Model) {
    Tag(
        type = TagType.SUCCESS
    ) {
        model.inputModalities.fastForEach { modality ->
            Icon(
                imageVector = when (modality) {
                    Modality.TEXT -> HugeIcons.Text
                    Modality.IMAGE -> HugeIcons.Image03
                },
                contentDescription = null,
                modifier = Modifier
                    .size(LocalTextStyle.current.lineHeight.toDp())
                    .padding(1.dp)
            )
        }
        Icon(
            imageVector = HugeIcons.ArrowRight01,
            contentDescription = null,
            modifier = Modifier.size(LocalTextStyle.current.lineHeight.toDp())
        )
        model.outputModalities.fastForEach { modality ->
            Icon(
                imageVector = when (modality) {
                    Modality.TEXT -> HugeIcons.Text
                    Modality.IMAGE -> HugeIcons.Image03
                },
                contentDescription = null,
                modifier = Modifier
                    .size(LocalTextStyle.current.lineHeight.toDp())
                    .padding(1.dp)
            )
        }
    }
}

@Composable
fun ModelAbilityTag(model: Model) {
    model.abilities.fastForEach { ability ->
        when (ability) {
            ModelAbility.TOOL -> {
                Tag(
                    type = TagType.WARNING
                ) {
                    Icon(
                        imageVector = HugeIcons.Tools,
                        contentDescription = null,
                        modifier = Modifier.size(LocalTextStyle.current.lineHeight.toDp())
                    )
                }
            }

            ModelAbility.REASONING -> {
                Tag(
                    type = TagType.INFO
                ) {
                    Icon(
                        painter = painterResource(R.drawable.deepthink),
                        contentDescription = null,
                        modifier = Modifier.size(LocalTextStyle.current.lineHeight.toDp()),
                    )
                }
            }
        }
    }
}

package me.rerere.rikkahub.ui.pages.setting

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Edit01
import me.rerere.hugeicons.stroke.FileImport
import me.rerere.hugeicons.stroke.Folder01
import me.rerere.hugeicons.stroke.FolderAdd
import me.rerere.hugeicons.stroke.Search01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.export.SillyTavernRegexImporter
import me.rerere.rikkahub.data.model.AssistantRegex
import me.rerere.rikkahub.data.model.RegexGroup
import me.rerere.rikkahub.data.model.RegexGroupSource
import me.rerere.rikkahub.data.model.RegexBinding
import me.rerere.rikkahub.data.model.presetKey
import me.rerere.rikkahub.data.st.regex.deleteRegexGroup
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.CardGroupIcon
import me.rerere.rikkahub.ui.components.ui.ItemAction
import me.rerere.rikkahub.ui.components.ui.ItemActionMenu
import me.rerere.rikkahub.ui.components.ui.switchItem
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.pages.assistant.detail.AssistantRegexCard
import me.rerere.rikkahub.ui.pages.assistant.detail.SectionAddButton
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.plus
import me.rerere.ui.components.RikkaConfirmDialog
import org.koin.androidx.compose.koinViewModel

/**
 * 消息正则集中页。
 *
 * 全局正则按「文件夹」分组：手动新建/导入的落在「自定义」文件夹（始终存在），
 * 导入酒馆预设时按预设名自动建一个文件夹。角色卡自带的正则仍随卡保存，页面里按卡分组。
 */
@Composable
fun TavernRegexPage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()

    val customFolderName = stringResource(R.string.tavern_regex_custom_folder)
    val unnamedFolder = stringResource(R.string.tavern_regex_unnamed_group)
    val unnamedAssistant = stringResource(R.string.setting_memory_unnamed_assistant)
    val importedMsg = stringResource(R.string.assistant_page_regex_imported)
    val importFailedMsg = stringResource(R.string.assistant_page_regex_import_failed)
    val importErrorMsg = stringResource(R.string.export_import_failed)

    var searchQuery by remember { mutableStateOf("") }
    var hideEmptyCards by remember { mutableStateOf(true) }
    var expandedCards by remember { mutableStateOf(emptySet<Uuid>()) }
    var expandedRegexes by remember { mutableStateOf(emptySet<Uuid>()) }
    var collapsedGroups by remember { mutableStateOf(emptySet<Uuid>()) }
    var importTargetId by remember { mutableStateOf<Uuid?>(null) }
    var groupImportTargetId by remember { mutableStateOf<Uuid?>(null) }
    var renameTarget by remember { mutableStateOf<RegexGroup?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<RegexGroup?>(null) }

    val normalizedQuery = searchQuery.trim()
    val filteredGroups = remember(settings.regexGroups, normalizedQuery, unnamedFolder) {
        if (normalizedQuery.isBlank()) {
            settings.regexGroups
        } else {
            settings.regexGroups.filter { group ->
                group.name.ifBlank { unnamedFolder }.contains(normalizedQuery, ignoreCase = true) ||
                    group.regexes.any { it.name.contains(normalizedQuery, ignoreCase = true) }
            }
        }
    }
    val searchedAssistants = remember(settings.assistants, normalizedQuery, unnamedAssistant) {
        if (normalizedQuery.isBlank()) {
            settings.assistants
        } else {
            settings.assistants.filter { card ->
                card.name.ifBlank { unnamedAssistant }.contains(normalizedQuery, ignoreCase = true) ||
                    card.regexes.any { it.name.contains(normalizedQuery, ignoreCase = true) }
            }
        }
    }
    val visibleAssistants = remember(searchedAssistants, hideEmptyCards) {
        if (hideEmptyCards) searchedAssistants.filter { it.regexes.isNotEmpty() } else searchedAssistants
    }
    val hiddenEmptyCardCount = remember(searchedAssistants, hideEmptyCards) {
        if (hideEmptyCards) searchedAssistants.count { it.regexes.isEmpty() } else 0
    }

    // 首次进入时补一个可编辑的默认文件夹，用户手动删掉后不再回填
    LaunchedEffect(Unit) {
        vm.updateSettings { current ->
            if (current.regexGroups.isNotEmpty() && current.regexGroups.any { it.source == RegexGroupSource.CUSTOM }) {
                current
            } else {
                current.copy(
                    regexGroups = listOf(
                        RegexGroup(name = customFolderName, source = RegexGroupSource.CUSTOM),
                    ) + current.regexGroups,
                )
            }
        }
    }

    fun updateGroups(transform: (List<RegexGroup>) -> List<RegexGroup>) {
        vm.updateSettings { current -> current.copy(regexGroups = transform(current.regexGroups)) }
    }

    // 只回写某个分组的 regexes：其余字段以设置里的最新值为准
    fun updateGroupRegexes(groupId: Uuid, regexes: List<AssistantRegex>) {
        updateGroups { groups -> groups.map { if (it.id == groupId) it.copy(regexes = regexes) else it } }
    }

    // 只回写 regexes：卡片其他字段以设置里的最新值为准
    fun applyRegexes(cardId: Uuid, regexes: List<AssistantRegex>) {
        vm.updateSettings { current ->
            current.copy(
                assistants = current.assistants.map { card ->
                    if (card.id == cardId) card.copy(regexes = regexes) else card
                },
            )
        }
    }

    val groupImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val targetGroupId = groupImportTargetId
        groupImportTargetId = null
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()?.use { it.readText() }
                        ?: error(importErrorMsg)
                    val parsed = SillyTavernRegexImporter.parse(text)
                    if (parsed.isEmpty()) error(importFailedMsg)
                    parsed
                }
            }
            result.onSuccess { parsed ->
                if (targetGroupId != null) {
                    updateGroups { groups ->
                        groups.map {
                            if (it.id == targetGroupId) it.copy(regexes = it.regexes + parsed) else it
                        }
                    }
                }
                toaster.show(importedMsg.format(parsed.size))
            }.onFailure {
                toaster.show(importErrorMsg.format(it.message))
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val targetId = importTargetId
        importTargetId = null
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()?.use { it.readText() }
                        ?: error(importErrorMsg)
                    val parsed = SillyTavernRegexImporter.parse(text)
                    if (parsed.isEmpty()) error(importFailedMsg)
                    parsed
                }
            }
            result.onSuccess { parsed ->
                if (targetId != null) {
                    vm.updateSettings { current ->
                        current.copy(
                            assistants = current.assistants.map { card ->
                                if (card.id == targetId) card.copy(regexes = card.regexes + parsed) else card
                            },
                        )
                    }
                }
                toaster.show(importedMsg.format(parsed.size))
            }.onFailure {
                toaster.show(importErrorMsg.format(it.message))
            }
        }
    }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.setting_page_tavern_regex)) },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors,
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.topBarColors.containerColor,
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item("regexSearch") {
                CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                    formItem {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            placeholder = { Text("搜索文件夹、角色卡或正则名称") },
                            leadingIcon = {
                                Icon(
                                    imageVector = HugeIcons.Search01,
                                    contentDescription = null,
                                )
                            },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(
                                            imageVector = HugeIcons.Cancel01,
                                            contentDescription = null,
                                        )
                                    }
                                }
                            } else null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    switchItem(
                        checked = hideEmptyCards,
                        onCheckedChange = { hideEmptyCards = it },
                        headlineContent = { Text("隐藏 0 条正则的角色卡") },
                        supportingContent = { Text("折叠暂无正则的角色卡，保持列表清爽紧凑") },
                    )
                }
            }

            item("regexIntro") {
                CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                    formItem {
                        Text(
                            text = stringResource(R.string.tavern_regex_intro),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item("newGroup") {
                CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                    item(
                        onClick = {
                            if (searchQuery.isNotBlank()) searchQuery = ""
                            updateGroups { it + RegexGroup(source = RegexGroupSource.CUSTOM) }
                        },
                        leadingContent = { CardGroupIcon(HugeIcons.FolderAdd) },
                        headlineContent = { Text(stringResource(R.string.tavern_regex_new_folder)) },
                    )
                }
            }

            items(filteredGroups, key = { it.id }) { group ->
                val groupNameMatches = normalizedQuery.isBlank() ||
                    group.name.ifBlank { unnamedFolder }.contains(normalizedQuery, ignoreCase = true)
                val forceExpandedBySearch = normalizedQuery.isNotBlank() && !groupNameMatches
                val collapsed = if (forceExpandedBySearch) {
                    false
                } else {
                    group.id in collapsedGroups
                }
                val visibleGroupRegexes = remember(group.regexes, normalizedQuery, groupNameMatches) {
                    if (groupNameMatches) group.regexes
                    else group.regexes.filter { it.name.contains(normalizedQuery, ignoreCase = true) }
                }
                CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                    item(
                        onClick = {
                            if (!forceExpandedBySearch) {
                                collapsedGroups =
                                    if (collapsed) collapsedGroups - group.id else collapsedGroups + group.id
                            }
                        },
                        leadingContent = { CardGroupIcon(HugeIcons.Folder01) },
                        headlineContent = {
                            Text(
                                text = group.name.ifBlank { unnamedFolder },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        supportingContent = {
                            Text(stringResource(R.string.tavern_regex_group_count, group.regexes.size))
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = group.enabled,
                                    onCheckedChange = { enabled ->
                                        updateGroups { groups ->
                                            groups.map { if (it.id == group.id) it.copy(enabled = enabled) else it }
                                        }
                                    },
                                )
                                ItemActionMenu(
                                    actions = buildList {
                                        add(
                                            ItemAction(
                                                text = stringResource(R.string.tavern_regex_folder_rename),
                                                icon = HugeIcons.Edit01,
                                            ) {
                                                renameTarget = group
                                                renameText = group.name
                                            },
                                        )
                                        add(
                                            ItemAction(
                                                text = stringResource(R.string.tavern_regex_folder_delete),
                                                icon = HugeIcons.Delete01,
                                                destructive = true,
                                            ) { deleteTarget = group },
                                        )
                                    },
                                )
                                Icon(
                                    imageVector = HugeIcons.ArrowDown01,
                                    contentDescription = null,
                                    modifier = Modifier.rotate(if (collapsed) 0f else 180f),
                                )
                            }
                        },
                    )
                    if (!collapsed) {
                        if (group.source == RegexGroupSource.PRESET) {
                            for (binding in RegexBinding.entries) {
                                val select = {
                                    updateGroups { groups ->
                                        groups.map { if (it.id == group.id) it.copy(binding = binding) else it }
                                    }
                                }
                                item(
                                    onClick = select,
                                    headlineContent = {
                                        Text(when (binding) {
                                            RegexBinding.PRESET -> "跟随预设：${group.presetKey}"
                                            RegexBinding.CONVERSATION -> "仅在会话绑定该预设时生效"
                                            RegexBinding.GLOBAL -> "全局生效（所有助手和会话）"
                                        })
                                    },
                                    supportingContent = {
                                        if (binding == RegexBinding.CONVERSATION) Text("需要开启会话提示词绑定，并在会话中选择对应模式或世界书。")
                                    },
                                    trailingContent = {
                                        androidx.compose.material3.RadioButton(selected = group.binding == binding, onClick = null)
                                    },
                                )
                            }
                        }
                        formItem {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SectionAddButton(
                                    onClick = {
                                        if (forceExpandedBySearch) searchQuery = ""
                                        updateGroups { groups ->
                                            groups.map { g ->
                                                if (g.id == group.id) g.copy(regexes = g.regexes + AssistantRegex(id = Uuid.random()))
                                                else g
                                            }
                                        }
                                    },
                                )
                                IconButton(
                                    onClick = {
                                        groupImportTargetId = group.id
                                        groupImportLauncher.launch(arrayOf("*/*"))
                                    },
                                ) {
                                    Icon(
                                        imageVector = HugeIcons.FileImport,
                                        contentDescription = stringResource(R.string.assistant_page_regex_import),
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                if (visibleGroupRegexes.isNotEmpty()) {
                                    val targetIds = visibleGroupRegexes.map { it.id }.toSet()
                                    TextButton(
                                        onClick = {
                                            updateGroups { groups ->
                                                groups.map { g ->
                                                    if (g.id == group.id) {
                                                        g.copy(regexes = g.regexes.map { r ->
                                                            if (!forceExpandedBySearch || r.id in targetIds) r.copy(enabled = true) else r
                                                        })
                                                    } else g
                                                }
                                            }
                                        },
                                    ) {
                                        Text(if (forceExpandedBySearch) "全开匹配" else "全开")
                                    }
                                    TextButton(
                                        onClick = {
                                            updateGroups { groups ->
                                                groups.map { g ->
                                                    if (g.id == group.id) {
                                                        g.copy(regexes = g.regexes.map { r ->
                                                            if (!forceExpandedBySearch || r.id in targetIds) r.copy(enabled = false) else r
                                                        })
                                                    } else g
                                                }
                                            }
                                        },
                                    ) {
                                        Text(if (forceExpandedBySearch) "全关匹配" else "全关")
                                    }
                                }
                            }
                        }
                        group.regexes.forEachIndexed { index, regex ->
                            if (groupNameMatches || regex.name.contains(normalizedQuery, ignoreCase = true)) {
                                formItem {
                                    androidx.compose.runtime.key(regex.id) {
                                        AssistantRegexCard(
                                            regex = regex,
                                            regexes = group.regexes,
                                            index = index,
                                            shape = MaterialTheme.shapes.large,
                                            expanded = regex.id in expandedRegexes,
                                            onExpandedChange = { open ->
                                                expandedRegexes =
                                                    if (open) expandedRegexes + regex.id else expandedRegexes - regex.id
                                            },
                                            onUpdate = { newRegexes -> updateGroupRegexes(group.id, newRegexes) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (settings.assistants.isEmpty()) {
                item("regexEmpty") {
                    CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                        formItem { Text(stringResource(R.string.tavern_regex_empty)) }
                    }
                }
            } else if (normalizedQuery.isNotBlank() && filteredGroups.isEmpty() && visibleAssistants.isEmpty() && hiddenEmptyCardCount == 0) {
                item("regexSearchNoMatch") {
                    CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                        formItem {
                            Text(
                                text = "未找到包含「$normalizedQuery」的文件夹、角色卡或正则规则",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            items(visibleAssistants, key = { it.id }) { card ->
                val cardNameMatches = normalizedQuery.isBlank() ||
                    card.name.ifBlank { unnamedAssistant }.contains(normalizedQuery, ignoreCase = true)
                val forceExpandedBySearch = normalizedQuery.isNotBlank() && !cardNameMatches
                val expanded = if (forceExpandedBySearch) {
                    true
                } else {
                    card.id in expandedCards
                }
                val visibleCardRegexes = remember(card.regexes, normalizedQuery, cardNameMatches) {
                    if (cardNameMatches) card.regexes
                    else card.regexes.filter { it.name.contains(normalizedQuery, ignoreCase = true) }
                }
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = {
                        Text(card.name.ifBlank { unnamedAssistant })
                    },
                ) {
                    item(
                        onClick = {
                            if (!forceExpandedBySearch) {
                                expandedCards = if (expanded) expandedCards - card.id else expandedCards + card.id
                            }
                        },
                        headlineContent = { Text(stringResource(R.string.assistant_page_regex_title)) },
                        supportingContent = {
                            Text(stringResource(R.string.tavern_regex_card_count, card.regexes.size))
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = card.regexesEnabled,
                                    onCheckedChange = { enabled ->
                                        vm.updateSettings { current ->
                                            current.copy(
                                                assistants = current.assistants.map { card2 ->
                                                    if (card2.id == card.id) {
                                                        card2.copy(regexesEnabled = enabled)
                                                    } else {
                                                        card2
                                                    }
                                                },
                                            )
                                        }
                                    },
                                )
                                Icon(
                                    imageVector = HugeIcons.ArrowDown01,
                                    contentDescription = null,
                                    modifier = Modifier.rotate(if (expanded) 180f else 0f),
                                )
                            }
                        },
                    )
                    if (expanded) {
                        formItem {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SectionAddButton(
                                    onClick = {
                                        if (forceExpandedBySearch) searchQuery = ""
                                        vm.updateSettings { current ->
                                            current.copy(
                                                assistants = current.assistants.map { a ->
                                                    if (a.id == card.id) a.copy(regexes = a.regexes + AssistantRegex(id = Uuid.random()))
                                                    else a
                                                },
                                            )
                                        }
                                    },
                                )
                                IconButton(
                                    onClick = {
                                        importTargetId = card.id
                                        importLauncher.launch(arrayOf("*/*"))
                                    },
                                ) {
                                    Icon(
                                        imageVector = HugeIcons.FileImport,
                                        contentDescription = stringResource(R.string.assistant_page_regex_import),
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                if (visibleCardRegexes.isNotEmpty()) {
                                    val targetIds = visibleCardRegexes.map { it.id }.toSet()
                                    TextButton(
                                        onClick = {
                                            vm.updateSettings { current ->
                                                current.copy(
                                                    assistants = current.assistants.map { a ->
                                                        if (a.id == card.id) {
                                                            a.copy(regexes = a.regexes.map { r ->
                                                                if (!forceExpandedBySearch || r.id in targetIds) r.copy(enabled = true) else r
                                                            })
                                                        } else a
                                                    },
                                                )
                                            }
                                        },
                                    ) {
                                        Text(if (forceExpandedBySearch) "全开匹配" else "全开")
                                    }
                                    TextButton(
                                        onClick = {
                                            vm.updateSettings { current ->
                                                current.copy(
                                                    assistants = current.assistants.map { a ->
                                                        if (a.id == card.id) {
                                                            a.copy(regexes = a.regexes.map { r ->
                                                                if (!forceExpandedBySearch || r.id in targetIds) r.copy(enabled = false) else r
                                                            })
                                                        } else a
                                                    },
                                                )
                                            }
                                        },
                                    ) {
                                        Text(if (forceExpandedBySearch) "全关匹配" else "全关")
                                    }
                                }
                            }
                        }
                        card.regexes.forEachIndexed { index, regex ->
                            if (cardNameMatches || regex.name.contains(normalizedQuery, ignoreCase = true)) {
                                formItem {
                                    androidx.compose.runtime.key(regex.id) {
                                        AssistantRegexCard(
                                            regex = regex,
                                            regexes = card.regexes,
                                            index = index,
                                            shape = MaterialTheme.shapes.large,
                                            expanded = regex.id in expandedRegexes,
                                            onExpandedChange = { open ->
                                                expandedRegexes =
                                                    if (open) expandedRegexes + regex.id else expandedRegexes - regex.id
                                            },
                                            onUpdate = { newRegexes -> applyRegexes(card.id, newRegexes) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (hideEmptyCards && hiddenEmptyCardCount > 0) {
                item("hiddenEmptyCardsHint") {
                    CardGroup(
                        modifier = Modifier.padding(horizontal = 8.dp),
                    ) {
                        item(
                            onClick = { hideEmptyCards = false },
                            headlineContent = {
                                Text(
                                    text = "已折叠 $hiddenEmptyCardCount 张暂无正则的角色卡 · 点击展开",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.tavern_regex_folder_rename)) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.tavern_regex_folder_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = renameText.trim()
                        updateGroups { groups ->
                            groups.map {
                                if (it.id == target.id) it.copy(
                                    name = name,
                                    presetGroup = if (it.source == RegexGroupSource.PRESET) it.presetKey else null,
                                ) else it
                            }
                        }
                        renameTarget = null
                    },
                ) {
                    Text(stringResource(R.string.confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    deleteTarget?.let { target ->
        RikkaConfirmDialog(
            show = true,
            title = stringResource(R.string.tavern_regex_folder_delete),
            confirmText = stringResource(R.string.delete),
            dismissText = stringResource(R.string.cancel),
            onConfirm = {
                vm.updateSettings { current -> current.deleteRegexGroup(target.id) }
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        ) {
            Text(stringResource(R.string.tavern_regex_delete_group_confirm, target.name.ifBlank { unnamedFolder }))
        }
    }
}

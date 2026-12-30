package me.rerere.rikkahub.ui.pages.setting

import me.rerere.rikkahub.ui.theme.dynamicPalette
import me.rerere.rikkahub.ui.theme.withDynamicPalette
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.hugeicons.stroke.SmartPhone01
import me.rerere.hugeicons.stroke.Moon02
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Edit01
import me.rerere.hugeicons.stroke.PaintBoard
import me.rerere.hugeicons.stroke.Settings03
import me.rerere.hugeicons.stroke.Sun01
import androidx.annotation.StringRes
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.data.datastore.AppIcon
import me.rerere.rikkahub.data.datastore.BackgroundEffectType
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.ui.theme.resolvedMaterialMode
import me.rerere.rikkahub.data.datastore.TavernLayoutStyle
import me.rerere.rikkahub.ui.components.ui.ConnectedChoiceButtons
import me.rerere.rikkahub.ui.components.ui.ConnectedChoiceLabel
import me.rerere.rikkahub.utils.AppIconSwitcher
import me.rerere.rikkahub.utils.labelRes
import me.rerere.rikkahub.utils.previewRes
import me.rerere.rikkahub.ui.theme.ColorMode
import me.rerere.rikkahub.ui.hooks.rememberColorMode
import me.rerere.rikkahub.ui.components.ui.CardGroupIcon
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.material3.Slider
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.rikkahub.ui.components.ui.ItemAction
import me.rerere.rikkahub.ui.components.ui.ItemActionMenu
import me.rerere.rikkahub.ui.components.ui.CardGroupValue
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.PagerTab
import me.rerere.rikkahub.ui.components.ui.PagerTabs
import me.rerere.rikkahub.ui.components.ui.switchItem
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.hooks.rememberAmoledDarkMode
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.plus
import org.koin.androidx.compose.koinViewModel

@Composable
fun SettingPreferencesThemePage(vm: SettingVM = koinViewModel()) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val pagerState = rememberPagerState { ThemeTab.entries.size }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(stringResource(R.string.setting_page_preferences_theme))
                },
                navigationIcon = {
                    BackButton()
                },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.topBarColors.containerColor
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            PagerTabs(
                pagerState = pagerState,
                tabs = ThemeTab.entries,
                modifier = Modifier.padding(bottom = 4.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
            )

            val contentPadding = PaddingValues(
                top = 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 16.dp,
            )
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { page ->
                when (ThemeTab.entries[page]) {
                    ThemeTab.THEME -> ThemeContent(vm = vm, contentPadding = contentPadding)
                    ThemeTab.COLOR -> SettingDisplayColorContent(vm = vm, contentPadding = contentPadding)
                    ThemeTab.UI -> SettingPreferencesUIContent(vm = vm, contentPadding = contentPadding)
                }
            }
        }
    }
}

private enum class ThemeTab(
    override val icon: ImageVector,
    @param:StringRes private val labelRes: Int,
) : PagerTab {
    THEME(HugeIcons.Sun01, R.string.setting_page_preferences_theme),
    COLOR(HugeIcons.PaintBoard, R.string.setting_page_display_color),
    UI(HugeIcons.Edit01, R.string.setting_page_preferences_ui);

    override val label: String
        @Composable get() = stringResource(labelRes)
}

@Composable
private fun ThemeContent(vm: SettingVM, contentPadding: PaddingValues) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var amoledDarkMode by rememberAmoledDarkMode()
    val navController = LocalNavController.current
    val activity = LocalActivity.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showHudPromptDialog by rememberSaveable { mutableStateOf(false) }
    var draftHudPrompt by rememberSaveable { mutableStateOf("") }
    var pendingTemplateOverwrite by remember { mutableStateOf<Pair<String, String>?>(null) }
    var confirmResetHudPrompt by remember { mutableStateOf(false) }
    val settingBgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val oldPath = settings.displaySetting.settingBackgroundImagePath
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) { importThemeImage(context, uri) }
            }.onSuccess { path ->
                deleteThemeFileIfOwned(context, oldPath, path)
                vm.updateSettings {
                    it.copy(displaySetting = it.displaySetting.copy(settingBackgroundImagePath = path))
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding + PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            var colorMode by rememberColorMode()
            val containerColor = MaterialTheme.colorScheme.primaryContainer
            val contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            CardGroup(
                title = { Text(stringResource(R.string.setting_page_general_settings)) },
            ) {
                formItem {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        CardGroupIcon(
                            when (colorMode) {
                                ColorMode.SYSTEM -> HugeIcons.SmartPhone01
                                ColorMode.LIGHT -> HugeIcons.Sun01
                                ColorMode.DARK -> HugeIcons.Moon02
                            },
                            containerColor = containerColor,
                            contentColor = contentColor,
                        )
                        Text(stringResource(R.string.setting_page_color_mode))
                    }
                    ConnectedChoiceButtons(
                        options = ColorMode.entries,
                        selected = colorMode,
                        onSelect = { mode ->
                            colorMode = mode
                            // 主题资源在 Activity 创建时解析，切换后重建才能整体生效。
                            // 以前靠重新导航到设置主页来触发，会把当前页一起弹掉，
                            // 看起来就是「刚选完就闪退回上一页」。
                            activity?.recreate()
                        },
                    ) { mode, selected ->
                        ConnectedChoiceLabel(
                            text = when (mode) {
                                ColorMode.SYSTEM -> stringResource(R.string.setting_page_color_mode_system)
                                ColorMode.LIGHT -> stringResource(R.string.setting_page_color_mode_light)
                                ColorMode.DARK -> stringResource(R.string.setting_page_color_mode_dark)
                            },
                            selected = selected,
                            icon = when (mode) {
                                        ColorMode.SYSTEM -> HugeIcons.SmartPhone01
                                        ColorMode.LIGHT -> HugeIcons.Sun01
                                        ColorMode.DARK -> HugeIcons.Moon02
                                    },
                        )
                    }
                }
            }
        }

        item {
            CardGroup(title = { Text(stringResource(R.string.setting_page_app_icon)) }) {
                formItem {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // 固定两排三列：兔盔/地球/谷歌，探喵/脸猫/萌猫
                        listOf(
                            listOf(AppIcon.RABBIT, AppIcon.EARTH, AppIcon.GOOGLE),
                            listOf(AppIcon.CAT_BODY, AppIcon.CAT_HEAD, AppIcon.CAT_CUTE),
                        ).forEach { row ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                row.forEach { icon ->
                                    val selected = settings.displaySetting.appIcon == icon
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable {
                                                vm.updateSettings { latest ->
                                                    latest.copy(displaySetting = latest.displaySetting.copy(appIcon = icon))
                                                }
                                                AppIconSwitcher.apply(context, icon)
                                            }
                                            .padding(4.dp),
                                    ) {
                                        Image(
                                            painter = painterResource(icon.previewRes),
                                            contentDescription = stringResource(icon.labelRes),
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .then(
                                                    if (selected) Modifier.border(
                                                        2.dp,
                                                        MaterialTheme.colorScheme.primary,
                                                        RoundedCornerShape(14.dp),
                                                    ) else Modifier
                                                ),
                                        )
                                        Text(
                                            text = stringResource(icon.labelRes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            CardGroup {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    switchItem(
                        checked = settings.dynamicPalette,
                        onCheckedChange = { enabled -> vm.updateSettings { it.withDynamicPalette(enabled) } },
                        supportingContent = { Text(stringResource(R.string.setting_page_dynamic_color_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_dynamic_color)) },
                    )
                }
                item(
                    onClick = { navController.navigate(Screen.SettingTheme) },
                    headlineContent = { Text(stringResource(R.string.setting_page_theme_setting)) },
                    supportingContent = { Text(stringResource(R.string.setting_page_theme_setting_desc)) },
                    trailingContent = { Icon(HugeIcons.ArrowRight01, contentDescription = null) },
                )
                switchItem(
                    checked = amoledDarkMode,
                    onCheckedChange = { amoledDarkMode = it },
                    supportingContent = { Text(stringResource(R.string.setting_display_page_amoled_dark_mode_desc)) },
                    headlineContent = { Text(stringResource(R.string.setting_display_page_amoled_dark_mode_title)) },
                )
            }
        }

        val isGlassThemeActive = settings.resolvedMaterialMode() == DisplayMaterialMode.GLASS
        item(key = "display", contentType = "display") {
            var effectAlpha by remember(settings.displaySetting.inputEffectAlpha) {
                mutableStateOf(settings.displaySetting.inputEffectAlpha)
            }
            CardGroup(title = { Text(stringResource(R.string.setting_display_page_title)) }) {
                switchItem(
                    checked = settings.displaySetting.circleAvatar,
                    onCheckedChange = { v ->
                        vm.updateSettings {
                            it.copy(displaySetting = it.displaySetting.copy(circleAvatar = v))
                        }
                    },
                    supportingContent = { Text(stringResource(R.string.setting_display_page_circle_avatar_desc)) },
                    headlineContent = { Text(stringResource(R.string.setting_display_page_circle_avatar_title)) },
                )
                switchItem(
                    checked = settings.displaySetting.enableBlurEffect,
                    onCheckedChange = { v ->
                        vm.updateSettings {
                            it.copy(displaySetting = it.displaySetting.copy(enableBlurEffect = v))
                        }
                    },
                    supportingContent = { Text(stringResource(R.string.setting_display_page_background_effect_desc)) },
                    headlineContent = { Text(stringResource(R.string.setting_display_page_background_effect_title)) },
                )
                if (settings.displaySetting.enableBlurEffect) {
                    formItem(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_background_effect_type)) },
                    ) {
                        ConnectedChoiceButtons(
                            options = BackgroundEffectType.entries,
                            selected = settings.displaySetting.backgroundEffectType,
                            onSelect = { type ->
                                vm.updateSettings {
                                    it.copy(displaySetting = it.displaySetting.copy(backgroundEffectType = type))
                                }
                            },
                        ) { type, selected ->
                            ConnectedChoiceLabel(
                                text = when (type) {
                                    BackgroundEffectType.BLUR -> stringResource(R.string.setting_display_page_background_effect_blur)
                                    BackgroundEffectType.GLASS -> stringResource(R.string.setting_display_page_background_effect_glass)
                                },
                                selected = selected,
                            )
                        }
                    }
                    formItem(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_background_effect_alpha)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_background_effect_alpha_desc)) },
                        trailingContent = { CardGroupValue("${(effectAlpha * 100).roundToInt()}%") },
                    ) {
                        Slider(
                            value = effectAlpha,
                            onValueChange = { effectAlpha = it },
                            onValueChangeFinished = {
                                vm.updateSettings {
                                    it.copy(displaySetting = it.displaySetting.copy(inputEffectAlpha = effectAlpha))
                                }
                            },
                            valueRange = 0.1f..1f,
                            steps = 8,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        item(key = "material", contentType = "material") {
            CardGroup {
                formItem(
                    headlineContent = { Text(stringResource(R.string.theme_material_title)) },
                    supportingContent = { Text(stringResource(R.string.theme_material_desc)) },
                ) {
                    ConnectedChoiceButtons(
                        options = DisplayMaterialMode.entries,
                        selected = settings.displaySetting.materialMode,
                        onSelect = { mode ->
                            vm.updateSettings {
                                it.copy(displaySetting = it.displaySetting.copy(materialMode = mode))
                            }
                        },
                    ) { mode, selected ->
                        ConnectedChoiceLabel(
                            text = when (mode) {
                                DisplayMaterialMode.FOLLOW_THEME -> stringResource(R.string.theme_material_follow)
                                DisplayMaterialMode.FLAT -> stringResource(R.string.theme_material_off)
                                DisplayMaterialMode.TRANSLUCENT -> stringResource(R.string.theme_material_translucent)
                                DisplayMaterialMode.GLASS -> stringResource(R.string.theme_material_glass)
                            },
                            selected = selected,
                        )
                    }
                }
                val materialMode = settings.displaySetting.materialMode
                if (materialMode == DisplayMaterialMode.TRANSLUCENT || isGlassThemeActive) {
                    formItem(
                        headlineContent = { Text(stringResource(R.string.theme_material_opacity_title)) },
                        supportingContent = { Text(stringResource(R.string.theme_material_opacity_desc)) },
                    ) {
                        var surfaceAlpha by remember(settings.displaySetting.interfaceSurfaceOpacity) {
                            mutableStateOf(settings.displaySetting.interfaceSurfaceOpacity)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Slider(
                                value = surfaceAlpha,
                                onValueChange = { surfaceAlpha = it },
                                onValueChangeFinished = {
                                    vm.updateSettings {
                                        it.copy(
                                            displaySetting = it.displaySetting.copy(
                                                interfaceSurfaceOpacity = surfaceAlpha
                                            )
                                        )
                                    }
                                },
                                valueRange = 0f..95f,
                                modifier = Modifier.weight(1f),
                            )
                            Text("${surfaceAlpha.roundToInt()}%")
                        }
                    }
                }
            }
        }
        item(key = "hud", contentType = "hud") {
            CardGroup {
                switchItem(
                    checked = settings.displaySetting.enableNativeTavernHud,
                    onCheckedChange = { v ->
                        vm.updateSettings {
                            it.copy(displaySetting = it.displaySetting.copy(enableNativeTavernHud = v))
                        }
                    },
                    supportingContent = { Text("将 <scene> 时间地点与 <status> 角色状态/心理渲染为原生液态玻璃卡片，零 WebView 120Hz 流畅") },
                    headlineContent = { Text("原生液态玻璃场景与状态栏") },
                )
                if (settings.displaySetting.enableNativeTavernHud) {
                    switchItem(
                        checked = settings.displaySetting.autoInjectNativeTavernHudPrompt,
                        onCheckedChange = { v ->
                            vm.updateSettings {
                                it.copy(displaySetting = it.displaySetting.copy(autoInjectNativeTavernHudPrompt = v))
                            }
                        },
                        supportingContent = { Text("全角色卡自动注入三段式格式约定，并自动清理旧楼层状态块省 Token（自带 HTML 前端卡自动跳过）") },
                        headlineContent = { Text("自动注入场景与状态提示词") },
                    )
                    switchItem(
                        checked = settings.displaySetting.expandLatestTavernHud,
                        onCheckedChange = { v ->
                            vm.updateSettings {
                                it.copy(displaySetting = it.displaySetting.copy(expandLatestTavernHud = v))
                            }
                        },
                        supportingContent = { Text("最新楼层默认展开状态与心理抽屉，历史楼层默认折叠保持清爽") },
                        headlineContent = { Text("末楼默认展开状态抽屉") },
                    )
                    item(
                        onClick = {
                            draftHudPrompt = settings.displaySetting.nativeTavernHudCustomPrompt
                            pendingTemplateOverwrite = null
                            confirmResetHudPrompt = false
                            showHudPromptDialog = true
                        },
                        headlineContent = { Text("自定义状态栏提示词") },
                        supportingContent = {
                            val customPrompt = settings.displaySetting.nativeTavernHudCustomPrompt
                            val autoInjectOn = settings.displaySetting.autoInjectNativeTavernHudPrompt
                            val baseDesc = if (customPrompt.isNotBlank()) {
                                "已自定义（${customPrompt.length} 字）"
                            } else {
                                "使用默认角色状态模板（时间/地点/衣着/好感/心理）"
                            }
                            Text(if (autoInjectOn) baseDesc else "未开启自动注入（暂不生效）· $baseDesc")
                        },
                        trailingContent = {
                            Icon(HugeIcons.ArrowRight01, contentDescription = null)
                        },
                    )
                }
            }
        }
        if (settings.displaySetting.enableNativeTavernHud) {
            item(key = "hudPreview", contentType = "hudPreview") {
                CardGroup {
                    formItem(
                        headlineContent = { Text("实时样式预览（点击状态栏可折叠）") },
                    ) {
                        me.rerere.rikkahub.ui.components.message.TavernNativeHudPreviewCard()
                    }
                }
            }
        }
        if (isGlassThemeActive) {
            item(key = "layout", contentType = "layout") {
                CardGroup {
                    formItem(
                        headlineContent = { Text("酒馆对话布局预设") },
                        supportingContent = { Text("回声 Echo（默认头饰卡）/ 书卷 Whisper（长文无框）/ 涟漪 Ripple（对话气泡）") },
                    ) {
                        ConnectedChoiceButtons(
                            options = TavernLayoutStyle.entries,
                            selected = settings.displaySetting.tavernLayoutStyle,
                            onSelect = { style ->
                                vm.updateSettings {
                                    it.copy(displaySetting = it.displaySetting.copy(tavernLayoutStyle = style))
                                }
                            },
                        ) { style, selected ->
                            ConnectedChoiceLabel(
                                text = when (style) {
                                    TavernLayoutStyle.ECHO -> "回声"
                                    TavernLayoutStyle.WHISPER -> "书卷"
                                    TavernLayoutStyle.RIPPLE -> "涟漪"
                                },
                                selected = selected,
                            )
                        }
                    }
                    switchItem(
                        checked = settings.displaySetting.theaterPortraitAvatar,
                        onCheckedChange = { v ->
                            vm.updateSettings {
                                it.copy(displaySetting = it.displaySetting.copy(theaterPortraitAvatar = v))
                            }
                        },
                        supportingContent = { Text("首条消息或角色切换时，顶部居中浮叠 56dp 剧场大头像（Charites 风格）") },
                        headlineContent = { Text("剧场大头像") },
                    )
                    switchItem(
                        checked = settings.displaySetting.visualNovelMode,
                        onCheckedChange = { v ->
                            vm.updateSettings {
                                it.copy(displaySetting = it.displaySetting.copy(visualNovelMode = v))
                            }
                        },
                        supportingContent = { Text("上半屏留白完整展示背景立绘，底部悬浮单张剧情卡片") },
                        headlineContent = { Text("视觉小说（VN）沉浸模式") },
                    )
                }
            }
            item(key = "optics", contentType = "optics") {
                var frost by remember(settings.displaySetting.glassFrost) {
                    mutableStateOf(settings.displaySetting.glassFrost)
                }
                var bend by remember(settings.displaySetting.glassBend) {
                    mutableStateOf(settings.displaySetting.glassBend)
                }
                var shine by remember(settings.displaySetting.glassShine) {
                    mutableStateOf(settings.displaySetting.glassShine)
                }
                CardGroup {
                    formItem(
                        headlineContent = { Text("液态玻璃磨砂质感") },
                        supportingContent = { Text("数值越低越晶莹通透，越高越接近磨砂玻璃") },
                        trailingContent = { CardGroupValue("${(frost * 100).roundToInt()}%") },
                    ) {
                        Slider(
                            value = frost,
                            onValueChange = { frost = it },
                            onValueChangeFinished = {
                                vm.updateSettings {
                                    it.copy(displaySetting = it.displaySetting.copy(glassFrost = frost))
                                }
                            },
                            valueRange = 0f..1f,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    formItem(
                        headlineContent = { Text("光学折射强度") },
                        supportingContent = { Text("控制边缘卷唇弯曲与实时背景折射深度") },
                        trailingContent = { CardGroupValue("${(bend * 100).roundToInt()}%") },
                    ) {
                        Slider(
                            value = bend,
                            onValueChange = { bend = it },
                            onValueChangeFinished = {
                                vm.updateSettings {
                                    it.copy(displaySetting = it.displaySetting.copy(glassBend = bend))
                                }
                            },
                            valueRange = 0.3f..1.3f,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    formItem(
                        headlineContent = { Text("镜面高光亮度") },
                        supportingContent = { Text("调节 iOS 26 晶面斜角边缘高光强度") },
                        trailingContent = { CardGroupValue("${(shine * 100).roundToInt()}%") },
                    ) {
                        Slider(
                            value = shine,
                            onValueChange = { shine = it },
                            onValueChangeFinished = {
                                vm.updateSettings {
                                    it.copy(displaySetting = it.displaySetting.copy(glassShine = shine))
                                }
                            },
                            valueRange = 0.3f..1.3f,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    switchItem(
                        checked = settings.displaySetting.glassPrism,
                        onCheckedChange = { v ->
                            vm.updateSettings {
                                it.copy(displaySetting = it.displaySetting.copy(glassPrism = v))
                            }
                        },
                        supportingContent = { Text("在玻璃弯曲边缘启用微妙的 RGB 棱镜色散光晕") },
                        headlineContent = { Text("边缘棱镜色散") },
                    )
                }
            }
        }
        item(key = "wallpaper", contentType = "wallpaper") {
            CardGroup {
                item(
                    onClick = { settingBgPicker.launch("image/*") },
                    headlineContent = { Text(stringResource(R.string.theme_setting_background)) },
                    supportingContent = {
                        Text(
                            if (settings.displaySetting.settingBackgroundImagePath.isBlank()) stringResource(R.string.theme_background_not_set)
                            else stringResource(R.string.theme_background_set)
                        )
                    },
                    trailingContent = {
                        ItemActionMenu(
                            actions = listOf(
                                ItemAction(
                                    text = stringResource(R.string.action_reset),
                                    icon = HugeIcons.Delete01,
                                    destructive = true,
                                    enabled = settings.displaySetting.settingBackgroundImagePath.isNotBlank(),
                                    onClick = {
                                        deleteThemeFileIfOwned(
                                            context,
                                            settings.displaySetting.settingBackgroundImagePath,
                                            null,
                                        )
                                        vm.updateSettings {
                                            it.copy(displaySetting = it.displaySetting.copy(settingBackgroundImagePath = ""))
                                        }
                                    },
                                ),
                            )
                        )
                    },
                )
                switchItem(
                    checked = settings.displaySetting.enableMessageGenerationHapticEffect,
                    onCheckedChange = { v ->
                        vm.updateSettings {
                            it.copy(displaySetting = it.displaySetting.copy(enableMessageGenerationHapticEffect = v))
                        }
                    },
                    supportingContent = { Text(stringResource(R.string.setting_display_page_enable_message_generation_haptic_effect_desc)) },
                    headlineContent = { Text(stringResource(R.string.setting_display_page_enable_message_generation_haptic_effect_title)) },
                )
            }
        }
    }

    if (showHudPromptDialog) {
        val autoInjectOn = settings.displaySetting.autoInjectNativeTavernHudPrompt
        AlertDialog(
            onDismissRequest = {
                pendingTemplateOverwrite = null
                confirmResetHudPrompt = false
                showHudPromptDialog = false
            },
            title = { Text("自定义状态栏提示词") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!autoInjectOn) {
                        Text(
                            text = "提示：当前「自动注入场景与状态提示词」已关闭，保存后将仅留存模板，开启自动注入后才会发给模型。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        text = "点选风格模板快速填入，也可自由增删 <scene> / <status> 子标签：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    androidx.compose.foundation.layout.FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NATIVE_TAVERN_HUD_TEMPLATES.forEach { (label, template) ->
                            FilterChip(
                                selected = draftHudPrompt.trim() == template.trim(),
                                onClick = {
                                    confirmResetHudPrompt = false
                                    val trimmed = draftHudPrompt.trim()
                                    val isExistingTemplate = NATIVE_TAVERN_HUD_TEMPLATES.any { it.second.trim() == trimmed }
                                    if (trimmed.isNotEmpty() && !isExistingTemplate && trimmed != template.trim()) {
                                        pendingTemplateOverwrite = label to template
                                    } else {
                                        draftHudPrompt = template
                                        pendingTemplateOverwrite = null
                                    }
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                    pendingTemplateOverwrite?.let { (label, template) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "确认用「$label」覆盖当前内容？",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = {
                                draftHudPrompt = template
                                pendingTemplateOverwrite = null
                            }) { Text("覆盖") }
                            TextButton(onClick = { pendingTemplateOverwrite = null }) { Text("保留") }
                        }
                    }
                    if (confirmResetHudPrompt) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "确认清空自定义内容并恢复默认？",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = {
                                draftHudPrompt = ""
                                confirmResetHudPrompt = false
                                vm.updateSettings { latest ->
                                    latest.copy(
                                        displaySetting = latest.displaySetting.copy(
                                            nativeTavernHudCustomPrompt = ""
                                        )
                                    )
                                }
                                showHudPromptDialog = false
                            }) { Text("确认恢复") }
                            TextButton(onClick = { confirmResetHudPrompt = false }) { Text("取消") }
                        }
                    }
                    OutlinedTextField(
                        value = draftHudPrompt,
                        onValueChange = {
                            draftHudPrompt = it
                            pendingTemplateOverwrite = null
                            confirmResetHudPrompt = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 220.dp),
                        placeholder = {
                            Text("留空则使用默认角色状态模板（时间/地点/衣着/好感/心理）")
                        },
                        minLines = 5,
                        textStyle = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = draftHudPrompt.trim()
                        vm.updateSettings { latest ->
                            latest.copy(
                                displaySetting = latest.displaySetting.copy(
                                    nativeTavernHudCustomPrompt = trimmed
                                )
                            )
                        }
                        pendingTemplateOverwrite = null
                        confirmResetHudPrompt = false
                        showHudPromptDialog = false
                    }
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            if (draftHudPrompt.isNotBlank() || settings.displaySetting.nativeTavernHudCustomPrompt.isNotBlank()) {
                                confirmResetHudPrompt = true
                                pendingTemplateOverwrite = null
                            } else {
                                showHudPromptDialog = false
                            }
                        }
                    ) {
                        Text("恢复默认")
                    }
                    TextButton(onClick = {
                        pendingTemplateOverwrite = null
                        confirmResetHudPrompt = false
                        showHudPromptDialog = false
                    }) {
                        Text("取消")
                    }
                }
            },
        )
    }
}

private val NATIVE_TAVERN_HUD_TEMPLATES: List<Pair<String, String>> = listOf(
    "恋爱日常" to """
[Native Tavern HUD Format - 恋爱日常]
每次角色扮演回复请按以下三段结构输出，标签内只写纯文本，严禁输出 HTML/CSS 或代码块：
1. 回复开头输出当前场景：
<scene>
<time>日期与时间 · 天气</time>
<loc>具体地点</loc>
</scene>
2. 中间正常撰写生动连贯的故事正文与对白。
3. 回复末尾输出角色状态与内心独白：
<status>
<mood>当前心情与神情（简短）</mood>
<outfit>当前衣着与细节</outfit>
<action>当前动作或姿态</action>
<affinity>0-100数值/100（简短关系描述）</affinity>
<mind>角色此刻未说出口的真实心理活动</mind>
</status>
""".trimIndent(),
    "古风修仙" to """
[Native Tavern HUD Format - 古风修仙]
每次角色扮演回复请按以下三段结构输出，标签内只写纯文本，严禁输出 HTML/CSS 或代码块：
1. 回复开头输出当前时辰与地界：
<scene>
<time>时辰与节气 · 天象</time>
<loc>所处地界或宗门位置</loc>
</scene>
2. 中间正常撰写古风仙侠正文与对白。
3. 回复末尾输出修士状态与心境：
<status>
<境界>当前修为境界（如筑基中期）</境界>
<灵力>灵力充沛度与状态</灵力>
<outfit>当前道袍装束与佩饰</outfit>
<affinity>0-100数值/100（道缘/羁绊评价）</affinity>
<mind>角色此刻心境与暗自盘算</mind>
</status>
""".trimIndent(),
    "TRPG 跑团" to """
[Native Tavern HUD Format - TRPG 跑团]
每次跑团叙事回复请按以下三段结构输出，标签内只写纯文本，严禁输出 HTML/CSS 或代码块：
1. 回复开头输出回合与区域：
<scene>
<time>当前回合/场景阶段</time>
<loc>所处区域与环境特征</loc>
</scene>
2. 中间正常撰写调查/战斗叙事、检定过程与 NPC 反应。
3. 回复末尾输出角色数值与暗骰备注：
<status>
<HP>当前生命值/上限</HP>
<SAN>当前理智值/上限</SAN>
<装备>手持物品与关键道具</装备>
<mood>当前状态效果或异常</mood>
<mind>暗骰备注、线索提示或隐藏动向</mind>
</status>
""".trimIndent(),
    "赛博都市" to """
[Native Tavern HUD Format - 赛博都市]
每次赛博朋克回复请按以下三段结构输出，标签内只写纯文本，严禁输出 HTML/CSS 或代码块：
1. 回复开头输出时间与街区：
<scene>
<time>时间 · 霓虹夜雨/雾霾等天况</time>
<loc>所在街区或设施坐标</loc>
</scene>
2. 中间正常撰写赛博都市剧情与对白。
3. 回复末尾输出终端状态与神经低语：
<status>
<义体负载>当前负载百分比与散热状态</义体负载>
<通缉度>当前警戒星级/帮派威胁</通缉度>
<装备>武器、芯片与随身义体装备</装备>
<affinity>0-100数值/100（信任度/搭档评级）</affinity>
<mind>义体神经低语或角色未说出口的盘算</mind>
</status>
""".trimIndent(),
)

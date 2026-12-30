package me.rerere.rikkahub

import me.rerere.rikkahub.ui.theme.LocalSceneShown
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.navigation3.ui.NavDisplay
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.setSingletonImageLoaderFactory
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.cachecontrol.CacheControlCacheStrategy
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import me.rerere.ui.toast.Toaster
import me.rerere.ui.toast.rememberToasterState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.db.DatabaseMigrationTracker
import me.rerere.rikkahub.data.db.MigrationState
import me.rerere.rikkahub.data.event.AppEvent
import me.rerere.rikkahub.data.event.AppEventBus
import me.rerere.rikkahub.data.repository.MediaCreationRepository
import me.rerere.rikkahub.service.MediaCreationForegroundService
import me.rerere.rikkahub.ui.activity.SafeModeActivity
import me.rerere.rikkahub.ui.components.ui.BackupLaunchReminderDialog
import me.rerere.rikkahub.ui.components.ui.shouldShowLaunchReminder
import me.rerere.rikkahub.ui.components.ui.TTSController
import me.rerere.rikkahub.ui.context.LocalASRState
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.context.LocalSharedTransitionScope
import me.rerere.rikkahub.ui.context.LocalTTSState
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.hooks.readBooleanPreference
import me.rerere.rikkahub.ui.hooks.readStringPreference
import me.rerere.rikkahub.ui.hooks.rememberCustomAsrState
import me.rerere.rikkahub.ui.hooks.rememberCustomTtsState
import me.rerere.rikkahub.ui.pages.assistant.AssistantPage
import me.rerere.rikkahub.ui.pages.assistant.detail.AssistantBasicPage
import me.rerere.rikkahub.ui.pages.assistant.detail.AssistantDetailPage
import me.rerere.rikkahub.ui.pages.assistant.detail.AssistantExtensionsPage
import me.rerere.rikkahub.ui.pages.assistant.detail.AssistantLocalToolPage
import me.rerere.rikkahub.ui.pages.assistant.detail.AssistantMcpPage
import me.rerere.rikkahub.ui.pages.assistant.detail.AssistantMemoryPage
import me.rerere.rikkahub.ui.pages.assistant.detail.AssistantPromptPage
import me.rerere.rikkahub.ui.pages.assistant.detail.AssistantRequestPage
import me.rerere.rikkahub.ui.pages.backup.BackupPage
import me.rerere.rikkahub.ui.pages.chat.ChatPage
import me.rerere.rikkahub.ui.pages.rescue.DataRescuePage
import me.rerere.rikkahub.ui.pages.couple.CoupleAnniversaryBookPage
import me.rerere.rikkahub.ui.pages.couple.CoupleDiaryPage
import me.rerere.rikkahub.ui.pages.couple.CoupleMomentsPage
import me.rerere.rikkahub.ui.pages.couple.CoupleSpacePage
import me.rerere.rikkahub.ui.pages.life.LifeHubPage
import me.rerere.rikkahub.ui.pages.voice.VideoCallPage
import me.rerere.rikkahub.ui.pages.voice.VoiceCallPage
import me.rerere.rikkahub.ui.pages.chat.GroupChatListPage
import me.rerere.rikkahub.ui.pages.chat.GroupChatPage
import me.rerere.rikkahub.ui.pages.setting.PersonaPage
import me.rerere.rikkahub.ui.pages.setting.AuthorsNotePage
import me.rerere.rikkahub.ui.pages.debug.DebugPage
import me.rerere.rikkahub.ui.pages.extensions.ExtensionsPage
import me.rerere.rikkahub.ui.pages.extensions.PromptPage
import me.rerere.rikkahub.ui.pages.extensions.QuickMessagesPage
// 本地 Skills 页仍位于 extensions 包（未随上游迁移到 .skills 子包），故此处保持本地路径
import me.rerere.rikkahub.ui.pages.extensions.SkillDetailPage
import me.rerere.rikkahub.ui.pages.extensions.SkillsPage
import me.rerere.rikkahub.ui.pages.memory.MemoryFilePage
import me.rerere.rikkahub.ui.pages.extensions.workspace.WorkspacePage
import me.rerere.rikkahub.ui.pages.extensions.workspace.WorkspaceDetailPage
import me.rerere.rikkahub.ui.pages.extensions.workspace.WorkspaceFileEditorPage
import me.rerere.rikkahub.ui.pages.extensions.workspace.WorkspaceTerminalPage
import me.rerere.rikkahub.plugin.ui.PluginDetailPage
import me.rerere.rikkahub.plugin.ui.PluginFolderPage
import me.rerere.rikkahub.plugin.ui.PluginManagePage
import me.rerere.rikkahub.ui.pages.favorite.FavoritePage
import me.rerere.rikkahub.ui.pages.history.HistoryPage
import me.rerere.rikkahub.ui.pages.log.LogPage
import me.rerere.rikkahub.ui.pages.mediacreation.MediaCreationPage
import me.rerere.rikkahub.ui.pages.mediacreation.MediaCreationSessionsPage
import me.rerere.rikkahub.ui.pages.search.SearchPage
import me.rerere.rikkahub.ui.pages.setting.SettingAboutPage
import me.rerere.rikkahub.ui.pages.setting.SettingCrashLogPage
import me.rerere.rikkahub.ui.pages.setting.SettingBrowserPage
import me.rerere.rikkahub.ui.pages.setting.SettingPreferencesPage
import me.rerere.rikkahub.ui.pages.setting.SettingPreferencesThemePage
import me.rerere.rikkahub.ui.pages.setting.SettingPreferencesNotificationPage
import me.rerere.rikkahub.ui.pages.setting.SettingPreferencesGeneralPage
import me.rerere.rikkahub.ui.pages.setting.SettingPreferencesNetworkPage
import me.rerere.rikkahub.ui.pages.setting.SettingPreferencesUIPage
import me.rerere.rikkahub.ui.pages.setting.SettingThemePage
import me.rerere.rikkahub.ui.pages.setting.SettingDisplayColorPage
import me.rerere.rikkahub.ui.pages.setting.SettingDonatePage
import me.rerere.rikkahub.ui.pages.setting.SettingFilesPage
import me.rerere.rikkahub.ui.pages.setting.SettingMcpDetailPage
import me.rerere.rikkahub.ui.pages.setting.SettingMcpPage
import me.rerere.rikkahub.ui.pages.setting.SettingModelPage
import me.rerere.rikkahub.ui.pages.setting.SettingPage
import me.rerere.rikkahub.ui.pages.setting.SettingPreRequestHookPage
import me.rerere.rikkahub.ui.pages.setting.SettingProactiveMessagePage
import me.rerere.rikkahub.ui.pages.setting.SettingProviderDetailPage
import me.rerere.rikkahub.ui.pages.setting.SettingProviderPage
import me.rerere.rikkahub.ui.pages.setting.SettingSearchDetailPage
import me.rerere.rikkahub.ui.pages.setting.SettingSearchPage
import me.rerere.rikkahub.ui.pages.setting.SettingQqBotPage
import me.rerere.rikkahub.ui.pages.setting.SettingMediaPage
import me.rerere.rikkahub.ui.pages.setting.SettingSpeechPage
import me.rerere.rikkahub.ui.pages.setting.SettingTtsPlaybackPage
import me.rerere.rikkahub.ui.pages.setting.SettingWebPage
import me.rerere.rikkahub.ui.pages.setting.SettingWeixinBotPage
import me.rerere.rikkahub.ui.pages.setting.SettingHuaDengCompatPage
import me.rerere.rikkahub.ui.pages.setting.SettingHuaDengPage
import me.rerere.rikkahub.ui.pages.setting.SettingTavernPage
import me.rerere.rikkahub.ui.pages.setting.TavernRegexPage
import me.rerere.rikkahub.ui.pages.setting.SettingJevPage
import me.rerere.rikkahub.ui.pages.setting.SettingSecurityPage
import me.rerere.rikkahub.ui.pages.share.handler.ShareHandlerPage
import me.rerere.rikkahub.ui.pages.stats.StatsPage
import me.rerere.rikkahub.ui.pages.translator.TranslatorPage
import me.rerere.rikkahub.ui.pages.webview.WebViewPage
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import me.rerere.rikkahub.ui.hooks.rememberAmoledDarkMode
import me.rerere.rikkahub.ui.theme.LiquidGlassAmbientBackdrop
import me.rerere.rikkahub.ui.theme.LiquidGlassSheetHostState
import me.rerere.rikkahub.ui.theme.LiquidGlassSheetOverlayHost
import me.rerere.rikkahub.ui.theme.LocalBackdropOnlyHazeState
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.rikkahub.ui.theme.LocalHazeState
import me.rerere.rikkahub.ui.theme.LocalLiquidGlassSheetHost
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.LocalSceneCovered
import me.rerere.rikkahub.ui.theme.LocalSceneTopActive
import me.rerere.rikkahub.ui.theme.LocalSettingsBackdropActive
import me.rerere.rikkahub.ui.theme.PreBlurredBackdropHost
import me.rerere.rikkahub.ui.theme.warmUpSettingBackdrop
import me.rerere.rikkahub.ui.theme.isGlass
import me.rerere.rikkahub.ui.theme.RikkahubTheme
import me.rerere.rikkahub.utils.CrashHandler
import me.rerere.rikkahub.utils.openUsageAccessSettings
import me.rerere.workspace.WorkspaceStorageArea
import okhttp3.OkHttpClient
import org.koin.android.ext.android.inject
import org.koin.compose.koinInject
import kotlin.uuid.Uuid
import me.rerere.rikkahub.ui.pages.onboarding.OnboardingPage
import me.rerere.rikkahub.ui.pages.onboarding.OnboardingState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.flow.first

private const val TAG = "RouteActivity"
private const val ACTION_TRANSLATE = "me.rerere.rikkahub.action.TRANSLATE"
private const val ACTION_MEDIA_CREATION = "me.rerere.rikkahub.action.MEDIA_CREATION"
internal const val ACTION_DATA_RESCUE = "me.rerere.rikkahub.action.DATA_RESCUE"
internal const val ACTION_MINI_APP = "me.rerere.rikkahub.action.MINI_APP"
internal const val EXTRA_MINI_APP_PLUGIN_ID = "miniAppPluginId"
internal const val EXTRA_MINI_APP_ID = "miniAppId"

internal fun shouldEnterSafeMode(hasCrashed: Boolean, action: String?): Boolean =
    hasCrashed && action != ACTION_DATA_RESCUE

class RouteActivity : ComponentActivity() {
    private val okHttpClient by inject<OkHttpClient>()
    private val settingsStore by inject<SettingsStore>()
    private val mediaCreationRepository by inject<MediaCreationRepository>()
    private var navStack by mutableStateOf<TrackedNavBackStack?>(null, referentialEqualityPolicy())
    private var rescueLaunch by mutableStateOf(false)
    private val pendingIntents = ArrayDeque<Intent>()

    // Volume key listener registry — last registered handler wins
    internal val volumeKeyListeners = mutableListOf<(isVolumeUp: Boolean) -> Boolean>()

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val isVolumeUp = when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> true
                KeyEvent.KEYCODE_VOLUME_DOWN -> false
                else -> return super.dispatchKeyEvent(event)
            }
            if (volumeKeyListeners.lastOrNull()?.invoke(isVolumeUp) == true) return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun redirectToSafeModeIfNeeded(): Boolean {
        if (!shouldEnterSafeMode(CrashHandler.hasCrashed(this), intent.action)) return false
        startActivity(Intent(this, SafeModeActivity::class.java))
        finish()
        return true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        disableNavigationBarContrast()
        super.onCreate(savedInstanceState)
        if (redirectToSafeModeIfNeeded()) return
        rescueLaunch = intent.action == ACTION_DATA_RESCUE
        // Android 13+ 请求通知权限（后台生成需要）
        if (!rescueLaunch && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
        if (!rescueLaunch && savedInstanceState == null) {
            handleIntent(intent)
        }
        setContent {
            val isChatOnTop by remember { derivedStateOf { navStack?.lastOrNull() is Screen.Chat } }
            RikkahubTheme(isChatRoute = isChatOnTop) {
                setSingletonImageLoaderFactory { context ->
                    ImageLoader.Builder(context)
                        .crossfade(true)
                        .components {
                            add(
                                OkHttpNetworkFetcherFactory(
                                    callFactory = { okHttpClient },
                                    cacheStrategy = { CacheControlCacheStrategy() },
                                )
                            )
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                add(AnimatedImageDecoder.Factory())
                            } else {
                                add(GifDecoder.Factory())
                            }
                            add(SvgDecoder.Factory(scaleToDensity = true))
                        }
                        .build()
                }
                AppRoutes()
            }
        }
    }

    private fun disableNavigationBarContrast() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (redirectToSafeModeIfNeeded()) return
        if (intent.action == ACTION_DATA_RESCUE) {
            pendingIntents.clear()
            navStack = null
            rescueLaunch = true
            return
        }
        rescueLaunch = false
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        val backStack = navStack ?: run {
            // Compose 尚未创建导航栈，待就绪后处理。
            pendingIntents.addLast(intent)
            return
        }
        val destination = when (intent.action) {
            ACTION_TRANSLATE -> Screen.Translator
            ACTION_MEDIA_CREATION -> {
                openNewMediaCreation(backStack)
                null
            }
            ACTION_MINI_APP -> Screen.PluginMiniApp(
                pluginId = intent.getStringExtra(EXTRA_MINI_APP_PLUGIN_ID).orEmpty(),
                miniAppId = intent.getStringExtra(EXTRA_MINI_APP_ID).orEmpty(),
            )
            Intent.ACTION_SEND -> Screen.ShareHandler(
                text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty(),
                streamUri = intent.getStringExtra(Intent.EXTRA_STREAM),
            )
            Intent.ACTION_PROCESS_TEXT -> Screen.ShareHandler(
                text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty(),
            )
            else -> mediaCreationDestination(intent)
                ?: intent.getStringExtra("conversationId")?.let { Screen.Chat(it) }
        }
        if (destination != null && backStack.lastOrNull() != destination) {
            backStack.add(destination)
        }
    }

    // 快捷方式没有指定会话，打开一个空会话
    private fun openNewMediaCreation(backStack: MutableList<NavKey>) {
        lifecycleScope.launch {
            val destination = Screen.MediaCreation(mediaCreationRepository.newSession().id.toString())
            if (backStack.lastOrNull() != destination) backStack.add(destination)
        }
    }

    // 媒体创作的通知带着会话 ID，点击后直接打开那个会话
    private fun mediaCreationDestination(intent: Intent): Screen? {
        val sessionId = intent.getStringExtra(MediaCreationForegroundService.EXTRA_MEDIA_SESSION_ID) ?: return null
        return runCatching { Uuid.parse(sessionId) }.getOrNull()?.let { Screen.MediaCreation(it.toString()) }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    fun AppRoutes() {
        val toastState = rememberToasterState()
        val settings by settingsStore.settingsFlow.collectAsStateWithLifecycle()
        // 独立根栈：即使设置读盘挂起或失败，也能修复数据；返回时不创建聊天页。
        if (rescueLaunch) {
            val startScreen = Screen.DataRescue
            val rescueStack = rememberNavBackStack(startScreen)
            CompositionLocalProvider(
                LocalNavController provides Navigator(rescueStack, onRootBack = { finish() }),
                LocalSettings provides settings,
                LocalToaster provides toastState,
            ) {
                val amoled by rememberAmoledDarkMode()
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    if (LocalMaterialMode.current.isGlass && !(LocalDarkMode.current && amoled)) {
                        LiquidGlassAmbientBackdrop(modifier = Modifier.matchParentSize(), subtle = true)
                    }
                    NavDisplay(
                        backStack = rescueStack,
                        onBack = { finish() },
                        entryProvider = entryProvider {
                            entry<Screen.DataRescue> { DataRescuePage() }
                        },
                    )
                    Toaster(state = toastState, modifier = Modifier.align(Alignment.TopCenter))
                }
            }
            return
        }
        val tts = rememberCustomTtsState()
        val asr = rememberCustomAsrState()
        val eventBus = koinInject<AppEventBus>()
        LaunchedEffect(tts) {
            eventBus.events.collect { event ->
                when (event) {
                    is AppEvent.Speak -> tts.speak(event.text)
                    is AppEvent.OpenUsageAccessSettings -> this@RouteActivity.openUsageAccessSettings()
                    is AppEvent.ChatGenerationUpdate -> Unit // 由 ChatNotificationManager 消费
                    is AppEvent.ChatGenerationEnded -> Unit // 由 ChatNotificationManager 消费
                }
            }
        }
        val migrationState by DatabaseMigrationTracker.state.collectAsStateWithLifecycle()

        // 首次启动先走引导。
        //
        // 判定放在这里而不是更早的 Activity 生命周期里，是因为它需要
        // 一个 Context 读偏好，而这里刚好有；同时它又必须早于任何
        // 对话数据的加载——用户连模型都还没配，给他一个空对话列表
        // 只会让人以为 App 坏了。
        //
        // **已经有模型就不弹。** 这一条比「看过没有」更准确：
        //   · 从旧版本升级上来的用户，本地早有配好的模型，
        //     给他看一遍「请选择提供商」纯属打扰
        //   · 用户自己已经配过，说明他不需要引导
        // 判断依据是「真的有可用的 provider + 至少一个模型」，
        // 而不是某个标记位——标记位只记录「引导走过没有」，
        // 表达不了「他已经能用了」。
        //
        // ⚠️ 必须等设置真正加载完再判。
        //
        // settingsFlow 的初值是 Settings.dummy()（providers 为空），
        // DataStore 读完才换成真实值。若在首帧就下结论，hasUsableModel
        // 会算出 false —— 刚导入完备份的用户重启后会被再弹一次引导，
        // 而他明明什么都配好了。
        //
        // 而 startScreen 只算一次（rememberNavBackStack 持有它），
        // 算错就定死了。所以这里先等一次「已加载」信号。
        var settingsLoaded by remember { mutableStateOf(!settings.init) }
        var settingsFailed by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            try {
                settingsStore.settingsFlowRaw.first()
                settingsLoaded = true
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                settingsFailed = true
            }
        }
        if (settingsFailed) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.settings_load_failed))
            }
            return
        }
        if (!settingsLoaded || settings.init) {
            // 加载中：先什么都不决定。这一屏通常只闪一下。
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return
        }

        val hasUsableModel = settings.providers.any { provider ->
            provider.enabled && provider.models.isNotEmpty()
        }
        val needsOnboarding = !OnboardingState.isCompleted(this) && !hasUsableModel

        val startScreen: Screen = if (needsOnboarding) {
            Screen.Onboarding
        } else {
            Screen.Chat(
                id = if (readBooleanPreference("create_new_conversation_on_start", true)) {
                    Uuid.random().toString()
                } else {
                    readStringPreference(
                        "lastConversationId",
                        Uuid.random().toString()
                    ) ?: Uuid.random().toString()
                }
            )
        }

        val rawBackStack = rememberNavBackStack(startScreen)
        val backStack = remember(rawBackStack) { TrackedNavBackStack(rawBackStack) }
        SideEffect {
            navStack = backStack
            while (pendingIntents.isNotEmpty()) {
                handleIntent(pendingIntents.removeFirst())
            }
        }

        SharedTransitionLayout {
            CompositionLocalProvider(
                LocalNavController provides Navigator(backStack),
                LocalSharedTransitionScope provides this,
                LocalSettings provides settings,
                LocalToaster provides toastState,
                LocalTTSState provides tts,
                LocalASRState provides asr,
            ) {
                TTSController()
                val settingBackdropPath = settings.displaySetting.settingBackgroundImagePath
                val topRoute = backStack.lastOrNull() as? Screen
                val isSettingRoute = topRoute?.isSettingScreen() == true
                val isChatRoute = topRoute is Screen.Chat
                val amoledDarkMode by rememberAmoledDarkMode()
                val effectiveAmoledDarkMode = LocalDarkMode.current && amoledDarkMode
                val isGlassMode = LocalMaterialMode.current.isGlass
                val baseBackgroundColor = MaterialTheme.colorScheme.background
                val globalHazeState = rememberHazeState()
                val sheetBackdropHazeState = rememberHazeState()
                val sheetHostState = remember { LiquidGlassSheetHostState() }
                val hasActiveSheet = sheetHostState.entries.isNotEmpty()

                // 主界面启动稳定后，在后台静默预热设置页壁纸原图与预模糊缓冲，确保点击进入设置第 1 帧零等待
                val activityContext = LocalContext.current
                val windowSize = LocalWindowInfo.current.containerSize
                val settingOverlayArgb = baseBackgroundColor.copy(alpha = if (isGlassMode) 0.52f else 0.85f).toArgb()
                val ambientDark = LocalDarkMode.current.takeIf { settingBackdropPath.isBlank() && isGlassMode && !effectiveAmoledDarkMode }
                LaunchedEffect(settingBackdropPath, windowSize, settingOverlayArgb, ambientDark) {
                    if ((settingBackdropPath.isNotBlank() || ambientDark != null) && windowSize.width >= 16 && windowSize.height >= 16) {
                        delay(600L)
                        warmUpSettingBackdrop(
                            context = activityContext,
                            imagePath = settingBackdropPath,
                            viewportWidth = windowSize.width,
                            viewportHeight = windowSize.height,
                            overlayArgb = settingOverlayArgb,
                            ambientDark = ambientDark,
                        )
                    }
                }

                // Nav3 OverlayScene 遮盖状态：按 key -> OverlayCoverageRecord(depth, controller) 记录已完全盖住底层的 Overlay，
                // 严格按栈深度与 Controller 实例身份判断与清理，杜绝动画完成顺序竞态与同 key 新旧实例误删
                val fullyCoveringOverlayDepths = remember { mutableStateMapOf<Any, OverlayCoverageRecord>() }
                val chatCoveredState = remember {
                    derivedStateOf { fullyCoveringOverlayDepths.isNotEmpty() }
                }
                val latestSettingBackdropPath by rememberUpdatedState(settingBackdropPath)
                val latestIsGlassMode by rememberUpdatedState(isGlassMode)
                val latestAmoledDarkMode by rememberUpdatedState(effectiveAmoledDarkMode)
                val latestBaseBackground by rememberUpdatedState(baseBackgroundColor)
                val keepChatSceneStrategy = remember(backStack) {
                    KeepChatOverlaySceneStrategy(
                        backStack = backStack,
                        isSettingEntry = { entries ->
                            (backStack.getOrNull(entries.lastIndex) as? Screen)?.isSettingScreen() == true
                        },
                        isOpaqueMediaEntry = { entries ->
                            backStack.getOrNull(entries.lastIndex) is Screen.VideoCall
                        },
                        settingBackdropPathProvider = { latestSettingBackdropPath },
                        isGlassModeProvider = { latestIsGlassMode },
                        amoledDarkModeProvider = { latestAmoledDarkMode },
                        baseBackgroundProvider = { latestBaseBackground },
                        fullyCoveringOverlayDepths = fullyCoveringOverlayDepths,
                    )
                }

                // 仅在栈内没有 ChatPage 走 Overlay 兜底时（如独立路由）由外层承接背景
                val chatInBackStack = backStack.any { it is Screen.Chat }
                val showOuterSettingBackdrop = !chatInBackStack && settingBackdropPath.isNotBlank() && isSettingRoute
                val showOuterGlassAmbient = !chatInBackStack && isGlassMode && !effectiveAmoledDarkMode && !showOuterSettingBackdrop && !isChatRoute && topRoute !is Screen.VideoCall

                CompositionLocalProvider(LocalLiquidGlassSheetHost provides sheetHostState) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics { testTagsAsResourceId = true }
                        .background(baseBackgroundColor)
                ) {
                    // 仅当同 Window 二级弹窗打开且当前无 WebView 时才挂载整屏 Haze 2.0 采样源，平时零额外全屏离屏录制且纵深保护 WebView；
                    // 同步向全局安全协议申报挂载状态，确保 WebView 子树绝不会在 sheetBackdropHazeState 未摘除前首帧挂载。
                    val webViewActive = me.rerere.rikkahub.ui.components.richtext.WebViewPresence.active
                    val sheetSourceAttached = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
                        hasActiveSheet && !webViewActive
                    me.rerere.rikkahub.ui.components.richtext.TrackUnsafeHazeHost(
                        attached = sheetSourceAttached,
                        global = true,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (sheetSourceAttached) Modifier.hazeSource(sheetBackdropHazeState) else Modifier)
                    ) {
                    if (showOuterSettingBackdrop) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .hazeSource(globalHazeState),
                        ) {
                            AsyncImage(
                                model = settingBackdropPath,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(baseBackgroundColor.copy(alpha = if (isGlassMode) 0.52f else 0.85f)),
                            )
                        }
                    } else if (showOuterGlassAmbient) {
                        LiquidGlassAmbientBackdrop(
                            modifier = Modifier
                                .matchParentSize()
                                .hazeSource(globalHazeState),
                            subtle = !isSettingRoute,
                        )
                    }
                    // 仅在独立无 Chat 路由挂载了外层背景时提供外层 Backdrop/Haze 源；
                    // 绝不在顶层把 MaterialTheme.colorScheme.background 改为 Color.Transparent，
                    // 既保证聊天页/WebView 保持真实背景色，也保证路由切换不触发顶层 MaterialTheme 重组。
                    val hasOuterBackdrop = showOuterSettingBackdrop || showOuterGlassAmbient
                    CompositionLocalProvider(
                        LocalSettingsBackdropActive provides hasOuterBackdrop,
                        LocalHazeState provides if (hasOuterBackdrop) globalHazeState else null,
                        LocalBackdropOnlyHazeState provides if (hasOuterBackdrop) globalHazeState else null,
                    ) {
                    NavDisplay(
                        backStack = backStack,
                        entryDecorators = listOf(
                            rememberSaveableStateHolderNavEntryDecorator(),
                            rememberViewModelStoreNavEntryDecorator(),
                        ),
                        sceneStrategies = listOf(keepChatSceneStrategy),
                        modifier = Modifier.fillMaxSize(),
                        // 同一帧内连续两次返回时 NavDisplay 的返回状态还没更新，会多回调一次，不加判断会把栈弹空
                        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                        transitionSpec = {
                            if (targetState.key is Screen.Chat && initialState.key is Screen.Chat) {
                                fadeIn(tween(220)) togetherWith fadeOut(tween(220))
                            } else if (backStack.size == 1) {
                                fadeIn(tween(220)) togetherWith fadeOut(tween(220))
                            } else {
                                // 纯 GPU 位移 + 淡入淡出（不做整页 scale 缩放，避免含 Haze/LazyColumn 页面每帧重光栅化）
                                (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 4 } + fadeIn(tween(210))) togetherWith
                                    (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 12 } + fadeOut(tween(180)))
                            }
                        },
                        popTransitionSpec = {
                            if (targetState.key is Screen.Chat && initialState.key is Screen.Chat) {
                                fadeIn(tween(220)) togetherWith fadeOut(tween(220))
                            } else {
                                ((slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 12 } + fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 3 } + fadeOut(tween(200))))
                                    .apply { targetContentZIndex = -1f }
                            }
                        },
                        predictivePopTransitionSpec = {
                            if (targetState.key is Screen.Chat && initialState.key is Screen.Chat) {
                                fadeIn(tween(220)) togetherWith fadeOut(tween(220))
                            } else {
                                ((slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 12 } + fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 3 } + fadeOut(tween(200))))
                                    .apply { targetContentZIndex = -1f }
                            }
                        },
                        entryProvider = entryProvider {
                            entry<Screen.Chat>(
                                metadata = mapOf(METADATA_KEEP_CHAT_ALIVE to true),
                            ) { key ->
                                // Chat 常驻在 OverlayScene 之下不被 dispose；被完全遮盖时移出视口外、清空无障碍语义并置 alpha=0，
                                // 彻底阻断点击穿透、侧滑抽屉误触与 TalkBack 泄漏
                                val chatCovered = chatCoveredState.value
                                CompositionLocalProvider(
                                    LocalSceneCovered provides chatCoveredState,
                                    LocalSceneTopActive provides isChatRoute,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .layout { measurable, constraints ->
                                                val placeable = measurable.measure(constraints)
                                                val offscreenX = if (constraints.hasBoundedWidth) {
                                                    constraints.maxWidth * 2
                                                } else {
                                                    placeable.width * 2
                                                }
                                                layout(placeable.width, placeable.height) {
                                                    if (chatCoveredState.value) {
                                                        placeable.place(offscreenX, 0)
                                                    } else {
                                                        placeable.place(0, 0)
                                                    }
                                                }
                                            }
                                            .then(if (chatCovered) Modifier.clearAndSetSemantics {} else Modifier)
                                            .graphicsLayer { alpha = if (chatCoveredState.value) 0f else 1f },
                                    ) {
                                        ChatPage(
                                            id = Uuid.parse(key.id),
                                            text = key.text,
                                            files = key.files.map { it.toUri() },
                                            nodeId = key.nodeId?.let { Uuid.parse(it) },
                                            messageId = key.messageId?.let { Uuid.parse(it) },
                                        )
                                    }
                                }
                            }

                            entry<Screen.ShareHandler> { key ->
                                ShareHandlerPage(
                                    text = key.text,
                                    image = key.streamUri
                                )
                            }

                            entry<Screen.History> {
                                HistoryPage()
                            }

                            entry<Screen.Favorite> {
                                FavoritePage()
                            }

                            entry<Screen.Assistant> {
                                AssistantPage()
                            }

                            entry<Screen.AssistantDetail> { key ->
                                AssistantDetailPage(key.id)
                            }

                            entry<Screen.AssistantBasic> { key ->
                                AssistantBasicPage(key.id)
                            }

                            entry<Screen.AssistantPrompt> { key ->
                                AssistantPromptPage(key.id)
                            }

                            entry<Screen.AssistantMemory> { key ->
                                AssistantMemoryPage(key.id)
                            }

                            entry<Screen.MemoryFile> { key ->
                                MemoryFilePage(memoryId = key.memoryId, path = key.path)
                            }

                            entry<Screen.AssistantRequest> { key ->
                                AssistantRequestPage(key.id)
                            }

                            entry<Screen.AssistantMcp> { key ->
                                AssistantMcpPage(key.id)
                            }

                            entry<Screen.AssistantLocalTool> { key ->
                                AssistantLocalToolPage(key.id)
                            }

                            entry<Screen.AssistantInjections> { key ->
                                AssistantExtensionsPage(key.id)
                            }

                            entry<Screen.Translator> {
                                TranslatorPage()
                            }

                            entry<Screen.Onboarding> {
                                OnboardingPage(
                                    // 可选项那几项要能跳进对应页面，
                                    // 用户不用自己去找入口。
                                    onNavigate = { destination -> backStack.add(destination) },
                                    onFinish = {
                                        // 先把引导从回退栈里摘掉，再进主界面。
                                        // 顺序反过来的话，用户按返回键会退回引导，
                                        // 而他明明已经配好了。
                                        backStack.removeLastOrNull()
                                        backStack.add(Screen.Chat(Uuid.random().toString()))
                                    },
                                )
                            }

                            entry<Screen.Setting> {
                                SettingPage()
                            }

                            entry<Screen.Backup> {
                                BackupPage()
                            }

                            entry<Screen.DataRescue> {
                                DataRescuePage()
                            }

                            

                            entry<Screen.MediaCreationSessions> {
                                MediaCreationSessionsPage()
                            }

                            // 从会话列表展开（容器变换），页面本身只做淡入淡出，避免和平移打架
                            entry<Screen.MediaCreation>(
                                metadata = NavDisplay.transitionSpec { fadeIn() togetherWith fadeOut() }
                                    + NavDisplay.popTransitionSpec { fadeIn() togetherWith fadeOut() }
                                    + NavDisplay.predictivePopTransitionSpec { fadeIn() togetherWith fadeOut() }
                            ) { key ->
                                MediaCreationPage(key.id)
                            }

                            entry<Screen.WebView> { key ->
                                WebViewPage(key.url, key.contentId)
                            }

                            entry<Screen.SettingTheme> {
                                SettingThemePage()
                            }

                            entry<Screen.SettingDisplayColor> {
                                SettingDisplayColorPage()
                            }

                            entry<Screen.SettingPreferences> {
                                SettingPreferencesPage()
                            }

                            entry<Screen.SettingPreferencesTheme> {
                                SettingPreferencesThemePage()
                            }

                            entry<Screen.SettingPreferencesNotification> {
                                SettingPreferencesNotificationPage()
                            }

                            entry<Screen.SettingPreferencesGeneral> {
                                SettingPreferencesGeneralPage()
                            }

                            entry<Screen.SettingPreferencesUI> {
                                SettingPreferencesUIPage()
                            }

                            entry<Screen.SettingPreferencesNetwork> {
                                SettingPreferencesNetworkPage()
                            }

                            entry<Screen.SettingProvider> {
                                SettingProviderPage()
                            }

                            entry<Screen.SettingProviderDetail> { key ->
                                val id = Uuid.parse(key.providerId)
                                SettingProviderDetailPage(id = id)
                            }

                            entry<Screen.SettingModels> {
                                SettingModelPage()
                            }

                            entry<Screen.SettingAbout> {
                                SettingAboutPage()
                            }

                            entry<Screen.SettingCrashLog> {
                                SettingCrashLogPage(onBack = { if (backStack.size > 1) backStack.removeLastOrNull() })
                            }

                            entry<Screen.SettingSearch> {
                                SettingSearchPage()
                            }

                            entry<Screen.SettingSearchDetail> { key ->
                                val id = Uuid.parse(key.serviceId)
                                SettingSearchDetailPage(id)
                            }

                            entry<Screen.SettingSpeech> {
                                SettingSpeechPage()
                            }

                            entry<Screen.SettingTtsPlayback> {
                                SettingTtsPlaybackPage()
                            }

                            entry<Screen.SettingMedia> {
                                SettingMediaPage()
                            }

                            entry<Screen.SettingMcp> {
                                SettingMcpPage()
                            }

                            entry<Screen.SettingMcpDetail> { key ->
                                SettingMcpDetailPage(id = Uuid.parse(key.serverId))
                            }

                            entry<Screen.SettingDonate> {
                                SettingDonatePage()
                            }

                            entry<Screen.SettingFiles> {
                                SettingFilesPage()
                            }

                            entry<Screen.SettingWeb> {
                                SettingWebPage()
                            }

                            entry<Screen.SettingTavern> {
                                SettingTavernPage()
                            }

                            entry<Screen.SettingTavernRegex> {
                                TavernRegexPage()
                            }

                            entry<Screen.SettingHuaDeng> {
                                SettingHuaDengPage()
                            }

                            entry<Screen.SettingHuaDengCompat> {
                                SettingHuaDengCompatPage()
                            }

                            entry<Screen.SettingJev> {
                                SettingJevPage()
                            }

                            entry<Screen.SettingSecurity> {
                                SettingSecurityPage()
                            }

                            entry<Screen.SettingBrowser> {
                                SettingBrowserPage()
                            }

                            entry<Screen.SettingWeixinBot> {
                                SettingWeixinBotPage()
                            }

                            entry<Screen.SettingQqBot> {
                                SettingQqBotPage()
                            }

                            entry<Screen.SettingProactiveMessage> {
                                SettingProactiveMessagePage()
                            }

                            entry<Screen.SettingPreRequestHook> {
                                SettingPreRequestHookPage()
                            }

                            entry<Screen.Debug> {
                                DebugPage()
                            }

                            entry<Screen.Log> {
                                LogPage()
                            }

                            entry<Screen.Extensions> {
                                ExtensionsPage()
                            }

                            entry<Screen.QuickMessages> {
                                QuickMessagesPage()
                            }

                            entry<Screen.Prompts> {
                                PromptPage()
                            }

                            entry<Screen.Skills> {
                                SkillsPage()
                            }

                            entry<Screen.SkillDetail> { key ->
                                SkillDetailPage(skillName = key.skillName)
                            }

                            entry<Screen.Plugins> {
                                PluginManagePage(
                                    onNavigateToFolder = { folderId ->
                                        backStack.add(Screen.PluginFolder(folderId))
                                    },
                                    onNavigateToDetail = { pluginId ->
                                        backStack.add(Screen.PluginDetail(pluginId))
                                    },
                                )
                            }

                            entry<Screen.PluginFolder> { key ->
                                PluginFolderPage(
                                    folderId = key.folderId,
                                    onNavigateBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                                    onNavigateToDetail = { pluginId ->
                                        backStack.add(Screen.PluginDetail(pluginId))
                                    },
                                )
                            }

                            entry<Screen.PluginMiniApp> { key ->
                                me.rerere.rikkahub.plugin.ui.PluginMiniAppPage(
                                    pluginId = key.pluginId,
                                    miniAppId = key.miniAppId,
                                    assistantId = key.assistantId,
                                    onNavigateBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                                )
                            }

                            entry<Screen.PluginDetail> { key ->
                                PluginDetailPage(
                                    pluginId = key.pluginId,
                                    onNavigateBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                                )
                            }

                            entry<Screen.WorkspaceFileEditor> { key ->
                                WorkspaceFileEditorPage(
                                    id = key.id,
                                    area = WorkspaceStorageArea.valueOf(key.area),
                                    path = key.path,
                                )
                            }

                            entry<Screen.Workspaces> {
                                WorkspacePage()
                            }

                            entry<Screen.WorkspaceDetail> { key ->
                                WorkspaceDetailPage(key.id)
                            }

                            entry<Screen.WorkspaceTerminal> { key ->
                                WorkspaceTerminalPage(key.id)
                            }

                            entry<Screen.MessageSearch> {
                                SearchPage()
                            }

                            entry<Screen.Stats> {
                                StatsPage()
                            }

                            entry<Screen.Persona> {
                                PersonaPage()
                            }

                            entry<Screen.AuthorsNote> {
                                AuthorsNotePage()
                            }

                            entry<Screen.GroupChatList> {
                                GroupChatListPage()
                            }

                            entry<Screen.GroupChat> { key ->
                                GroupChatPage(groupId = key.id)
                            }

                            entry<Screen.CoupleSpace> {
                                CoupleSpacePage()
                            }

                            entry<Screen.CoupleMoments> {
                                CoupleMomentsPage()
                            }

                            entry<Screen.CoupleDiary> {
                                CoupleDiaryPage()
                            }

                            entry<Screen.CoupleAnniversaries> {
                                CoupleAnniversaryBookPage()
                            }

                            entry<Screen.LifeHub> {
                                LifeHubPage()
                            }

                            entry<Screen.VoiceCall> { key ->
                                VoiceCallPage(
                                    conversationId = Uuid.parse(key.conversationId),
                                    onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                                )
                            }

                            entry<Screen.VideoCall> { key ->
                                VideoCallPage(
                                    conversationId = Uuid.parse(key.conversationId),
                                    onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                                )
                            }

                        }
                    )
                    }
                    }
                    // 同 Window 二级液态玻璃浮层（直连 sheetBackdropHazeState 实现 24dp 背景虚化 + 40dp 面板折射）
                    LiquidGlassSheetOverlayHost(
                        hostState = sheetHostState,
                        backdropHazeState = sheetBackdropHazeState,
                    )
                    AnimatedVisibility(
                        visible = migrationState is MigrationState.Migrating,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val state = migrationState as? MigrationState.Migrating
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = stringResource(R.string.db_migrating),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                if (state != null) {
                                    Text(
                                        text = "v${state.from} → v${state.to}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    Toaster(
                        state = toastState,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    BackupLaunchReminderHost(
                        onNavigateToBackup = { backStack.add(Screen.Backup) },
                    )
                }
                }
            }
        }
    }
}

/**
 * 启动次数触发的备份提醒宿主。
 *
 * 备份提醒已开启且到期时，只在「第 N 次启动」这种整数倍节点上弹一次：第 1 次启动不弹，
 * 第 15、30、45… 次才弹；勾过「不再提醒」后永久关闭。
 * 同一次进程里弹过就不再弹，避免读盘后 launchCount 变化导致重复弹出。
 */
@Composable
private fun BackupLaunchReminderHost(onNavigateToBackup: () -> Unit) {
    val settingsStore = koinInject<SettingsStore>()
    val scope = rememberCoroutineScope()
    val launchCount by settingsStore.launchCountFlow.collectAsStateWithLifecycle(initialValue = 0)
    val disabled by settingsStore.backupLaunchReminderDisabledFlow
        .collectAsStateWithLifecycle(initialValue = true)
    var shown by rememberSaveable { mutableStateOf(false) }

    val settings = LocalSettings.current
    if (shown || settings.init || !settings.backupReminderConfig.shouldShowLaunchReminder(launchCount, disabled)) return

    val rememberChoice: (Boolean) -> Unit = { dontRemindAgain ->
        shown = true
        if (dontRemindAgain) scope.launch { settingsStore.setBackupLaunchReminderDisabled(true) }
    }

    BackupLaunchReminderDialog(
        launchCount = launchCount,
        onDismiss = rememberChoice,
        onBackupNow = { dontRemindAgain ->
            rememberChoice(dontRemindAgain)
            onNavigateToBackup()
        },
    )
}

// 设置页背景图只作用于设置相关路由，避免透到聊天等页面
private fun Screen.isSettingScreen(): Boolean = when (this) {
    Screen.Setting, Screen.Backup,
    Screen.SettingTheme, Screen.SettingDisplayColor,
    Screen.SettingPreferences, Screen.SettingPreferencesTheme,
    Screen.SettingPreferencesNotification, Screen.SettingPreferencesGeneral,
    Screen.SettingPreferencesUI, Screen.SettingPreferencesNetwork,
    Screen.SettingProvider, Screen.SettingModels, Screen.SettingAbout,
    Screen.SettingCrashLog,
    Screen.SettingSearch, Screen.SettingSpeech, Screen.SettingTtsPlayback,
    Screen.SettingMedia, Screen.SettingMcp, Screen.SettingDonate,
    Screen.SettingFiles, Screen.SettingWeb, Screen.SettingTavern,
    Screen.SettingTavernRegex, Screen.SettingHuaDeng, Screen.SettingHuaDengCompat,
    Screen.SettingJev, Screen.SettingSecurity, Screen.SettingBrowser,
    Screen.SettingWeixinBot, Screen.SettingQqBot, Screen.SettingProactiveMessage,
    Screen.SettingPreRequestHook,
    Screen.Persona, Screen.AuthorsNote, Screen.Extensions, Screen.QuickMessages,
    Screen.Prompts, Screen.Skills, Screen.Plugins, Screen.Workspaces,
    Screen.Stats -> true

    is Screen.SettingProviderDetail, is Screen.SettingSearchDetail,
    is Screen.SettingMcpDetail, is Screen.SkillDetail,
    is Screen.PluginFolder, is Screen.PluginDetail,
    is Screen.WorkspaceDetail, is Screen.WorkspaceTerminal,
    is Screen.WorkspaceFileEditor -> true

    else -> false
}

sealed interface Screen : NavKey {
    @Serializable
    data class Chat(
        val id: String,
        val text: String? = null,
        val files: List<String> = emptyList(),
        val nodeId: String? = null,
        val messageId: String? = null,
        val searchRequestId: String? = null,
    ) : Screen

    @Serializable
    data class ShareHandler(val text: String, val streamUri: String? = null) : Screen

    @Serializable
    data object History : Screen

    @Serializable
    data object Favorite : Screen

    @Serializable
    data object Assistant : Screen

    @Serializable
    data class AssistantDetail(val id: String) : Screen

    @Serializable
    data class AssistantBasic(val id: String) : Screen

    @Serializable
    data class AssistantPrompt(val id: String) : Screen

    @Serializable
    data class AssistantMemory(val id: String) : Screen

    /** 记忆库 [memoryId] 里的一个文件，[path] 为 null 时新建 */
    @Serializable
    data class MemoryFile(val memoryId: String, val path: String? = null) : Screen

    @Serializable
    data class AssistantRequest(val id: String) : Screen

    @Serializable
    data class AssistantMcp(val id: String) : Screen

    @Serializable
    data class AssistantLocalTool(val id: String) : Screen

    @Serializable
    data class AssistantInjections(val id: String) : Screen

    @Serializable
    data object Translator : Screen

    /**
     * 首次引导。
     *
     * 它是一个真正的路由页而不是弹层：引导要占满整屏，而且要能排到
     * 数据加载之前——用户连 Key 都还没配，谈什么对话列表。
     */
    @Serializable
    data object Onboarding : Screen

    @Serializable
    data object Setting : Screen

    @Serializable
    data object Backup : Screen

    /** 数据救助：桌面长按图标可直达，出问题时它是唯一还能进的页 */
    @Serializable
    data object DataRescue : Screen

    @Serializable
    data object MediaCreationSessions : Screen

    @Serializable
    data class MediaCreation(val id: String) : Screen

    @Serializable
    data class WebView(val url: String = "", val contentId: String = "") : Screen

    @Serializable
    data object SettingTheme : Screen

    @Serializable
    data object SettingDisplayColor : Screen

    @Serializable
    data object SettingPreferences : Screen

    @Serializable
    data object SettingPreferencesTheme : Screen

    @Serializable
    data object SettingPreferencesNotification : Screen

    @Serializable
    data object SettingPreferencesGeneral : Screen

    @Serializable
    data object SettingPreferencesUI : Screen

    @Serializable
    data object SettingPreferencesNetwork : Screen

    @Serializable
    data object SettingProvider : Screen

    @Serializable
    data class SettingProviderDetail(val providerId: String) : Screen

    @Serializable
    data object SettingModels : Screen

    @Serializable
    data object SettingAbout : Screen

    @Serializable
    data object SettingCrashLog : Screen

    @Serializable
    data object SettingSearch : Screen

    @Serializable
    data class SettingSearchDetail(val serviceId: String) : Screen

    @Serializable
    data object SettingSpeech : Screen

    @Serializable
    data object SettingTtsPlayback : Screen

    @Serializable
    data object SettingMedia : Screen

    @Serializable
    data object SettingMcp : Screen

    @Serializable
    data class SettingMcpDetail(val serverId: String) : Screen

    @Serializable
    data object SettingDonate : Screen

    @Serializable
    data object SettingFiles : Screen

    @Serializable
    data object SettingWeb : Screen

    @Serializable
    data object SettingTavern : Screen

    @Serializable
    data object SettingTavernRegex : Screen

    @Serializable
    data object SettingHuaDeng : Screen

    @Serializable
    data object SettingHuaDengCompat : Screen

    @Serializable
    data object SettingJev : Screen

    @Serializable
    data object SettingSecurity : Screen

    @Serializable
    data object SettingBrowser : Screen

    @Serializable
    data object SettingWeixinBot : Screen

    @Serializable
    data object SettingQqBot : Screen

    @Serializable
    data object SettingProactiveMessage : Screen

    @Serializable
    data object SettingPreRequestHook : Screen

    @Serializable
    data object Debug : Screen

    @Serializable
    data object Log : Screen

    @Serializable
    data object Extensions : Screen

    @Serializable
    data object QuickMessages : Screen

    @Serializable
    data object Prompts : Screen

    @Serializable
    data object Skills : Screen

    @Serializable
    data class SkillDetail(val skillName: String) : Screen

    @Serializable
    data object Plugins : Screen

    @Serializable
    data class PluginFolder(val folderId: String) : Screen

    @Serializable
    data class PluginDetail(val pluginId: String) : Screen

    @Serializable
    data class PluginMiniApp(val pluginId: String, val miniAppId: String, val assistantId: Uuid? = null) : Screen

    @Serializable
    data class WorkspaceFileEditor(val id: String, val area: String, val path: String) : Screen

    @Serializable
    data object Workspaces : Screen

    @Serializable
    data class WorkspaceDetail(val id: String) : Screen

    @Serializable
    data class WorkspaceTerminal(val id: String) : Screen

    @Serializable
    data object MessageSearch : Screen

    @Serializable
    data object Stats : Screen

    @Serializable
    data object Persona : Screen

    @Serializable
    data object AuthorsNote : Screen

    @Serializable
    data class GroupChat(val id: String) : Screen

    @Serializable
    data object GroupChatList : Screen

    @Serializable
    data object CoupleSpace : Screen

    @Serializable
    data object CoupleMoments : Screen

    @Serializable
    data object CoupleDiary : Screen

    @Serializable
    data object CoupleAnniversaries : Screen

    @Serializable
    data object LifeHub : Screen

    @Serializable
    data class VoiceCall(val conversationId: String) : Screen

    @Serializable
    data class VideoCall(val conversationId: String) : Screen
}

private const val METADATA_KEEP_CHAT_ALIVE = "keep_chat_alive"

private enum class OverlayStage {
    Entering,
    Shown,
    PredictiveDragging,
    Restoring,
    Committing,
    Removing,
    Removed,
}

/**
 * 为 [NavBackStack] 的每个栈槽位同步维护单调递增且 Compose 可观察的唯一 `entryId`：
 * - 即使同帧将完全相同的 `data object` 或等值 `data class` 路由 pop 后再 push 到相同深度，
 *   也会获得全新 `entryId`，彻底消除旧 Scene 误判自己仍为栈顶或复用到错误 Controller 的可能。
 */
private class TrackedNavBackStack(
    private val delegate: MutableList<NavKey>,
) : AbstractMutableList<NavKey>() {
    private var nextEntryId: Long = 1L
    private val entryIds = mutableStateListOf<Long>().apply {
        repeat(delegate.size) { add(nextEntryId++) }
    }

    override val size: Int
        get() = delegate.size

    override fun get(index: Int): NavKey = delegate[index]

    override fun add(index: Int, element: NavKey) {
        delegate.add(index, element)
        entryIds.add(index.coerceIn(0, entryIds.size), nextEntryId++)
    }

    override fun removeAt(index: Int): NavKey {
        val removed = delegate.removeAt(index)
        if (index in entryIds.indices) {
            entryIds.removeAt(index)
        }
        return removed
    }

    override fun set(index: Int, element: NavKey): NavKey {
        val prev = delegate.set(index, element)
        if (index in entryIds.indices) {
            entryIds[index] = nextEntryId++
        }
        return prev
    }

    override fun clear() {
        delegate.clear()
        entryIds.clear()
    }

    fun entryIdAt(index: Int): Long? = entryIds.getOrNull(index)
}

private data class OverlayCoverageRecord(
    val depth: Int,
    val controller: OverlaySceneController,
)

/**
 * 与唯一入栈条目 [entryId] 绑定的 OverlayScene 动画与返回状态控制器：
 * - 单一归一化进度 [progress]（`1f` 完整显示，`0f` 完全退出），PredictiveBackHandler 与 Nav3 `onRemove()` 共享；
 * - 明确 7 态状态机 [stage] + 手势代次 [gestureGeneration] + 退出代次 [removalGeneration] + 防重入标记 [backCommitted]；
 * - [disposed] 为非 Snapshot 字段，供 `calculateScene()` 零订阅判定复用与否，避免订阅高频阶段变化。
 */
private class OverlaySceneController(
    val entryId: Long,
    initialProgress: Float,
) {
    val progress: Animatable<Float, AnimationVector1D> = Animatable(initialProgress)
    var stage by mutableStateOf(
        if (initialProgress >= 0.999f) OverlayStage.Shown else OverlayStage.Entering,
    )
    var enterVersion by mutableIntStateOf(0)
    var gestureGeneration: Int = 0
    var removalGeneration: Int = 0
    var disposed: Boolean = false
    var backCommitted by mutableStateOf(false)
}

/**
 * Navigation 3 自定义 OverlayScene 策略：
 * 当返回栈底层存在 [Screen.Chat] 且栈顶为设置/历史等二级页面时，将其作为全屏 [OverlayScene] 叠加在上方，
 * 让底层 [Screen.Chat] 始终留在组合树中不被 dispose——退回主界面时 0 冷重建、0 Markdown 重解析、0 列表重排版，
 * 根治退回主界面时的首帧尖峰卡顿。
 */
private class KeepChatOverlaySceneStrategy(
    private val backStack: TrackedNavBackStack,
    private val isSettingEntry: (List<NavEntry<NavKey>>) -> Boolean,
    private val isOpaqueMediaEntry: (List<NavEntry<NavKey>>) -> Boolean,
    private val settingBackdropPathProvider: () -> String,
    private val isGlassModeProvider: () -> Boolean,
    private val amoledDarkModeProvider: () -> Boolean,
    private val baseBackgroundProvider: () -> Color,
    private val fullyCoveringOverlayDepths: SnapshotStateMap<Any, OverlayCoverageRecord>,
) : SceneStrategy<NavKey> {
    private val controllers = mutableMapOf<Long, OverlaySceneController>()

    override fun SceneStrategyScope<NavKey>.calculateScene(
        entries: List<NavEntry<NavKey>>,
    ): Scene<NavKey>? {
        if (entries.size < 2) return null
        val top = entries.last()
        if (top.metadata[METADATA_KEEP_CHAT_ALIVE] == true) return null
        val hasChatBelow = entries.dropLast(1).any { it.metadata[METADATA_KEEP_CHAT_ALIVE] == true }
        if (!hasChatBelow) return null

        val key = top.contentKey
        val stackDepth = entries.size
        val entryId = backStack.entryIdAt(stackDepth - 1) ?: return null
        val initialProgress = if (stackDepth < backStack.size) 1f else 0f
        val existing = controllers[entryId]
        val controller = if (existing != null && !existing.disposed && existing.entryId == entryId) {
            existing
        } else {
            OverlaySceneController(entryId = entryId, initialProgress = initialProgress).also {
                controllers[entryId] = it
            }
        }
        val isSetting = isSettingEntry(entries)
        val isOpaqueMedia = isOpaqueMediaEntry(entries)
        return FullScreenOverlayScene(
            key = key,
            entryId = entryId,
            stackDepth = stackDepth,
            isCurrentTopProvider = {
                backStack.size == stackDepth && backStack.entryIdAt(stackDepth - 1) == entryId
            },
            containsCurrentEntryProvider = {
                backStack.entryIdAt(stackDepth - 1) == entryId
            },
            entry = top,
            previousEntries = entries.dropLast(1),
            overlaidEntries = entries.dropLast(1),
            onBack = onBack,
            isSetting = isSetting,
            isOpaqueMedia = isOpaqueMedia,
            controller = controller,
            settingBackdropPathProvider = settingBackdropPathProvider,
            isGlassModeProvider = isGlassModeProvider,
            amoledDarkModeProvider = amoledDarkModeProvider,
            baseBackgroundProvider = baseBackgroundProvider,
            fullyCoveringOverlayDepths = fullyCoveringOverlayDepths,
            onAnimationCleaned = {
                controller.disposed = true
                if (controllers[entryId] === controller) {
                    controllers.remove(entryId)
                }
            },
        )
    }
}

private class FullScreenOverlayScene(
    override val key: Any,
    private val entryId: Long,
    private val stackDepth: Int,
    private val isCurrentTopProvider: () -> Boolean,
    private val containsCurrentEntryProvider: () -> Boolean,
    val entry: NavEntry<NavKey>,
    override val previousEntries: List<NavEntry<NavKey>>,
    override val overlaidEntries: List<NavEntry<NavKey>>,
    private val onBack: () -> Unit,
    private val isSetting: Boolean,
    private val isOpaqueMedia: Boolean,
    private val controller: OverlaySceneController,
    private val settingBackdropPathProvider: () -> String,
    private val isGlassModeProvider: () -> Boolean,
    private val amoledDarkModeProvider: () -> Boolean,
    private val baseBackgroundProvider: () -> Color,
    private val fullyCoveringOverlayDepths: SnapshotStateMap<Any, OverlayCoverageRecord>,
    private val onAnimationCleaned: () -> Unit,
) : OverlayScene<NavKey> {
    override val entries: List<NavEntry<NavKey>> = listOf(entry)

    private fun clearOwnedCoverage() {
        val current = fullyCoveringOverlayDepths[key]
        if (current != null && current.depth == stackDepth && current.controller === controller) {
            fullyCoveringOverlayDepths.remove(key)
        }
    }

    private fun registerOwnedCoverage() {
        fullyCoveringOverlayDepths[key] = OverlayCoverageRecord(
            depth = stackDepth,
            controller = controller,
        )
    }

    override suspend fun onRemove() {
        // 单一退出所有者：立刻递增退出代次并使所有现存手势失效，切回预渲染轻量态并解除本层遮盖标记
        val removalGen = ++controller.removalGeneration
        controller.gestureGeneration++
        controller.stage = OverlayStage.Removing
        controller.backCommitted = true
        clearOwnedCoverage()
        try {
            val remaining = controller.progress.value.coerceIn(0f, 1f)
            if (remaining > 0.01f) {
                val durationMs = (220f * remaining).roundToInt().coerceIn(70, 220)
                controller.progress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
                )
            } else {
                controller.progress.snapTo(0f)
            }
            if (controller.removalGeneration == removalGen) {
                controller.stage = OverlayStage.Removed
                onAnimationCleaned()
            }
        } catch (e: CancellationException) {
            // 退场途中用户再次打开同一路由时 Nav3 会取消 onRemove 协程：
            // 校验退出代次与阶段后再重置提交标记并递增 enterVersion，触发入场动画重新回到 1f
            if (controller.removalGeneration == removalGen && controller.stage == OverlayStage.Removing) {
                controller.backCommitted = false
                controller.stage = OverlayStage.Entering
                controller.enterVersion++
            }
            throw e
        }
    }

    override val content: @Composable () -> Unit = {
        val settingBackdropPath = settingBackdropPathProvider()
        val isGlassMode = isGlassModeProvider()
        val amoledDarkMode = amoledDarkModeProvider()
        val baseBackground = baseBackgroundProvider()
        val overlayHazeState = rememberHazeState()
        val showBackdropImage = isSetting && settingBackdropPath.isNotBlank()
        val showAmbient = isGlassMode && !amoledDarkMode && !showBackdropImage && !isOpaqueMedia
        val hasOverlayBackdrop = showBackdropImage || showAmbient

        val coveredByUpper = remember(key, stackDepth) {
            derivedStateOf {
                fullyCoveringOverlayDepths.values.any { it.depth > stackDepth }
            }
        }

        // 使用 movableContentOf 保持页面状态，切换/清除设置壁纸时绝不重建页面（保留滚动位置/Tab/公告态）
        val latestEntry by rememberUpdatedState(entry)
        val latestOnBack by rememberUpdatedState(onBack)
        val latestIsCurrentTopProvider by rememberUpdatedState(isCurrentTopProvider)
        val latestContainsCurrentEntryProvider by rememberUpdatedState(containsCurrentEntryProvider)
        val movableContent = remember(key) {
            movableContentOf {
                latestEntry.Content()
            }
        }

        val sceneScope = rememberCoroutineScope()
        val isActiveInTree = remember(controller) { mutableStateOf(true) }
        val restoreJobHolder = remember(controller) { arrayOfNulls<Job>(1) }

        fun scheduleRestoreForDrag(activeGen: Int) {
            if (!isActiveInTree.value ||
                controller.backCommitted ||
                controller.gestureGeneration != activeGen ||
                controller.stage != OverlayStage.PredictiveDragging ||
                !latestContainsCurrentEntryProvider()
            ) {
                return
            }
            val currentlyTop = latestIsCurrentTopProvider()
            controller.stage = OverlayStage.Restoring
            restoreJobHolder[0]?.cancel()
            restoreJobHolder[0] = sceneScope.launch {
                try {
                    if (currentlyTop) {
                        controller.progress.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = 550f,
                                visibilityThreshold = 0.001f,
                            ),
                        )
                    } else {
                        controller.progress.snapTo(1f)
                    }
                    if (isActiveInTree.value &&
                        controller.gestureGeneration == activeGen &&
                        controller.stage == OverlayStage.Restoring &&
                        !controller.backCommitted &&
                        latestContainsCurrentEntryProvider()
                    ) {
                        if (controller.progress.value != 1f) {
                            controller.progress.snapTo(1f)
                        }
                        controller.stage = OverlayStage.Shown
                        registerOwnedCoverage()
                    }
                } catch (e: CancellationException) {
                    throw e
                }
            }
        }

        val stage = controller.stage
        val isCurrentTop = isCurrentTopProvider()
        val isCurrentEntryPresent = containsCurrentEntryProvider()
        val isTerminalOrCommitting =
            stage == OverlayStage.Committing ||
                stage == OverlayStage.Removing ||
                stage == OverlayStage.Removed
        // 深度 + 唯一栈条目 entryId 联合判定栈顶，防止同深度替换（含同 data object）时旧 Scene 误弹新栈顶
        val isTopOfStack = !isTerminalOrCommitting && !controller.backCommitted && isCurrentTop

        // Android 17 真·跟手预测性返回：
        // - 入口只记录 startGen 不夺权，推迟接管至首个有效进度或无进度正常提交，避免新手势无进度取消打断上一轮回弹，
        //   同时阻止未接管的过期旧 Flow 重新夺权；
        // - 拖动写入、取消恢复与提交全程受 gestureGeneration + entryId 双重隔离；
        // - 已接管手势取消或无法提交（含瞬时 push+pop 失顶）时主动归位，绝不遗留半拖动态；
        // - 确认提交进入 Committing 并在 finally 中兜底恢复 onBack() 未弹栈/异常，消除永久锁死。
        PredictiveBackHandler(enabled = isTopOfStack) { events ->
            val startGen = controller.gestureGeneration
            var myGen: Int? = null
            var dragStartProgress = 1f

            fun takeOwnership(): Int {
                myGen?.let { return it }
                val generation = ++controller.gestureGeneration
                myGen = generation
                restoreJobHolder[0]?.cancel()
                restoreJobHolder[0] = null
                return generation
            }

            try {
                events.collect { backEvent ->
                    val raw = backEvent.progress
                    if (!raw.isFinite()) return@collect

                    if (myGen == null) {
                        if (controller.gestureGeneration != startGen ||
                            !isActiveInTree.value ||
                            controller.backCommitted ||
                            controller.stage == OverlayStage.Committing ||
                            controller.stage == OverlayStage.Removing ||
                            controller.stage == OverlayStage.Removed ||
                            !latestIsCurrentTopProvider()
                        ) {
                            return@collect
                        }
                        takeOwnership()
                        dragStartProgress = controller.progress.value.coerceIn(0f, 1f)
                        controller.stage = OverlayStage.PredictiveDragging
                        clearOwnedCoverage()
                    }

                    val activeGen = myGen ?: return@collect
                    if (!isActiveInTree.value ||
                        controller.gestureGeneration != activeGen ||
                        controller.backCommitted ||
                        controller.stage != OverlayStage.PredictiveDragging ||
                        !latestIsCurrentTopProvider()
                    ) {
                        return@collect
                    }

                    val target = (dragStartProgress * (1f - raw.coerceIn(0f, 1f))).coerceIn(0f, 1f)
                    controller.progress.snapTo(target)
                }
            } catch (ce: CancellationException) {
                val activeGen = myGen
                if (activeGen != null) {
                    // 无论此刻是仍为栈顶（正常取消回弹）还是刚遭遇瞬时失顶（push+pop），只要条目仍在栈中均主动归位
                    scheduleRestoreForDrag(activeGen)
                }
                throw ce
            }

            // 手势松手确认或三键/实体返回（空 Flow 直接完成）：
            // 若未接管的旧 Flow 过期直接退出；若已接管但当前已非栈顶（外部 push 后 Flow 正常结束），主动归位防卡在半路
            if (myGen == null && controller.gestureGeneration != startGen) {
                return@PredictiveBackHandler
            }
            if (!isActiveInTree.value ||
                controller.backCommitted ||
                controller.stage == OverlayStage.Committing ||
                controller.stage == OverlayStage.Removing ||
                controller.stage == OverlayStage.Removed ||
                !latestIsCurrentTopProvider()
            ) {
                myGen?.let { scheduleRestoreForDrag(it) }
                return@PredictiveBackHandler
            }

            val commitGen = myGen ?: takeOwnership()
            if (controller.gestureGeneration != commitGen ||
                controller.backCommitted ||
                !latestIsCurrentTopProvider()
            ) {
                myGen?.let { scheduleRestoreForDrag(it) }
                return@PredictiveBackHandler
            }

            controller.backCommitted = true
            controller.stage = OverlayStage.Committing
            clearOwnedCoverage()
            try {
                latestOnBack()
            } finally {
                // 若同步 onBack() 未能实际移除当前路由或抛出异常，立即恢复状态防永久锁死（绝不吞异常）
                if (isActiveInTree.value &&
                    controller.gestureGeneration == commitGen &&
                    controller.stage == OverlayStage.Committing &&
                    latestContainsCurrentEntryProvider()
                ) {
                    controller.backCommitted = false
                    controller.stage = OverlayStage.Entering
                    controller.enterVersion++
                }
            }
        }

        // 持续失顶补充兜底：拖动中或弹簧回弹中途被新页面持续覆盖时，立即取消回弹并 snapTo(1f) 恢复 Shown 与遮盖登记
        LaunchedEffect(controller, isCurrentTop, isCurrentEntryPresent) {
            if (!isCurrentTop &&
                isCurrentEntryPresent &&
                !controller.backCommitted &&
                (controller.stage == OverlayStage.PredictiveDragging || controller.stage == OverlayStage.Restoring)
            ) {
                val gen = ++controller.gestureGeneration
                restoreJobHolder[0]?.cancel()
                restoreJobHolder[0] = null
                controller.progress.snapTo(1f)
                if (isActiveInTree.value &&
                    controller.gestureGeneration == gen &&
                    !controller.backCommitted &&
                    latestContainsCurrentEntryProvider() &&
                    (controller.stage == OverlayStage.PredictiveDragging || controller.stage == OverlayStage.Restoring)
                ) {
                    controller.stage = OverlayStage.Shown
                    registerOwnedCoverage()
                }
            }
        }

        LaunchedEffect(controller, controller.enterVersion, stackDepth) {
            val currentStage = controller.stage
            if (currentStage == OverlayStage.Committing ||
                currentStage == OverlayStage.Removing ||
                currentStage == OverlayStage.Removed ||
                currentStage == OverlayStage.PredictiveDragging ||
                currentStage == OverlayStage.Restoring ||
                controller.backCommitted
            ) {
                return@LaunchedEffect
            }
            if (controller.progress.value < 0.999f) {
                controller.stage = OverlayStage.Entering
                clearOwnedCoverage()
                controller.progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                )
            } else if (controller.progress.value != 1f) {
                controller.progress.snapTo(1f)
            }
            if (isActiveInTree.value &&
                !controller.backCommitted &&
                latestContainsCurrentEntryProvider() &&
                (controller.stage == OverlayStage.Entering || controller.stage == OverlayStage.Shown) &&
                controller.progress.value == 1f
            ) {
                controller.stage = OverlayStage.Shown
                registerOwnedCoverage()
            }
        }

        DisposableEffect(controller, stackDepth) {
            onDispose {
                clearOwnedCoverage()
            }
        }

        DisposableEffect(controller) {
            isActiveInTree.value = true
            onDispose {
                isActiveInTree.value = false
                restoreJobHolder[0]?.cancel()
                restoreJobHolder[0] = null
                if (controller.stage != OverlayStage.Removing) {
                    onAnimationCleaned()
                }
            }
        }

        val covered = coveredByUpper.value
        // Keep the source mounted for the whole transition. Only the permission/dialog host waits for Shown.
        val overlaySource = overlayHazeState.takeIf { hasOverlayBackdrop }
        CompositionLocalProvider(
            LocalSceneCovered provides coveredByUpper,
            LocalSceneTopActive provides isTopOfStack,
            LocalSceneShown provides (stage == OverlayStage.Shown && !covered && !controller.backCommitted),
            // AMOLED + 玻璃无壁纸时 hasOverlayBackdrop == false，提供 null 避免采样未绑定 hazeSource 的空源变蓝灰；
            // 同时以 overlayHazeState（纯壁纸/极光背景源，不含 WebView）提供 LocalBackdropOnlyHazeState，
            // 防止底层常驻 ChatPage 含 HTML 前端卡/Mermaid 时全局 WebViewPresence.active 误伤设置页实时玻璃折射！
            LocalHazeState provides overlaySource,
            LocalBackdropOnlyHazeState provides overlaySource,
            LocalSettingsBackdropActive provides hasOverlayBackdrop,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 严格按返回栈深度排布 Z-Order，防止 Nav3 倒序遍历 overlayScenes 时下层盖住上层子页
                    .zIndex(stackDepth.toFloat())
                    // 被上层页面完全覆盖时移出视口外并清空语义，100% 杜绝隐形层拦截触摸或干扰无障碍树
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val offscreenX = if (constraints.hasBoundedWidth) {
                            constraints.maxWidth * 2
                        } else {
                            placeable.width * 2
                        }
                        layout(placeable.width, placeable.height) {
                            if (covered) {
                                placeable.place(offscreenX, 0)
                            } else {
                                placeable.place(0, 0)
                            }
                        }
                    }
                    .then(if (covered) Modifier.clearAndSetSemantics {} else Modifier)
                    .graphicsLayer {
                        val p = controller.progress.value.coerceIn(0f, 1f)
                        translationX = size.width * 0.28f * (1f - p)
                        alpha = if (covered) 0f else (p * 1.45f).coerceIn(0f, 1f)
                    }
                    .background(baseBackground)
                    // 根层挂载不抢子控件的指针拦截器，确保空白区域点击/滑动绝不穿透到底层场景
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent()
                            }
                        }
                    },
            ) {
                if (showBackdropImage || (isSetting && showAmbient)) {
                    PreBlurredBackdropHost(
                        imagePath = settingBackdropPath,
                        overlayColor = baseBackground.copy(alpha = if (isGlassMode) 0.52f else 0.85f),
                        liveHazeState = overlaySource,
                        modifier = Modifier.fillMaxSize(),
                    ) { _ ->
                        movableContent()
                    }
                } else {
                    if (showAmbient) {
                        LiquidGlassAmbientBackdrop(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (overlaySource != null) Modifier.hazeSource(overlaySource) else Modifier),
                            subtle = !isSetting,
                        )
                    }
                    movableContent()
                }
            }
        }
    }

    override fun equals(other: Any?): Boolean =
        other is FullScreenOverlayScene &&
            key == other.key &&
            entryId == other.entryId &&
            stackDepth == other.stackDepth &&
            entries == other.entries &&
            overlaidEntries == other.overlaidEntries &&
            controller === other.controller

    override fun hashCode(): Int =
        31 * (31 * (31 * key.hashCode() + entryId.hashCode()) + stackDepth) + entries.hashCode()
}

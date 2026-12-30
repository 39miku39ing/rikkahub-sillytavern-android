package me.rerere.rikkahub.di

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.http.HttpHeaders
import io.pebbletemplates.pebble.PebbleEngine
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import me.rerere.ai.provider.ProviderManager
import me.rerere.common.http.AcceptLanguageBuilder
import me.rerere.mediagen.provider.MediaGenerationManager
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.BuildConfig
import me.rerere.rikkahub.data.ai.AIRequestInterceptor
import me.rerere.rikkahub.data.ai.ConversationMetaGenerator
import me.rerere.rikkahub.data.ai.GenerationLoop
import me.rerere.rikkahub.data.ai.MemoryConsolidationScheduler
import me.rerere.rikkahub.data.ai.MemoryConsolidator
import me.rerere.rikkahub.data.ai.RequestLoggingInterceptor
import me.rerere.rikkahub.data.ai.TranslationHandler
import me.rerere.rikkahub.data.ai.UsageRecorder
import me.rerere.rikkahub.data.ai.account.ProviderAccountManager
import me.rerere.rikkahub.data.ai.mcp.McpManager
import me.rerere.rikkahub.data.ai.transformers.AssistantTemplateLoader
import me.rerere.rikkahub.data.ai.transformers.TemplateTransformer
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.remote.RemoteFileStore
import me.rerere.rikkahub.data.remote.RikkaHubAPI
import me.rerere.rikkahub.data.remote.SettingsProxyAuthenticator
import me.rerere.rikkahub.data.remote.SettingsProxySelector
import me.rerere.rikkahub.data.remote.SettingsSocks5Authenticator
import me.rerere.rikkahub.data.remote.SponsorAPI
import me.rerere.rikkahub.data.sync.BackupManager
import me.rerere.rikkahub.data.sync.S3Sync
import me.rerere.rikkahub.data.files.FileFolders
import me.rerere.rikkahub.data.sync.webdav.WebDavSync
import me.rerere.rikkahub.service.memoryDreamKeepAlive
import me.rerere.search.SearchService
import me.rerere.workspace.ProotShellRunner
import me.rerere.workspace.WorkspaceBindMount
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.logging.HttpLoggingInterceptor
import org.koin.dsl.module
import org.koin.dsl.onClose
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import me.rerere.rikkahub.ui.hooks.readBooleanPreference

// 强制 HTTP/1.1 开关：OkHttpClient 启动时构建，协议只能此刻决定，改完要重启
const val FORCE_HTTP1_PREFERENCE = "network_force_http1"

private class SharedTransport(val client: OkHttpClient, val monitor: DefaultNetworkMonitor)

val dataSourceModule = module {
    single {
        SettingsStore(context = get(), scope = get())
    }

    single { AppDatabaseFactory.create(get()) }

    single {
        AssistantTemplateLoader(settingsStore = get())
    }

    single {
        val engine = PebbleEngine.Builder()
            .loader(get<AssistantTemplateLoader>())
            .defaultLocale(Locale.getDefault())
            .autoEscaping(false)
            .build()
        // 消息模板按助手 ID 缓存，内容取自设置，设置变了就让已编译的模板失效
        val settingsStore = get<SettingsStore>()
        get<AppScope>().launch {
            settingsStore.settingsFlow.collect { engine.templateCache.invalidateAll() }
        }
        engine
    }

    single { TemplateTransformer(engine = get(), settingsStore = get()) }

    single {
        get<AppDatabase>().conversationDao()
    }

    single {
        get<AppDatabase>().memoryDao()
    }

    single {
        get<AppDatabase>().memoryConsolidationDao()
    }

    single {
        get<AppDatabase>().genMediaDao()
    }

    single {
        get<AppDatabase>().messageNodeDao()
    }

    single {
        get<AppDatabase>().managedFileDao()
    }

    single {
        get<AppDatabase>().favoriteDao()
    }

    single {
        get<AppDatabase>().workspaceDao()
    }

    single {
        get<AppDatabase>().folderDao()
    }

    single {
        get<AppDatabase>().coupleDao()
    }

    single {
        get<AppDatabase>().mediaCreationDao()
    }

    single {
        get<AppDatabase>().translationHistoryDao()
    }

    single {
        val ctx: android.content.Context = get()
        me.rerere.workspace.WorkspaceManager(
            baseDir = java.io.File(ctx.filesDir, "workspaces"),
            shellRunner = ProotShellRunner(
                nativeLibraryDir = java.io.File(ctx.applicationInfo.nativeLibraryDir),
            ),
            bindMounts = listOf(
                WorkspaceBindMount(
                    source = java.io.File(ctx.filesDir, FileFolders.SKILLS).apply { mkdirs() },
                    target = "/skills",
                ),
                WorkspaceBindMount(
                    source = java.io.File(ctx.filesDir, FileFolders.TOOL_OUTPUTS).apply { mkdirs() },
                    target = "/tool_outputs",
                ),
                WorkspaceBindMount(
                    source = java.io.File(ctx.filesDir, FileFolders.UPLOAD).apply { mkdirs() },
                    target = "/upload",
                ),
            ),
        )
    }

    single {
        me.rerere.workspace.RootfsInstaller(
            manager = get(),
        )
    }

    single {
        me.rerere.rikkahub.data.repository.WorkspaceRepository(
            dao = get(),
            manager = get(),
            rootfsInstaller = get(),
            settingsStore = get(),
        )
    }

    single {
        me.rerere.rikkahub.data.repository.FolderRepository(get(), get())
    }

    single {
        get<AppDatabase>().usageRecordDao()
    }

    single {
        UsageRecorder(dao = get(), scope = get<AppScope>())
    }

    single {
        MessageFtsManager(get())
    }

    single { McpManager(settingsStore = get(), appScope = get(), filesManager = get()) }

    single {
        me.rerere.rikkahub.data.ai.jev.JevClient(
            httpClient = get(),
            settingsStore = get(),
        )
    }

    single {
        me.rerere.rikkahub.data.memory.CrossWindowMemoryStore(get())
    }

    single {
        me.rerere.rikkahub.data.ai.transformers.CrossWindowMemoryTransformer(
            store = get(),
        )
    }

    single {
        GenerationLoop(
            context = get(),
            providerManager = get(),
            json = get(),
            memoryRepo = get(),
            conversationRepo = get(),
            pluginToolProvider = get(),
            usageRecorder = get(),
        )
    }

    single {
        MemoryConsolidator(
            providerManager = get(),
            usageRecorder = get(),
            memoryRepository = get(),
            conversationRepo = get(),
            database = get(),
            settingsStore = get(),
            privateStorage = get<Context>().noBackupFilesDir,
        )
    }

    single {
        MemoryConsolidationScheduler(
            scope = get<AppScope>(),
            worker = get<MemoryConsolidator>(),
            keepAlive = memoryDreamKeepAlive(get<Context>()),
            isAppVisible = { ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) },
        )
    }

    single {
        TranslationHandler(providerManager = get(), usageRecorder = get())
    }

    single {
        ConversationMetaGenerator(context = get(), providerManager = get(), usageRecorder = get())
    }

    // 只共享路由和连接池，备份请求不应经过 AI 的日志、请求头和正文拦截器。
    single {
        val settingsStore: SettingsStore = get()
        val pool = ConnectionPool()
        java.net.Authenticator.setDefault(SettingsSocks5Authenticator(settingsStore))
        fun proxySetting() = settingsStore.settingsFlow.value.networkSetting.run {
            Triple(proxyUrl, proxyUsername, proxyPassword)
        }
        val appliedProxySetting = AtomicReference(proxySetting())
        val client = OkHttpClient.Builder()
            .connectionPool(pool)
            .proxySelector(SettingsProxySelector(settingsStore))
            .proxyAuthenticator(SettingsProxyAuthenticator(settingsStore))
            .addInterceptor { chain ->
                val current = proxySetting()
                if (appliedProxySetting.getAndSet(current) != current) pool.evictAll()
                chain.proceed(chain.request())
            }
            .build()
        SharedTransport(client, monitorDefaultNetwork(get<Context>(), pool::evictAll))
    } onClose { transport ->
        transport?.monitor?.close()
        transport?.client?.connectionPool?.evictAll()
    }

    single<OkHttpClient> {
        val settingsStore: SettingsStore = get()
        val acceptLang = AcceptLanguageBuilder.fromAndroid(get()).build()
        val client = get<SharedTransport>().client.newBuilder()
            .dispatcher(Dispatcher())
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.MINUTES)
            .writeTimeout(120, TimeUnit.SECONDS)
            .pingInterval(30, TimeUnit.SECONDS) // HTTP/2 PING 保活长连接事件流（移植自 Rikkahub-Revised）
            .followSslRedirects(true)
            .followRedirects(true)
            .retryOnConnectionFailure(true)
            .apply {
                if (get<Context>().readBooleanPreference(FORCE_HTTP1_PREFERENCE, false)) {
                    protocols(listOf(Protocol.HTTP_1_1))
                }
            }
            .addInterceptor { chain ->
                val originalRequest = chain.request()
                val requestBuilder = originalRequest.newBuilder()
                    .addHeader(HttpHeaders.AcceptLanguage, acceptLang)

                if (originalRequest.header(HttpHeaders.UserAgent) == null) {
                    val userAgent = settingsStore.settingsFlow.value.networkSetting.userAgent
                        .trim()
                        .ifEmpty { "RikkaHub-Android/${BuildConfig.VERSION_NAME}" }
                    requestBuilder.addHeader(HttpHeaders.UserAgent, userAgent)
                }

                // SSE 事件流：禁用缓存与压缩，避免代理缓冲破坏流式输出（移植自 Rikkahub-Revised）
                if (originalRequest.header(HttpHeaders.Accept)
                        ?.contains("text/event-stream", ignoreCase = true) == true
                ) {
                    requestBuilder
                        .header(HttpHeaders.CacheControl, "no-cache")
                        .header(HttpHeaders.AcceptEncoding, "identity")
                }

                chain.proceed(requestBuilder.build())
            }
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                val contentTypeHeader = request.header("Content-Type")
                if (
                    contentTypeHeader != null &&
                    contentTypeHeader.contains(";") &&
                    contentTypeHeader.substringBefore(";").trim().equals("application/json", ignoreCase = true)
                ) {
                    chain.proceed(
                        request.newBuilder()
                            .header("Content-Type", contentTypeHeader.substringBefore(";").trim())
                            .build()
                    )
                } else {
                    chain.proceed(request)
                }
            }
            .addNetworkInterceptor(RequestLoggingInterceptor())
            .addInterceptor(AIRequestInterceptor())
            .apply {
                if (me.rerere.rikkahub.BuildConfig.DEBUG) {
                    addInterceptor(HttpLoggingInterceptor().apply {
                        redactHeader("Authorization")
                        redactHeader("Proxy-Authorization")
                        redactHeader("x-api-key")
                        redactHeader("api-key")
                        redactHeader("x-goog-api-key")
                        redactHeader("Cookie")
                        redactHeader("Set-Cookie")
                        level = HttpLoggingInterceptor.Level.HEADERS
                    })
                }
            }
            .build()
        client.also { SearchService.init(it, get()) }
    }

    single {
        SponsorAPI.create(get())
    }

    single {
        ProviderAccountManager(
            settingsStore = get(),
            appScope = get(),
            client = get(),
        )
    }

    single {
        ProviderManager(client = get(), context = get(), accountCredentials = get<ProviderAccountManager>())
    }

    single { BackupManager(context = get(), database = get(), settingsStore = get(), json = get()) }

    single {
        WebDavSync(
            backupManager = get(),
            context = get(),
            httpClient = get()
        )
    }

    single<HttpClient> {
        val transport = get<SharedTransport>()
        HttpClient(OkHttp) {
            engine {
                preconfigured = transport.client
                config {
                    dispatcher(Dispatcher())
                    connectTimeout(20, TimeUnit.SECONDS)
                    readTimeout(10, TimeUnit.MINUTES)
                    writeTimeout(120, TimeUnit.SECONDS)
                    followSslRedirects(true)
                    followRedirects(true)
                    retryOnConnectionFailure(true)
                }
            }
        }
    } onClose { it?.close() }

    single {
        S3Sync(
            backupManager = get(),
            context = get(),
            httpClient = get()
        )
    }

    single {
        RemoteFileStore(
            settingsStore = get(),
            httpClient = get(),
            scope = get<AppScope>()
        )
    }

    single {
        MediaGenerationManager(client = get())
    }

    single<Retrofit> {
        Retrofit.Builder()
            .client(get<SharedTransport>().client)
            .baseUrl("https://api.rikka-ai.com")
            .addConverterFactory(get<Json>().asConverterFactory("application/json; charset=UTF8".toMediaType()))
            .build()
    }

    single<RikkaHubAPI> {
        get<Retrofit>().create(RikkaHubAPI::class.java)
    }
}

package me.rerere.rikkahub.data.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.canResumeToolExecution
import me.rerere.rikkahub.CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID
import me.rerere.rikkahub.RouteActivity
import me.rerere.rikkahub.data.ai.GenerationChunk
import me.rerere.rikkahub.data.datastore.ProactiveMessageSetting
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.service.ChatService
import me.rerere.rikkahub.utils.sendNotification
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 定时生成时只缓存本轮回复，模型返回后按原始会话快照尝试追加。 */
class ProactiveMessageRunner(
    /**
     * 只依赖 Context，不依赖 Service。
     *
     * 原来这是个 Service，靠 startForegroundService 从后台拉起。但
     * targetSdk 31+ 禁止后台启动前台服务，闹钟/WorkManager 触发时
     * 系统会抛 ForegroundServiceStartNotAllowedException，而调用方
     * 的 catch(Exception) 把它吞了——表现就是「定时到了但毫无反应」。
     *
     * 生成逻辑本身只用到 Context 能力（读配置、起协程、发通知），
     * 根本不需要前台服务，所以改成普通类由 WorkManager 直接驱动。
     */
    private val appContext: Context,
    private val immediate: Boolean = false,
) : KoinComponent {
    private val settingsStore: SettingsStore by inject()
    private val conversationRepository: ConversationRepository by inject()

    // 惰性解析：ChatService 构造时会注册 ProcessLifecycleOwner 观察者，
    // 首次解析必须在主线程完成（本服务由闹钟/WorkManager 在后台线程拉起，直接注入会崩溃）。
    // 这里统一在主线程取一次并缓存，之后所有访问复用同一实例。
    @Volatile
    private var lazyChatService: ChatService? = null

    private val chatService: ChatService
        get() = lazyChatService ?: synchronized(this) {
            lazyChatService ?: resolveChatServiceOnMain().also { lazyChatService = it }
        }

    /**
     * 在主线程同步解析 ChatService。
     *
     * 用 CountDownLatch + Handler 而非 runBlocking(Dispatchers.Main)：后者会占用主线程调度器，
     * 若调用方已持有主线程相关锁会造成死锁；Latch 方式只阻塞当前后台线程，投递后立即返回。
     */
    private fun resolveChatServiceOnMain(): ChatService {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return getKoin().get()
        }
        var result: ChatService? = null
        var error: Throwable? = null
        val latch = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            try {
                result = getKoin().get()
            } catch (t: Throwable) {
                error = t
            } finally {
                latch.countDown()
            }
        }
        // 超时兜底：主线程若长时间不可用，不无限期卡住前台服务
        if (!latch.await(10, TimeUnit.SECONDS)) {
            throw IllegalStateException("Timed out resolving ChatService on main thread")
        }
        error?.let { throw it }
        return result ?: throw IllegalStateException("ChatService resolution returned null")
    }

    private val proactiveMessageService = ProactiveMessageService()

    companion object {
        private const val TAG = "ProactiveMessageTrigger"
        private const val NOTIFICATION_ID = 20001
        private const val PROACTIVE_NOTIFICATION_ID = 20002
        private const val MAX_TOOL_STEPS = 5 // 主动消息最大工具调用步数

        // 进程内互斥锁：防止 AlarmManager 与 WorkManager 并发重叠跑出两次主动消息生成。
        private val runMutex = kotlinx.coroutines.sync.Mutex()
    }

    /**
     * 跑一次主动消息生成。
     *
     * 由 WorkManager 直接调用（见 ProactiveMessageWorker），不经过前台服务，
     * 因此不受「后台启动前台服务」限制。挂起直到全部完成，调用方据此
     * 决定 Result.success/retry。
     *
     * 返回是否真正跑到了生成阶段（false 表示被跳过：未启用、无对话、
     * 有并发生成、无模型等）。跳过也要算成功——不是错误。
     */
    suspend fun run(): Boolean {
        if (!runMutex.tryLock()) {
            Log.d(TAG, "Proactive run already in progress, skipping overlapping trigger")
            return false
        }
        try {
            return runLocked()
        } finally {
            runMutex.unlock()
        }
    }

    private suspend fun runLocked(): Boolean {
        // 在互斥区内重读截止时间。过时的任务直接结束，不进入 finally 重置下一轮。
        val deadline = ProactiveMessageService.getNextTriggerTime(appContext)
        if (!immediate && !ProactiveMessageDeadline.isDue(deadline, System.currentTimeMillis())) return false

        var conversationId: Uuid? = null
        var loadedConversation: Conversation? = null
        val replies = linkedMapOf<Uuid, UIMessage>()

        try {
                val settings = settingsStore.awaitLoaded()
                // 归一化：设置里可能存着非法值，直接拿去算间隔会得到过去的时间点
                val proactiveSetting = settings.proactiveMessageSetting.normalized()
                if (!proactiveSetting.enabled) {
                    ProactiveMessageLog.log(
                        appContext, ProactiveMessageLog.Outcome.SKIPPED, "主动消息",
                        "总开关处于关闭状态，本次触发直接结束。",
                    )
                    return false
                }

                val prefs = appContext.getSharedPreferences(ProactiveMessageService.PREFS_NAME, Context.MODE_PRIVATE)

                // 去重判断：防止 AlarmManager 和 WorkManager 在同一窗口内重复触发。
                //
                // 这里**只读不写**。原先是在检查通过时就立刻写入 last_triggered_time，
                // 但那个时刻还没法确定这次能不能真的生成出来——后面任何一步失败
                // （没有可用对话、没有模型、provider 缺失、网络报错）都会直接
                // return，而时间戳已经钉死了。后果是：一次失败会让之后 minInterval
                // 窗口内的所有真实触发全被判成 duplicate 跳过，失败被自我强化成
                // 永久静默，用户只能靠关掉再打开开关来恢复。
                //
                // 正确做法是「成功才提交」，写入点放在真正生成出结果之后。
                val minIntervalMs = proactiveSetting.minIntervalMinutes
                    .coerceAtLeast(ProactiveMessageSetting.MIN_INTERVAL_MINUTES) * 60 * 1000L
                val lastTriggeredTime = prefs.getLong(ProactiveMessageService.KEY_LAST_TRIGGERED_TIME, 0L)
                if (System.currentTimeMillis() - lastTriggeredTime < minIntervalMs) {
                    Log.d(TAG, "Duplicate trigger within min interval, skipping")
                    val waited = (System.currentTimeMillis() - lastTriggeredTime) / 60_000
                    ProactiveMessageLog.log(
                        appContext, ProactiveMessageLog.Outcome.SKIPPED, "去重检查",
                        "距离上次成功发送只过了 ${waited} 分钟，小于设定的最小间隔 " +
                            "${proactiveSetting.minIntervalMinutes} 分钟，本次跳过。" +
                            "（闹钟与 WorkManager 可能各触发一次，这是正常的去重。）",
                    )
                    return false
                }

                // 失败冷静期：上一次尝试失败后的几分钟内不再重试。
                //
                // 没有这道闸，一个持续复现的失败场景（助手没配模型、
                // 没选对话、key 失效）会变成死循环：失败 -> finally 重排
                // -> 立刻又触发 -> 又失败。日志里会看到每隔固定时间刷一条
                // 同样的失败，耗电、刷屏，而且掩盖了真正的问题。
                val lastAttempt = prefs.getLong(ProactiveMessageService.KEY_LAST_ATTEMPT_TIME, 0L)
                val sinceLastAttemptMin = (System.currentTimeMillis() - lastAttempt) / 60_000L
                if (lastAttempt > 0 && sinceLastAttemptMin < ProactiveMessageService.FAILURE_BACKOFF_MINUTES) {
                    Log.d(TAG, "Within failure backoff (${sinceLastAttemptMin}m), skipping")
                    return false
                }

                // 获取助手（设置里指定或当前助手）
                val assistant = settings.assistants.find { it.id.toString() == proactiveSetting.assistantId }
                    ?: settings.getCurrentAssistant()
                val assistantUuid = assistant.id
                val model = settings.findModelById(settings.proactiveMessageModelId)
                    ?: settings.findModelById(assistant.chatModelId ?: settings.chatModelId)
                if (model == null) {
                    Log.e(TAG, "No model found for proactive message")
                    ProactiveMessageLog.log(
                        appContext, ProactiveMessageLog.Outcome.FAILED, "模型检查",
                        buildString {
                            appendLine("助手：${assistant.name.ifBlank { assistantUuid.toString() }}")
                            appendLine("主动消息模型 ID：" + (settings.proactiveMessageModelId ?: "（未设置）"))
                            appendLine("助手配置的模型 ID：" + (assistant.chatModelId ?: "（未设置）"))
                            appendLine("全局默认模型 ID：" + settings.chatModelId)
                            append("原因：找不到对应的模型定义。去助手设置里选一个模型，" +
                                "或检查该模型是否已被删除。")
                        },
                    )
                    markAttempt(appContext)
                    return false
                }
                // 供应商可能已被删除或改名；提前查一次，否则后台只能看到一个笼统的异常
                if (model.findProvider(settings.providers) == null) {
                    Log.e(TAG, "No provider found for model ${model.modelId}")
                    ProactiveMessageLog.log(
                        appContext, ProactiveMessageLog.Outcome.FAILED, "供应商检查",
                        "模型「${model.modelId}」找不到对应的供应商配置，" +
                            "可能是该供应商已被删除或改名。",
                    )
                    markAttempt(appContext)
                    return false
                }

                // 找到目标对话：优先设置里指定的固定对话，没有就退回该助手最近的对话。
                // 主动消息会写进这个对话的历史，指定错误等于污染别处，所以由用户决定。
                val conversation = ProactiveMessageService.resolveTargetConversation(
                    repository = conversationRepository,
                    assistantId = assistantUuid,
                    configuredConversationId = proactiveSetting.conversationId,
                )
                if (conversation == null) {
                    Log.d(TAG, "No target conversation for assistant, skipping proactive message")
                    ProactiveMessageLog.log(
                        appContext, ProactiveMessageLog.Outcome.SKIPPED, "查找对话",
                        buildString {
                            append("找不到可用的目标对话。")
                            if (proactiveSetting.conversationId.isNotBlank()) {
                                append(
                                    "设置里指定的对话要么已不存在，要么不属于当前选中的助手。" +
                                        "主动消息会把该助手的人设和记忆写进目标对话，" +
                                        "归属不符会造成污染，所以这里直接拒绝。请重新选择发送到的对话。"
                                )
                            } else {
                                append("该助手还没有任何对话，请先与它聊一次。")
                            }
                        },

                    )
                    markAttempt(appContext)
                    return false
                }
                conversationId = conversation.id
                loadedConversation = conversation
                if (conversation.messageLoadIncomplete || conversation.assistantId != assistantUuid) {
                    ProactiveMessageLog.log(
                        appContext, ProactiveMessageLog.Outcome.SKIPPED, "读取对话",
                        "对话历史加载不完整或助手归属已变化，本轮跳过。",
                    )
                    return false
                }

                if (chatService.isGenerating(conversationId)) {
                    Log.d(TAG, "Skip proactive trigger: $conversationId is generating in foreground")
                    ProactiveMessageLog.log(
                        appContext, ProactiveMessageLog.Outcome.SKIPPED, "并发保护",
                        "该对话正在进行生成（你正在聊天），本次触发放弃，不排队等待。",
                    )
                    return false
                }

                // 构建上下文与历史
                val idleMinutes = runCatching {
                    val last = proactiveMessageService.getLastMessageTimeMs(assistantUuid)
                    if (last > 0) ((System.currentTimeMillis() - last) / 60_000L).toInt() else Int.MAX_VALUE
                }.getOrDefault(Int.MAX_VALUE)

                val contextStr = proactiveMessageService.buildProactiveContext(
                    appContext,
                    assistantUuid,
                )

                // 触发说明作为最后一条 user 消息追加；历史、系统提示词与工具面全部交给 ChatService
                // 的共用装配，请求前缀才与前台聊天一致，前缀缓存才命得中。
                val triggerMessage = UIMessage(
                    role = MessageRole.USER,
                    parts = listOf(UIMessagePart.Text(buildTriggerPrompt(idleMinutes, contextStr)))
                )
                // 不做 takeLast 硬滑窗：交给 GenerationLoop 的 limitContext 滞回裁剪，裁剪点才与前台相同
                val requestMessages = filterInvalidToolMessages(conversation.currentMessages) + triggerMessage

                var aiMessage: UIMessage? = null
                chatService.generateProactiveMessage(
                    conversation = conversation,
                    messages = requestMessages,
                    maxSteps = MAX_TOOL_STEPS,
                ).collect { chunk ->
                    when (chunk) {
                        is GenerationChunk.Messages -> {
                            val last = chunk.messages.lastOrNull()
                            if (last != null && last.role == MessageRole.ASSISTANT) {
                                aiMessage = last
                                replies[last.id] = last
                            }
                        }
                    }
                }

                val finalAiMessage = aiMessage
                    ?: UIMessage(role = MessageRole.ASSISTANT, parts = emptyList())

                // 解析 [JUMP] 标记
                val rawText = finalAiMessage.parts.filterIsInstance<UIMessagePart.Text>()
                    .joinToString("\n") { it.text }.trim()
                val hasJumpFlag = rawText.contains("[JUMP]", ignoreCase = true)

                val replyText = rawText.replace("\\[JUMP]".toRegex(RegexOption.IGNORE_CASE), "").trim()
                val shouldJump = hasJumpFlag &&
                    proactiveSetting.allowForceJump &&
                    idleMinutes >= proactiveSetting.jumpIdleThresholdMinutes

                // 去掉标记后的正文写回本地节点；标记只用于跳转，不该留在聊天记录里
                if (rawText != replyText) {
                    val cleanedAiMessage = finalAiMessage.copy(
                        parts = finalAiMessage.parts.map { part ->
                            if (part is UIMessagePart.Text) {
                                UIMessagePart.Text(part.text.replace("\\[JUMP]".toRegex(RegexOption.IGNORE_CASE), "").trim())
                            } else {
                                part
                            }
                        }
                    )
                    replies[cleanedAiMessage.id] = cleanedAiMessage
                }

                Log.d(TAG, "Proactive message generated: '${replyText.take(100)}' (${replyText.length} chars), shouldJump=$shouldJump")

                val decision = classifyProactiveReply(replyText, replies.values)
                if (decision == ProactiveReplyDecision.INCOMPLETE) {
                    ProactiveMessageLog.log(
                        appContext, ProactiveMessageLog.Outcome.SKIPPED, "工具调用未完成",
                        "本轮仍有未执行的工具且没有回复正文，跳过发送，不计入触发间隔。",
                    )
                    return false
                }
                if (decision == ProactiveReplyDecision.PASS) {
                    // 到这里说明整轮生成真的跑完了（AI 主动选择沉默也算成功），
                    // 现在才提交触发时间戳。失败路径一律不写，见上面的去重注释。
                    commitTriggerStamp(prefs)
                    ProactiveMessageLog.log(
                        appContext, ProactiveMessageLog.Outcome.PASSED, "生成完成",
                        buildString {
                            appendLine("目标对话：${conversation.title.ifBlank { "未命名对话" }}")
                            appendLine("对话 ID：$conversationId")
                            appendLine("使用助手：${assistant.name.ifBlank { assistantUuid.toString() }}")
                            appendLine("使用模型：${model.displayName.ifBlank { model.modelId }}")
                            appendLine("模型原始回复：" + rawText.take(200).trim())
                            append("结论：模型判断当前没有合适的话可说，本轮不发消息。这是正常行为，不是故障。")
                        },
                    )
                } else {
                    // 有效回复：把本轮内存里累积的节点一次性写回数据库。
                    // 只有写回成功后（并且校验通过）才算真正发送，也才提交时间戳。
                    val saved = saveProactiveMessage(conversation, replies.values.toList())
                    if (!saved) {
                        Log.w(TAG, "Proactive message generated but not persisted; not stamping trigger")
                        return false
                    }
                    commitTriggerStamp(prefs)
                    ProactiveMessageLog.log(
                        appContext, ProactiveMessageLog.Outcome.SENT, "生成完成",
                        buildString {
                            appendLine("目标对话：${conversation.title.ifBlank { "未命名对话" }}")
                            appendLine("对话 ID：$conversationId")
                            appendLine("使用助手：${assistant.name.ifBlank { assistantUuid.toString() }}")
                            appendLine("使用模型：${model.displayName.ifBlank { model.modelId }}")
                            appendLine("消息长度：${replyText.length} 字")
                            append("消息内容：")
                            appendLine()
                            append(replyText.trim())
                        },
                    )
                    showProactiveNotification(conversationId, assistant.name.ifBlank { "AI" }, replyText)
                    // 拉起聊天界面（AI 通过 [JUMP] 标记自行判断，且需满足开关与闲置阈值）
                    if (shouldJump) {
                        try {
                            val jumpIntent = Intent(appContext, RouteActivity::class.java).apply {
                                addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                                )
                                putExtra("conversationId", conversationId.toString())
                            }
                            appContext.startActivity(jumpIntent)
                            Log.d(TAG, "Force jump to conversation $conversationId")
                        } catch (e: Exception) {
                            Log.e(TAG, "Force jump failed", e)
                        }
                    }
                }
            } catch (e: CancellationException) {
                // 协程被取消。**原因不一定是用户操作。**
                //
                // 原来的文案写死成「生成过程中你开始发新消息」，把一次
                // 取消断言成用户行为。但 CancellationException 的来源很多：
                // WorkManager 到达执行上限、进程被系统回收、协程作用域被
                // 取消……用户看到「你开始发新消息」却明明没发，只会更困惑。
                //
                // 说不出准确原因时就不要编一个。这里改成如实陈述，
                // 并把是否真有用户介入留给用户自己判断。
                Log.d(TAG, "Proactive generation cancelled (cause unknown), conversationId=$conversationId")
                ProactiveMessageLog.log(
                    appContext, ProactiveMessageLog.Outcome.SKIPPED, "生成被打断",
                    "生成过程中协程被取消，本轮未完成。常见原因是你发新消息" +
                        "抢占了本次生成；但也可能是系统回收了后台任务。" +
                        "如果反复出现而你并没有在聊天，请检查电池优化设置。",
                )
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to trigger proactive message", e)
                e.cause?.let { cause ->
                    Log.e(TAG, "Underlying cause: ${cause::class.simpleName}: ${cause.message}", cause)
                }
                markAttempt(appContext)
                ProactiveMessageLog.log(
                    appContext, ProactiveMessageLog.Outcome.FAILED, "生成异常",
                    buildString {
                        val conv = loadedConversation
                        appendLine("目标对话：${conv?.title?.ifBlank { "未命名对话" } ?: "（未确定，异常发生在选对话之前）"}")
                        appendLine("对话 ID：${conversationId ?: "（未确定）"}")
                        appendLine("异常类型：${e::class.simpleName}")
                        appendLine("异常信息：${e.message ?: "无详情"}")
                        e.cause?.let { append("底层原因：${it::class.simpleName}: ${it.message}") }
                    },
                )
                Log.d(TAG, "Skipping post-error conversation save (never overwrite from a possibly-empty session)")
                return false
            } finally {
                // 确保无论成功/失败/取消都安排下一次，避免一次 API 错误或用户打断永久中断定时链。
                // 用 NonCancellable 包裹：协程被取消后挂起点会立刻抛 CancellationException，
                // NonCancellable 保证这段收尾逻辑跑完。
                withContext(NonCancellable) {
                    try {
                        val currentSettings = settingsStore.awaitLoaded()
                        ProactiveMessageService.scheduleAfterRun(
                            appContext,
                            currentSettings.proactiveMessageSetting,
                            deadline,
                        )
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to reschedule after completion/error/cancellation", e)
                    }
                }
        }
        return true
    }

    /**
     * 提交本次触发时间戳。
     *
     * 只在整轮生成真正跑完后调用；任何失败分支都不调，这样一次失败
     * 不会把后续 minInterval 窗口内的真实触发全判掉。
     */
    private fun commitTriggerStamp(prefs: android.content.SharedPreferences) {
        runCatching {
            prefs.edit()
                .putLong(ProactiveMessageService.KEY_LAST_TRIGGERED_TIME, System.currentTimeMillis())
                // 成功一次就把失败冷静期清掉，下一轮该跑就跑。
                .remove(ProactiveMessageService.KEY_LAST_ATTEMPT_TIME)
                .apply()
        }.onFailure { Log.w(TAG, "Failed to commit trigger stamp", it) }
    }

    /** 记一次「跑过一轮但没成功」，用于失败冷静期。 */
    private fun markAttempt(context: Context) {
        runCatching {
            context.getSharedPreferences(ProactiveMessageService.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(ProactiveMessageService.KEY_LAST_ATTEMPT_TIME, System.currentTimeMillis())
                .apply()
        }.onFailure { Log.w(TAG, "Failed to mark attempt", it) }
    }

    /**
     * 构建当轮触发提示：时间、上下文等每次都变的内容只出现在最后一条 user 消息里。
     */
    private fun buildTriggerPrompt(idleMinutes: Int, context: String): String {
        return buildString {
            appendLine("## 主动消息触发（定时触发）")
            appendLine("距离用户上次回复已过去 $idleMinutes 分钟。")
            appendLine("这是定时触发的主动消息。绝对不要复述上一轮的对话内容，要发新的话题或新的关心。")
            appendLine("如果你觉得现在没什么好说的，或者没什么有趣的话题，请只回复 [PASS] 即可。")
            appendLine("[JUMP] 标记不会展示给用户，仅用于触发屏幕跳转。")
            if (context.isNotBlank()) {
                appendLine()
                appendLine("### 当前上下文")
                appendLine(context)
            }
            appendLine()
            append("请根据以上上下文决定是否发消息。没什么好说的就回复 [PASS] 即可，不要强行找话题。")
        }
    }

    private suspend fun saveProactiveMessage(base: Conversation, replies: List<UIMessage>): Boolean {
        // Never create a placeholder or take a generation claim for a background reply.
        val session = chatService.existingSession(base.id)
        suspend fun commit(): Boolean {
            val committed = conversationRepository.appendProactiveMessages(base, replies) {
                chatService.existingSession(base.id) === session &&
                    (session == null || (!session.deleted && session.contentTrusted && !session.isGenerating &&
                        session.state.value.matchesProactiveHistory(base)))
            }
            if (committed == null) {
                Log.w(TAG, "Refusing to save proactive message: conflicting history for ${base.id}")
                ProactiveMessageLog.log(
                    appContext, ProactiveMessageLog.Outcome.SKIPPED, "保存校验",
                    "对话已变化、加载不完整或回复无法安全追加，本轮主动消息没有写入。",
                )
                return false
            }
            chatService.existingSession(base.id)?.let { active ->
                synchronized(active) {
                    val current = active.state.value
                    if (!active.deleted && active.contentTrusted && !active.isGenerating && current.matchesProactiveHistory(base)) {
                        active.publishCommitted(current.copy(messageNodes = committed.messageNodes, updateAt = committed.updateAt))
                    }
                }
            }
            conversationRepository.refreshProactiveIndex(committed)
            return true
        }
        return if (session == null) commit() else session.saveMutex.withLock { commit() }
    }

    private fun showProactiveNotification(
        conversationId: Uuid,
        senderName: String,
        message: String
    ) {
        val intent = Intent(appContext, RouteActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("conversationId", conversationId.toString())
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            conversationId.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        appContext.sendNotification(
            channelId = CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID,
            notificationId = PROACTIVE_NOTIFICATION_ID
        ) {
            title = senderName
            content = message.take(100)
            autoCancel = true
            useDefaults = true
            category = NotificationCompat.CATEGORY_MESSAGE
            contentIntent = pendingIntent
            useBigTextStyle = true
        }
    }

    /**
     * 过滤历史消息中"悬空"的工具调用：
     * 若某条消息存在未执行且不可恢复的工具调用，说明工具调用链没有走完，
     * 直接把整条消息剔除，避免把结构不完整的 tool_use 发给 API 触发 400。
     * （判断逻辑与 ChatService.checkInvalidMessages 保持一致）
     */
    private fun filterInvalidToolMessages(messages: List<UIMessage>): List<UIMessage> {
        return messages.filterNot { message ->
            val tools = message.getTools()
            val hasPendingTools = tools.any { !it.isExecuted }
            if (!hasPendingTools) return@filterNot false
            val hasResumableTool = tools.any { !it.isExecuted && it.approvalState.canResumeToolExecution() }
            !hasResumableTool
        }
    }
}

private val MARKER_NOISE_REGEX = Regex("[\\s\\p{Punct}。，、！？；：…—－“”‘’（）【】《》]+")

internal enum class ProactiveReplyDecision { SEND, PASS, INCOMPLETE }

/** replyText 已去掉跳转标记；正文里提到 [PASS] 仍应正常发送。 */
internal fun classifyProactiveReply(replyText: String, replies: Collection<UIMessage>): ProactiveReplyDecision {
    val body = replyText.replace("[PASS]", "", ignoreCase = true).replace(MARKER_NOISE_REGEX, "")
    return when {
        body.isNotEmpty() -> ProactiveReplyDecision.SEND
        replies.any { message -> message.getTools().any { !it.isExecuted } } -> ProactiveReplyDecision.INCOMPLETE
        else -> ProactiveReplyDecision.PASS
    }
}

internal fun Conversation.matchesProactiveHistory(base: Conversation): Boolean =
    !messageLoadIncomplete && !base.messageLoadIncomplete && id == base.id && assistantId == base.assistantId &&
        createAt.toEpochMilli() == base.createAt.toEpochMilli() && updateAt.toEpochMilli() == base.updateAt.toEpochMilli() &&
        rollingContextSummary == base.rollingContextSummary && messageNodes == base.messageNodes

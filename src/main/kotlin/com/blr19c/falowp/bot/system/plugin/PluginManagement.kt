package com.blr19c.falowp.bot.system.plugin

import com.blr19c.falowp.bot.system.Log
import com.blr19c.falowp.bot.system.api.BotApi
import com.blr19c.falowp.bot.system.api.ReceiveMessage
import com.blr19c.falowp.bot.system.capability.core.CapabilityAnnotations
import com.blr19c.falowp.bot.system.capability.extension.MessagePluginCapabilities
import com.blr19c.falowp.bot.system.expand.ChannelQueue
import com.blr19c.falowp.bot.system.listener.hooks.MessagePluginExecutionHook
import com.blr19c.falowp.bot.system.listener.hooks.ReceiveMessageHook
import com.blr19c.falowp.bot.system.plugin.event.EventManager
import com.blr19c.falowp.bot.system.plugin.hook.HookManager
import com.blr19c.falowp.bot.system.plugin.hook.withPluginHook
import com.blr19c.falowp.bot.system.plugin.message.MessagePluginInfo
import com.blr19c.falowp.bot.system.plugin.message.MessagePluginRegister
import com.blr19c.falowp.bot.system.plugin.message.QueueMessagePluginRegister
import com.blr19c.falowp.bot.system.plugin.message.deniedMessage
import com.blr19c.falowp.bot.system.runtime.MessageReceivedEvent
import com.blr19c.falowp.bot.system.runtime.SystemEvents
import com.blr19c.falowp.bot.system.systemConfigListProperty
import com.blr19c.falowp.bot.system.utils.ScanUtils
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass
import kotlin.reflect.full.primaryConstructor

/**
 * 插件管理
 */
object PluginManagement : Log {

    private val disabledMessages = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var messagePlugins = emptyList<MessagePluginRegister>()
    private val queueMessagePlugins = ConcurrentHashMap<String, QueueEntry>()
    private val executor = CoroutineScope(Dispatchers.Default + SupervisorJob())

    /**
     * 注册消息插件
     */
    @Synchronized
    fun registerMessage(pluginRegister: MessagePluginRegister) {
        PluginRuntime.register(pluginRegister.originalClass)
        MessagePluginCapabilities.register(pluginRegister)
        messagePlugins = (messagePlugins + pluginRegister).distinct().sortedBy { it.order }
    }

    /**
     * 取消注册消息插件
     */
    @Synchronized
    fun unregisterMessage(pluginRegister: MessagePluginRegister) {
        MessagePluginCapabilities.unregister(pluginRegister)
        messagePlugins = messagePlugins.filter { it != pluginRegister }
        disabledMessages.remove(pluginRegister.pluginId)
    }

    /**
     * 注册消息插件
     */
    @Synchronized
    fun registerMessage(pluginRegister: QueueMessagePluginRegister) {
        PluginRuntime.register(pluginRegister.originalClass)
        require(!queueMessagePlugins.containsKey(pluginRegister.pluginId)) { "队列消息插件已注册:${pluginRegister.pluginId}" }
        MessagePluginCapabilities.register(pluginRegister.messagePluginRegister)
        val channel = ChannelQueue<BotApiJob>(capacity = pluginRegister.queueCapacity)
        queueMessagePlugins[pluginRegister.pluginId] = QueueEntry(pluginRegister, channel)
        executor.launch {
            channel.drainTo { botApiJob ->
                botApiJob.job.start()
                botApiJob.job.join()
            }
        }
        //队列准备完成后再发布有序列表,消息派发只读取完整快照
        messagePlugins = (messagePlugins + pluginRegister.messagePluginRegister).distinct().sortedBy { it.order }
    }

    /**
     * 取消注册消息插件
     */
    @Synchronized
    fun unregisterMessage(pluginRegister: QueueMessagePluginRegister) {
        MessagePluginCapabilities.unregister(pluginRegister.messagePluginRegister)
        messagePlugins = messagePlugins.filter { it != pluginRegister.messagePluginRegister }
        disabledMessages.remove(pluginRegister.pluginId)
        queueMessagePlugins.remove(pluginRegister.pluginId)?.channel?.close()
    }

    /**
     * 获取消息类插件信息
     */
    fun messagePluginInfos(): List<MessagePluginInfo> {
        return messagePlugins.map {
            val enabled =
                it.plugin.enable && it.pluginId !in disabledMessages && PluginRuntime.enabled(it.originalClass)
            MessagePluginInfo(it).copy(pluginEnable = enabled)
        }
    }

    /**
     * 直接执行消息类插件
     *
     * @param pluginId 消息类插件注册器ID
     * @param args 传递给消息类插件的参数
     */
    suspend fun BotApi.invokeMessagePlugin(pluginId: String, args: Array<String> = emptyArray()) {
        val [plugin, queue] = synchronized(this@PluginManagement) {
            val plugin = messagePlugins.find { it.pluginId == pluginId }
                ?: throw IllegalArgumentException("未找到消息类插件:$pluginId")
            plugin to queueMessagePlugins[pluginId]
        }
        check(PluginRuntime.enabled(plugin.originalClass)) { "插件未启用:${plugin.originalClass}" }
        require(pluginId !in disabledMessages) { "消息插件已停用:$pluginId" }
        if (!plugin.match.allows(receiveMessage.sender.auth)) {
            throw SecurityException("没有调用消息插件的权限:$pluginId")
        }
        val match = plugin.match.copy(regex = null, atMe = null)
        require(match.checkMath(receiveMessage)) { "当前上下文不支持消息插件:$pluginId" }
        coroutineScope {
            val delegateBotApi = when (val api = this@invokeMessagePlugin) {
                is OwnedBotApi -> api.delegateBotApi as? PluginBotApi ?: PluginBotApi(api.delegateBotApi)
                is PluginBotApi -> api
                else -> PluginBotApi(api)
            }
            val botApi = delegateBotApi.withOwner(plugin.originalClass)
            val job = async(start = CoroutineStart.LAZY) {
                PluginRuntime.execute(plugin.originalClass) {
                    var executed = false
                    withPluginHook(botApi, MessagePluginExecutionHook(receiveMessage, plugin)) {
                        plugin.block.invoke(botApi, args)
                        executed = true
                    }
                    check(executed) { "消息插件调用已被Hook终止:$pluginId" }
                }
            }
            PluginRuntime.track(plugin.originalClass, job)
            val channel = queue?.channel
            if (channel == null) {
                job.start()
            } else if (!channel.offer(BotApiJob(botApi, job))) {
                job.cancel()
                throw IllegalStateException("消息插件队列已满:$pluginId")
            }
            //等待队列消费时不能调用await,否则会提前启动懒加载任务
            if (channel != null) {
                val completion = CompletableDeferred<Unit>()
                job.invokeOnCompletion { completion.complete(Unit) }
                completion.await()
            }
            job.await()
        }
    }

    /**
     * 设置消息插件是否启用
     */
    fun enableMessage(pluginId: String, enable: Boolean) {
        require(messagePlugins.any { it.pluginId == pluginId }) { "未找到消息插件:$pluginId" }
        if (enable) disabledMessages.remove(pluginId) else disabledMessages.add(pluginId)
    }

    /**
     * 初始化插件管理器
     */
    fun configure() {
        log().info("初始化插件")
        val pluginPackage = systemConfigListProperty("pluginPackage")
        if (!pluginPackage.all { it.endsWith(".plugins") }) {
            throw IllegalStateException("pluginPackage:${pluginPackage}路径必须使用/plugins路径结尾")
        }
        val classList = pluginPackage.flatMap(ScanUtils::scanPackage).distinct()

        classList.forEach { initPluginUtils(it) }

        val pluginList = classList.mapNotNull(::initPlugin)
        val nameList = pluginList
            .sortedBy { it.plugin.name }
            .filter { it.plugin.enable }
            .map { it.plugin.name }
        log().info("已加载的插件列表:{}", nameList)
        EventManager.configure(pluginList)
        HookManager.configure(pluginList)
        log().info("初始化插件完成")
    }

    /**
     * 处理消息
     *
     * @param receiveMessage 接收到的message
     * @param botApiClass 使用的botApi
     */
    fun <T : BotApi> message(receiveMessage: ReceiveMessage, botApiClass: KClass<T>) {
        executor.launch {
            log().info("接收到消息 适配器={} 类型={} 消息={}", receiveMessage.adapter.id, receiveMessage.messageType, receiveMessage.id)
            val botApi = botApiClass.primaryConstructor!!.call(receiveMessage, botApiClass) as BotApi
            withPluginHook(PluginBotApi(botApi), ReceiveMessageHook(receiveMessage)) {
                SystemEvents.publish(MessageReceivedEvent(receiveMessage, PluginBotApi(botApi)))
                executePlugin(receiveMessage, botApiClass)
            }
        }.invokeOnCompletion { exception ->
            if (exception == null) {
                log().debug("消息处理完毕 消息={}", receiveMessage.id)
            } else {
                log().error("处理消息失败 适配器={} 消息={}", receiveMessage.adapter.id, receiveMessage.id, exception)
            }
        }
    }

    /**
     * 根据消息执行消息插件
     */
    internal suspend fun <T : BotApi> executePlugin(message: ReceiveMessage, botApiClass: KClass<T>) = supervisorScope {
        val allPluginJob = mutableListOf<Job>()
        val plugins = synchronized(this@PluginManagement) {
            messagePlugins.map { it to queueMessagePlugins[it.pluginId] }
        }
        var denied: MessagePluginRegister? = null
        var handled = false
        for ([plugin, queue] in plugins) {
            if (plugin.pluginId in disabledMessages || !PluginRuntime.enabled(plugin.originalClass)) continue
            val match = plugin.match
            // 终止传播的指令被拒绝后，只继续查找其他显式指令，避免被通用监听器接管
            if (!handled && denied?.terminateEvent == true && match.regex == null) continue
            if (!match.checkMath(message)) {
                if (!handled && denied == null && match.deniedCommand(message)) denied = plugin
                continue
            }
            if (match.regex != null || plugin.terminateEvent) handled = true
            val originalBotApi = botApiClass.primaryConstructor!!.call(message, plugin.originalClass) as BotApi
            val botApiJob = this.buildJob(message, plugin, originalBotApi)
            if (!executeQueueMessagePlugin(queue, botApiJob)) {
                botApiJob.job.start()
                allPluginJob.add(botApiJob.job)
            }
            if (plugin.terminateEvent) {
                break
            }
        }
        // 同一条指令可以有多条规则。仅在没有可用处理器时，按注册顺序提示一次
        if (!handled && denied != null && denied.pluginId !in disabledMessages) {
            PluginRuntime.executeIfEnabled(denied.originalClass) {
                val botApi = PluginBotApi(botApiClass.primaryConstructor!!.call(message, denied.originalClass))
                deniedMessage(botApi, MessagePluginExecutionHook(message, denied)).process()
            }
        }
        allPluginJob.joinAll()
    }

    /**
     * 尝试执行队列消息插件
     */
    private suspend fun executeQueueMessagePlugin(queue: QueueEntry?, botApiJob: BotApiJob): Boolean {
        queue ?: return false
        val channel = queue.channel
        if (channel.offer(botApiJob)) {
            queue.register.onSuccess.invoke(botApiJob.botApi, channel.size())
        } else {
            botApiJob.job.cancel()
            queue.register.onOverFlow.invoke(botApiJob.botApi)
        }
        return true
    }


    /**
     * 构建消息插件执行任务
     */
    private fun CoroutineScope.buildJob(
        message: ReceiveMessage,
        plugin: MessagePluginRegister,
        originalBotApi: BotApi
    ): BotApiJob {
        val botApi = PluginBotApi(originalBotApi)
        val args = plugin.match.regex?.find(message.content.message)?.destructured?.toList() ?: listOf()
        val exceptionHandler = CoroutineExceptionHandler { _, exception ->
            log().error("插件:${plugin.originalClass}处理失败", exception)
        }
        val job = launch(exceptionHandler, start = CoroutineStart.LAZY) {
            PluginRuntime.execute(plugin.originalClass) {
                withPluginHook(botApi, MessagePluginExecutionHook(message, plugin)) {
                    plugin.block.invoke(botApi, args.toTypedArray())
                }
            }
        }
        PluginRuntime.track(plugin.originalClass, job)
        return BotApiJob(botApi, job)
    }

    /**
     * 初始化插件工具类
     */
    private fun initPluginUtils(plugin: Class<*>) {
        if (!plugin.isAnnotationPresent(PluginUtils::class.java)) return
        PluginRuntime.withOwner(plugin.kotlin) {
            val instance = plugin.kotlin.objectInstance
                ?: throw IllegalStateException("插件工具类必须声明为object:${plugin.name}")
            PluginRuntime.attach(instance)
            CapabilityAnnotations.register(instance)
        }
    }

    /**
     * 初始化普通插件
     */
    private fun initPlugin(plugin: Class<*>): PluginInfo? {
        val annotation = plugin.getAnnotation(Plugin::class.java) ?: return null
        if (!annotation.enable) return null
        val instance = PluginRuntime.withOwner(plugin.kotlin) { plugin.constructors.first().newInstance() }
        PluginRuntime.attach(instance)
        CapabilityAnnotations.register(instance)
        return PluginInfo(instance, annotation)
    }

    /**
     * 队列注册信息和通道作为同一份快照读取,注销后不回退为普通执行
     */
    private class QueueEntry(val register: QueueMessagePluginRegister, val channel: ChannelQueue<BotApiJob>)

    /**
     * 消息插件执行任务
     */
    data class BotApiJob(val botApi: BotApi, val job: Job)
}

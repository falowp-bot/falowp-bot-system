package com.blr19c.falowp.bot.system.plugin

import com.blr19c.falowp.bot.system.Log
import com.blr19c.falowp.bot.system.api.BotApi
import com.blr19c.falowp.bot.system.api.ReceiveMessage
import com.blr19c.falowp.bot.system.expand.ChannelQueue
import com.blr19c.falowp.bot.system.listener.hooks.MessagePluginExecutionHook
import com.blr19c.falowp.bot.system.listener.hooks.ReceiveMessageHook
import com.blr19c.falowp.bot.system.plugin.event.EventManager
import com.blr19c.falowp.bot.system.plugin.hook.HookManager
import com.blr19c.falowp.bot.system.plugin.hook.withPluginHook
import com.blr19c.falowp.bot.system.plugin.message.MessagePluginInfo
import com.blr19c.falowp.bot.system.plugin.message.MessagePluginRegister
import com.blr19c.falowp.bot.system.plugin.message.QueueMessagePluginRegister
import com.blr19c.falowp.bot.system.runtime.MessageReceivedEvent
import com.blr19c.falowp.bot.system.runtime.SystemEvents
import com.blr19c.falowp.bot.system.systemConfigListProperty
import com.blr19c.falowp.bot.system.utils.ScanUtils
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KClass
import kotlin.reflect.full.primaryConstructor
import kotlin.streams.asSequence
import kotlinx.coroutines.*

/**
 * 插件管理
 */
object PluginManagement : Log {

    private val disabledMessages = ConcurrentHashMap.newKeySet<String>()
    private val messagePlugins = CopyOnWriteArrayList<MessagePluginRegister>()
    private val queueMessageInfos = ConcurrentHashMap<String, QueueMessagePluginRegister>()
    private val queueMessagePlugins = ConcurrentHashMap<String, ChannelQueue<BotApiJob>>()
    private val executor = CoroutineScope(Dispatchers.Default + SupervisorJob())

    /**
     * 注册消息插件
     */
    fun registerMessage(pluginRegister: MessagePluginRegister) {
        PluginRuntime.register(pluginRegister.originalClass)
        messagePlugins.addIfAbsent(pluginRegister)
    }

    /**
     * 取消注册消息插件
     */
    fun unregisterMessage(pluginRegister: MessagePluginRegister) {
        messagePlugins.remove(pluginRegister)
        disabledMessages.remove(pluginRegister.pluginId)
    }

    /**
     * 注册消息插件
     */
    fun registerMessage(pluginRegister: QueueMessagePluginRegister) {
        PluginRuntime.register(pluginRegister.originalClass)
        require(!queueMessageInfos.containsKey(pluginRegister.pluginId)) { "队列消息插件已注册:${pluginRegister.pluginId}" }
        messagePlugins.addIfAbsent(pluginRegister.messagePluginRegister)
        queueMessageInfos[pluginRegister.pluginId] = pluginRegister
        val channel = ChannelQueue<BotApiJob>(capacity = pluginRegister.queueCapacity)
        queueMessagePlugins[pluginRegister.pluginId] = channel
        executor.launch {
            channel.drainTo { botApiJob ->
                botApiJob.job.start()
                botApiJob.job.join()
            }
        }
    }

    /**
     * 取消注册消息插件
     */
    fun unregisterMessage(pluginRegister: QueueMessagePluginRegister) {
        messagePlugins.remove(pluginRegister.messagePluginRegister)
        disabledMessages.remove(pluginRegister.pluginId)
        queueMessageInfos.remove(pluginRegister.pluginId)
        queueMessagePlugins.remove(pluginRegister.pluginId)?.close()
    }

    /**
     * 获取消息类插件信息
     */
    fun messagePluginInfos(): List<MessagePluginInfo> {
        return messagePlugins.map {
            val enabled = it.plugin.enable && it.pluginId !in disabledMessages && PluginRuntime.enabled(it.originalClass)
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
        val plugin = messagePlugins.find { it.pluginId == pluginId }
            ?: throw IllegalArgumentException("未找到消息类插件:$pluginId")
        check(PluginRuntime.enabled(plugin.originalClass)) { "插件未启用:${plugin.originalClass}" }
        require(pluginId !in disabledMessages) { "消息插件已停用:$pluginId" }
        if ((plugin.match.auth?.code ?: Int.MIN_VALUE) > receiveMessage.sender.auth.code) {
            throw SecurityException("没有调用消息插件的权限:$pluginId")
        }
        val match = plugin.match.copy(regex = null, atMe = null)
        require(match.checkMath(receiveMessage)) { "当前上下文不支持消息插件:$pluginId" }
        coroutineScope {
            val botApi = this@invokeMessagePlugin as? PluginBotApi ?: PluginBotApi(this@invokeMessagePlugin)
            val job = async(start = CoroutineStart.LAZY) {
                PluginRuntime.execute(plugin.originalClass) {
                    var executed = false
                    withPluginHook(botApi, MessagePluginExecutionHook(receiveMessage, plugin)) {
                        plugin.block(botApi, args)
                        executed = true
                    }
                    check(executed) { "消息插件调用已被Hook终止:$pluginId" }
                }
            }
            PluginRuntime.track(plugin.originalClass, job)
            val channel = queueMessagePlugins[pluginId]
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
        val classList = pluginPackage
            .map(ScanUtils::scanPackage)
            .flatMap { it.stream().asSequence() }

        classList.forEach { initPluginUtils(it) }

        val pluginList = classList
            .mapNotNull { initPlugin(it) }
            .toList()
        val nameList = pluginList
            .sortedBy { it.plugin.name }
            .filter { it.plugin.enable }
            .map { it.plugin.name }
            .toList()
        messagePlugins.sortBy { it.order }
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
            log().info("接收到消息:$receiveMessage")
            val botApi = botApiClass.primaryConstructor!!.call(receiveMessage, botApiClass) as BotApi
            withPluginHook(PluginBotApi(botApi), ReceiveMessageHook(receiveMessage)) {
                SystemEvents.publish(MessageReceivedEvent(receiveMessage, PluginBotApi(botApi)))
                executePlugin(receiveMessage, botApiClass)
            }
        }.invokeOnCompletion { exception ->
            exception ?: return@invokeOnCompletion log().info("消息处理完毕:${receiveMessage.id}")
            log().error("处理消息失败:{}", receiveMessage, exception)
        }
    }

    /**
     * 根据消息执行消息插件
     */
    private suspend fun <T : BotApi> executePlugin(message: ReceiveMessage, botApiClass: KClass<T>) = coroutineScope {
        val allPluginJob = mutableListOf<Job>()
        for (plugin in messagePlugins.filter { it.pluginId !in disabledMessages && PluginRuntime.enabled(it.originalClass) && it.match.checkMath(message) }) {
            val originalBotApi = botApiClass.primaryConstructor!!.call(message, plugin.originalClass) as BotApi
            val botApiJob = this.buildJob(message, plugin, originalBotApi)
            if (!executeQueueMessagePlugin(plugin, botApiJob)) {
                botApiJob.job.start()
                allPluginJob.add(botApiJob.job)
            }
            if (plugin.terminateEvent) {
                break
            }
        }
        allPluginJob.joinAll()
    }

    /**
     * 尝试执行队列消息插件
     */
    private suspend fun executeQueueMessagePlugin(plugin: MessagePluginRegister, botApiJob: BotApiJob): Boolean {
        if (!queueMessageInfos.containsKey(plugin.pluginId)) {
            return false
        }
        val [_, _, onSuccess, onOverFlow] = queueMessageInfos[plugin.pluginId]!!

        val channel = queueMessagePlugins[plugin.pluginId]!!
        if (channel.offer(botApiJob)) {
            onSuccess.invoke(botApiJob.botApi, channel.size())
        } else {
            botApiJob.job.cancel()
            onOverFlow.invoke(botApiJob.botApi)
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
        val job = launch(start = CoroutineStart.LAZY) {
            PluginRuntime.execute(plugin.originalClass) {
                withPluginHook(botApi, MessagePluginExecutionHook(message, plugin)) {
                    plugin.block(botApi, args.toTypedArray())
                }
            }
        }
        PluginRuntime.track(plugin.originalClass, job)
        job.invokeOnCompletion { exception ->
            exception?.let { log().error("插件:${plugin.originalClass}处理失败", exception) }
        }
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
        return PluginInfo(instance, annotation)
    }

    /**
     * 消息插件执行任务
     */
    data class BotApiJob(val botApi: BotApi, val job: Job)
}

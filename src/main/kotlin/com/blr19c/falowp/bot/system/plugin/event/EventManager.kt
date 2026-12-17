package com.blr19c.falowp.bot.system.plugin.event

import com.blr19c.falowp.bot.system.Log
import com.blr19c.falowp.bot.system.api.BotApi
import com.blr19c.falowp.bot.system.listener.events.HelpEvent
import com.blr19c.falowp.bot.system.listener.hooks.EventPluginExecutionHook
import com.blr19c.falowp.bot.system.plugin.Plugin
import com.blr19c.falowp.bot.system.plugin.PluginInfo
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import com.blr19c.falowp.bot.system.plugin.hook.withPluginHook
import com.blr19c.falowp.bot.system.runtime.PluginPublishedEvent
import com.blr19c.falowp.bot.system.runtime.SystemEvents
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass

/**
 * 事件类插件管理
 */
object EventManager : Log {

    private val executor = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val eventPlugins = ConcurrentHashMap<KClass<out Plugin.Listener.Event>,
            List<EventPluginRegister<out Plugin.Listener.Event>>>()


    /**
     * 初始化事件管理器
     */
    fun configure(pluginList: List<PluginInfo>) {
        registerHelp(pluginList)
        log().info("加载的事件监听器数量:{}", eventPlugins.values.sumOf { it.size })
    }

    /**
     * 注册事件
     */
    fun <T : Plugin.Listener.Event> registerEvent(pluginRegister: EventPluginRegister<T>) {
        PluginRuntime.register(pluginRegister.originalClass)
        eventPlugins.compute(pluginRegister.listener) { _, v ->
            v?.let { (it + listOf(pluginRegister)).distinct() } ?: listOf(pluginRegister)
        }
    }

    /**
     * 取消注册事件
     */
    fun <T : Plugin.Listener.Event> unregisterEvent(pluginRegister: EventPluginRegister<T>) {
        eventPlugins.computeIfPresent(pluginRegister.listener) { _, v ->
            v.filter { it != pluginRegister }
        }
    }

    /**
     * 检查当前事件是否有可用的插件监听器或系统事件订阅者
     * 适配器可据此决定是否查询额外资料，仍需正常发布事件
     */
    @Suppress("unused")
    fun hasSubscribers(type: KClass<out Plugin.Listener.Event>): Boolean =
        SystemEvents.hasSubscribers() || eventPlugins[type].orEmpty().any { PluginRuntime.enabled(it.originalClass) }

    /**
     * 异步分发事件，监听器独立执行，单个监听器失败不影响事件发布和其他监听器
     */
    fun <T : Plugin.Listener.Event> publishEvent(botApi: BotApi, event: T) {
        SystemEvents.publish(PluginPublishedEvent(event, botApi))
        val listeners = eventPlugins[event::class].orEmpty().filter { PluginRuntime.enabled(it.originalClass) }
        for (listener in listeners) {
            val handler = CoroutineExceptionHandler { _, exception ->
                log().error("插件:${listener.originalClass.java.name}处理事件:${event.javaClass.name}失败", exception)
            }
            val job = executor.launch(handler, start = CoroutineStart.LAZY) {
                PluginRuntime.execute(listener.originalClass) {
                    withPluginHook(botApi, EventPluginExecutionHook(event, listener)) {
                        listener.publish(botApi, event)
                    }
                }
            }
            PluginRuntime.track(listener.originalClass, job)
            job.start()
        }
    }

    /**
     * 帮助事件注册
     */
    private fun registerHelp(pluginList: List<PluginInfo>) {
        registerEvent(EventPluginRegister(HelpEvent::class, PluginHelp(pluginList), PluginHelp::class))
    }
}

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
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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
     * 处理事件
     */
    fun <T : Plugin.Listener.Event> publishEvent(botApi: BotApi, event: T) {
        SystemEvents.publish(PluginPublishedEvent(event, botApi))
        eventPlugins[event::class]?.filter { PluginRuntime.enabled(it.originalClass) }?.forEach {
            val job = executor.launch(start = CoroutineStart.LAZY) {
                PluginRuntime.execute(it.originalClass) {
                    withPluginHook(botApi, EventPluginExecutionHook(event, it)) {
                        it.publish(botApi, event)
                    }
                }
            }
            PluginRuntime.track(it.originalClass, job)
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

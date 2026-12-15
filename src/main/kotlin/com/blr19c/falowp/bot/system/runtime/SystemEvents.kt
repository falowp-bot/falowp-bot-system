package com.blr19c.falowp.bot.system.runtime

import com.blr19c.falowp.bot.system.adapter.AdapterRuntimeInfo
import com.blr19c.falowp.bot.system.api.BotApi
import com.blr19c.falowp.bot.system.api.ReceiveMessage
import com.blr19c.falowp.bot.system.plugin.Plugin
import com.blr19c.falowp.bot.system.plugin.PluginRuntimeInfo
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * 系统运行事件
 * 仅在进程内传递,对外的数据转换和授权由接入插件处理
 */
interface SystemEvent

data class MessageReceivedEvent(val message: ReceiveMessage, val botApi: BotApi) : SystemEvent
data class PluginPublishedEvent(val event: Plugin.Listener.Event, val botApi: BotApi) : SystemEvent
data class PluginStateEvent(val info: PluginRuntimeInfo) : SystemEvent
data class AdapterStateEvent(val info: AdapterRuntimeInfo) : SystemEvent
data class ConfigChangedEvent(val key: String) : SystemEvent

/**
 * 系统事件记录
 */
data class SystemEventRecord(val sequence: Long, val timestamp: Long, val event: SystemEvent)

/**
 * 系统事件订阅
 */
object SystemEvents {
    private val sequence = AtomicLong()
    private val events = MutableSharedFlow<SystemEventRecord>(
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    /**
     * 订阅后续事件,慢消费者可能丢失通知
     */
    fun events(): SharedFlow<SystemEventRecord> = events.asSharedFlow()

    /**
     * 用于判断是否需要补充可选事件信息，不影响事件发布
     */
    internal fun hasSubscribers(): Boolean = events.subscriptionCount.value > 0

    /**
     * 发布事件,不阻塞业务执行
     */
    fun publish(event: SystemEvent) {
        events.tryEmit(SystemEventRecord(sequence.incrementAndGet(), System.currentTimeMillis(), event))
    }
}

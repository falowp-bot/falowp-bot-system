package com.blr19c.falowp.bot.system.api

import com.blr19c.falowp.bot.system.Log
import com.blr19c.falowp.bot.system.plugin.Plugin
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import com.blr19c.falowp.bot.system.plugin.event.EventBotApi
import com.blr19c.falowp.bot.system.plugin.event.EventManager
import com.blr19c.falowp.bot.system.plugin.event.eventBotApi
import kotlinx.coroutines.CoroutineScope
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import kotlin.coroutines.CoroutineContext
import kotlin.reflect.KClass

/**
 * 机器人Api
 */
abstract class BotApi(val receiveMessage: ReceiveMessage, val originalClass: KClass<*>) : Log, CoroutineScope {

    /**
     * 插件管理的异步任务上下文
     * launch/async启动独立后台任务,随插件停用而取消,不绑定单次消息或能力调用
     */
    override val coroutineContext: CoroutineContext
        get() = PluginRuntime.coroutineContext(originalClass)

    override fun Log.log(): Logger {
        return LoggerFactory.getLogger(originalClass.java)
    }

    /**
     * 发布事件
     */
    suspend fun <T : Plugin.Listener.Event> publishEvent(event: T) {
        var api = this
        if (api !is EventBotApi) api = api.eventBotApi(event, receiveMessage.adapter)
        log().info("发布事件:{}", event.javaClass.name)
        EventManager.publishEvent(api, event)
    }

    /**
     * 发送群聊消息
     * @param sendMessageChain 需要发送的消息链
     * @param reference 是否引用原消息
     * @param forward 是否以转发形式发送
     */
    abstract suspend fun sendGroup(
        vararg sendMessageChain: SendMessageChain,
        sourceId: String = receiveMessage.source.id,
        reference: Boolean = false,
        forward: Boolean = false
    )

    /**
     * 发送给所有群聊
     * @param sendMessageChain 需要发送的消息链
     * @param reference 是否引用原消息
     * @param forward 是否以转发形式发送
     */
    abstract suspend fun sendAllGroup(
        vararg sendMessageChain: SendMessageChain,
        reference: Boolean = false,
        forward: Boolean = false
    )

    /**
     * 发送私聊消息
     * @param sendMessageChain 需要发送的消息链
     * @param reference 是否引用原消息
     */
    abstract suspend fun sendPrivate(
        vararg sendMessageChain: SendMessageChain,
        sourceId: String = receiveMessage.source.id,
        reference: Boolean = false,
        forward: Boolean = false
    )

    /**
     * 仅在文案非空时发送文字回复
     */
    suspend fun sendReplyIfNotBlank(text: String, reference: Boolean = false) {
        if (text.isNotBlank()) sendReply(text, reference = reference)
    }

    /**
     * 发送回复消息(仅在回复消息时使用，不区分群聊与私聊)
     * @param sendMessage 需要发送的消息
     * @param reference 是否引用原消息
     */
    open suspend fun sendReply(
        vararg sendMessage: String,
        reference: Boolean = false,
        forward: Boolean = false
    ) {
        sendReply(
            *sendMessage.map { SendMessage.builder(it).build() }.toTypedArray(),
            reference = reference,
            forward = forward
        )
    }


    /**
     * 发送回复消息(仅在回复消息时使用，不区分群聊与私聊)
     * @param sendMessageChain 需要发送的消息链
     * @param reference 是否引用原消息
     */
    open suspend fun sendReply(
        vararg sendMessageChain: SendMessageChain,
        reference: Boolean = false,
        forward: Boolean = false
    ) {
        if (receiveMessage.group()) return sendGroup(*sendMessageChain, reference = reference, forward = forward)
        if (receiveMessage.private()) return sendPrivate(*sendMessageChain, reference = reference, forward = forward)
        throw IllegalStateException("未知的消息类型")
    }

    /**
     * 在当前机器人上下文中构建消息。适配器 DSL 可以校验会话，消息链本身不持有机器人实例
     */
    inline fun buildMessage(block: SendMessage.Builder.() -> Unit): SendMessageChain =
        SendMessage.Builder(this).apply(block).build()

    /**
     * 构建并回复当前会话，引用与转发参数沿用消息链发送流程
     */
    @Suppress("unused")
    suspend inline fun sendReply(
        reference: Boolean = false,
        forward: Boolean = false,
        block: SendMessage.Builder.() -> Unit
    ) = sendReply(buildMessage(block), reference = reference, forward = forward)

    /**
     * 构建并发送一条群聊消息
     */
    suspend inline fun sendGroup(
        sourceId: String = receiveMessage.source.id,
        reference: Boolean = false,
        forward: Boolean = false,
        block: SendMessage.Builder.() -> Unit
    ) = sendGroup(buildMessage(block), sourceId = sourceId, reference = reference, forward = forward)

    /**
     * 构建并发送一条私聊消息
     */
    suspend inline fun sendPrivate(
        sourceId: String = receiveMessage.source.id,
        reference: Boolean = false,
        forward: Boolean = false,
        block: SendMessage.Builder.() -> Unit
    ) = sendPrivate(buildMessage(block), sourceId = sourceId, reference = reference, forward = forward)

    /**
     * 构建一次消息链，交由适配器向所有群发送
     */
    @Suppress("unused")
    suspend inline fun sendAllGroup(
        reference: Boolean = false,
        forward: Boolean = false,
        block: SendMessage.Builder.() -> Unit
    ) = sendAllGroup(buildMessage(block), reference = reference, forward = forward)

    /**
     * 获取机器人自身信息
     */
    abstract suspend fun self(): BotSelf
}
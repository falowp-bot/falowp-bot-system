package com.blr19c.falowp.bot.system.plugin

import com.blr19c.falowp.bot.system.api.BotApi
import com.blr19c.falowp.bot.system.api.BotSelf
import com.blr19c.falowp.bot.system.api.SendMessageChain
import kotlin.reflect.KClass

/**
 * 指定插件归属的BotApi,保留原机器人的消息和发送行为
 */
internal class OwnedBotApi(
    val delegateBotApi: BotApi,
    originalClass: KClass<*>
) : BotApi(delegateBotApi.receiveMessage, originalClass) {

    /**
     * 发送群聊消息
     */
    override suspend fun sendGroup(
        vararg sendMessageChain: SendMessageChain,
        sourceId: String,
        reference: Boolean,
        forward: Boolean
    ) {
        delegateBotApi.sendGroup(*sendMessageChain, sourceId = sourceId, reference = reference, forward = forward)
    }

    /**
     * 发送所有群聊消息
     */
    override suspend fun sendAllGroup(vararg sendMessageChain: SendMessageChain, reference: Boolean, forward: Boolean) {
        delegateBotApi.sendAllGroup(*sendMessageChain, reference = reference, forward = forward)
    }

    /**
     * 发送私聊消息
     */
    override suspend fun sendPrivate(
        vararg sendMessageChain: SendMessageChain,
        sourceId: String,
        reference: Boolean,
        forward: Boolean,
    ) {
        delegateBotApi.sendPrivate(*sendMessageChain, sourceId = sourceId, reference = reference, forward = forward)
    }

    /**
     * 发送文本回复
     */
    override suspend fun sendReply(vararg sendMessage: String, reference: Boolean, forward: Boolean) {
        delegateBotApi.sendReply(*sendMessage, reference = reference, forward = forward)
    }

    /**
     * 发送消息链回复
     */
    override suspend fun sendReply(vararg sendMessageChain: SendMessageChain, reference: Boolean, forward: Boolean) {
        delegateBotApi.sendReply(*sendMessageChain, reference = reference, forward = forward)
    }

    /**
     * 获取机器人自身信息
     */
    override suspend fun self(): BotSelf {
        return delegateBotApi.self()
    }
}

/**
 * 切换插件归属,复用原有发送链路
 */
internal fun BotApi.withOwner(originalClass: KClass<*>): BotApi {
    if (this.originalClass == originalClass) return this
    val delegate = if (this is OwnedBotApi) delegateBotApi else this
    return OwnedBotApi(delegate, originalClass)
}

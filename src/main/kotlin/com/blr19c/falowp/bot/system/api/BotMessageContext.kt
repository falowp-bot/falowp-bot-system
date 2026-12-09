package com.blr19c.falowp.bot.system.api

/**
 * 主动调用消息插件时指定的用户和会话信息,权限由调用上下文提供
 */
data class BotMessageContext(
    val userId: String,
    val sourceType: SourceTypeEnum,
    val nickname: String = "",
    val text: String = "",
) {
    init {
        require(userId.isNotBlank()) { "用户ID不能为空" }
        require(sourceType == SourceTypeEnum.GROUP || sourceType == SourceTypeEnum.PRIVATE) { "仅支持群聊和私聊上下文" }
    }

    internal fun bind(bot: BotApi, target: BotTarget, auth: ApiAuth): BotApi {
        val message = bot.receiveMessage.copy(
            messageType = MessageTypeEnum.MESSAGE,
            content = ReceiveMessage.Content.empty().copy(message = text),
            sender = ReceiveMessage.User.empty().copy(id = userId, nickname = nickname, auth = auth),
            source = ReceiveMessage.Source(target.sourceId, sourceType)
        )
        return object : BotApi(message, bot.originalClass) {
            override suspend fun self(): BotSelf = bot.self()

            override suspend fun sendGroup(
                vararg sendMessageChain: SendMessageChain,
                sourceId: String,
                reference: Boolean,
                forward: Boolean
            ) {
                bot.sendGroup(*sendMessageChain, sourceId = sourceId, reference = reference, forward = forward)
            }

            override suspend fun sendPrivate(
                vararg sendMessageChain: SendMessageChain,
                sourceId: String,
                reference: Boolean,
                forward: Boolean
            ) {
                bot.sendPrivate(*sendMessageChain, sourceId = sourceId, reference = reference, forward = forward)
            }

            override suspend fun sendAllGroup(
                vararg sendMessageChain: SendMessageChain,
                reference: Boolean,
                forward: Boolean
            ) {
                bot.sendAllGroup(*sendMessageChain, reference = reference, forward = forward)
            }
        }
    }
}

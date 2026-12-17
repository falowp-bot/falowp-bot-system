package com.blr19c.falowp.bot.system.capability.core

import com.blr19c.falowp.bot.system.adapter.AdapterApplication
import com.blr19c.falowp.bot.system.api.*
import com.blr19c.falowp.bot.system.plugin.withOwner
import kotlin.reflect.KClass

/**
 * 能力调用上下文
 *
 * @param callerId 调用来源标识(应包含平台和会话范围),用于记录归属
 * @param auth 本次调用的基础权限上限,扩展授权只能收窄
 * @param capabilities 可调用的能力,null表示不限制
 * @param botApi 当前机器人,不涉及消息时可以不指定
 * @param message 主动调用消息插件时指定的用户和会话信息
 * @param target 明确的机器人调用目标,指定后忽略botApi,消息上下文仅使用message
 * @param identity 可信入口确认的执行身份,不能由模型或请求参数自行指定
 * @param allowedTargets 允许操作的机器人目标,null不限制,空集合不允许操作机器人目标
 * @param authorizers 必须通过的授权提供方,缺失或停用时拒绝执行
 */
data class CapabilityContext(
    val callerId: String,
    val auth: ApiAuth = ApiAuth.ORDINARY_MEMBER,
    val capabilities: Set<String>? = null,
    val botApi: BotApi? = null,
    val target: BotTarget? = null,
    val message: BotMessageContext? = null,
    val identity: CapabilityIdentity = identity(callerId, botApi),
    val allowedTargets: Set<BotTarget>? = null,
    val authorizers: Set<String> = CapabilityAuthorization.providerIds(),
) {
    init {
        require(message == null || target != null) { "消息上下文必须指定调用目标" }
        require(callerId.isNotBlank()) { "调用人标识不能为空" }
    }

    /**
     * 检查是否允许调用
     */
    fun allows(info: CapabilityInfo): Boolean {
        return auth.code >= info.auth.code && capabilities?.contains(info.id) != false
    }

    /**
     * 获取收到消息时的原始机器人,指定target时应使用resolveBotApi
     */
    fun requireBotApi(): BotApi {
        check(target == null) { "指定调用目标时请使用resolveBotApi" }
        return botApi ?: throw IllegalStateException("当前调用没有指定机器人")
    }

    /**
     * 按target优先规则获取机器人,统一绑定调用插件归属
     */
    suspend fun resolveBotApi(originalClass: KClass<*>): BotApi {
        checkTarget()
        val bot = if (target != null) AdapterApplication.resolveBot(target, originalClass, message, auth)
        else requireBotApi()
        return bot.withOwner(originalClass)
    }

    /**
     * 解析只依赖会话的能力。服务可显式选择目标,用户调用仍需校验消息发送者
     */
    @Suppress("unused")
    suspend fun resolveConversationBotApi(originalClass: KClass<*>): BotApi {
        if (identity.type != CapabilityIdentity.Type.SERVICE || message != null || target == null) {
            return resolveMessageBotApi(originalClass)
        }
        val bot = resolveBotApi(originalClass)
        (val id, val type) = bot.receiveMessage.source
        require(id == target.sourceId && (type == SourceTypeEnum.GROUP || type == SourceTypeEnum.PRIVATE)) {
            "机器人返回的会话与调用目标不符"
        }
        return bot
    }

    /**
     * 获取消息能力使用的机器人,回复和插件调用共用身份与会话校验
     */
    suspend fun resolveMessageBotApi(originalClass: KClass<*>): BotApi {
        require(target == null || message != null) { "指定调用目标时必须同时指定用户和会话上下文" }
        val bot = resolveBotApi(originalClass)
        (val sender, val source) = bot.receiveMessage
        require(sender.id.isNotBlank() && source.id.isNotBlank() &&
                source.type in setOf(SourceTypeEnum.GROUP, SourceTypeEnum.PRIVATE)) {
            "消息能力必须指定用户和群聊或私聊上下文"
        }
        if (identity.type == CapabilityIdentity.Type.USER && identity.id != sender.id) {
            throw SecurityException("消息发送人与调用身份不一致")
        }
        return bot
    }

    /**
     * 保存定时调用所需身份和目标,不持有机器人实例或原消息资源
     * 从收到的消息提取用户和会话,不复制文本、附件和引用
     * 显式传入的message作为调用参数保留
     */
    internal fun snapshotForTask(): CapabilityContext {
        val context = CapabilityAuthorization.prepare(this)
        if (target != null || botApi == null) {
            return context.copy(botApi = null)
        }
        (val sender, val source) = botApi.receiveMessage
        val savedTarget = AdapterApplication.targetOf(botApi.receiveMessage)
        val savedMessage = if (sender.id.isNotBlank()
            && source.type in setOf(SourceTypeEnum.GROUP, SourceTypeEnum.PRIVATE)
        ) {
            BotMessageContext(sender.id, source.type, sender.nickname)
        } else null
        return context.copy(botApi = null, target = savedTarget, message = savedMessage)
    }

    /**
     * 检查实际操作目标,接收人来自业务参数时须传入sourceId
     */
    fun checkTarget(sourceId: String? = null) {
        val allowed = allowedTargets ?: return
        val selected = target ?: botApi?.receiveMessage?.let(AdapterApplication::targetOf)
        if (selected == null) {
            if (sourceId != null) throw SecurityException("缺少明确的机器人目标")
            return
        }
        val actual = if (sourceId == null) selected else selected.copy(sourceId = sourceId)
        if (actual !in allowed) throw SecurityException("机器人目标不在允许范围内")
    }

    companion object {
        /**
         * 兼容现有可信调用入口,消息身份仅取自实际BotApi,不取自代执行参数
         */
        private fun identity(callerId: String, botApi: BotApi?): CapabilityIdentity {
            val received = botApi?.receiveMessage
            return if (received != null && received.sender.id.isNotBlank() && received.adapter.id.isNotBlank()) {
                CapabilityIdentity(received.sender.id, CapabilityIdentity.Type.USER, received.adapter.id)
            } else CapabilityIdentity(callerId, CapabilityIdentity.Type.SERVICE)
        }
    }

}

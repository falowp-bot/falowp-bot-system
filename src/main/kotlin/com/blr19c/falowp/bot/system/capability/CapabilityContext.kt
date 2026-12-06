package com.blr19c.falowp.bot.system.capability

import com.blr19c.falowp.bot.system.adapter.AdapterApplication
import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.api.BotApi
import com.blr19c.falowp.bot.system.api.BotMessageContext
import com.blr19c.falowp.bot.system.api.BotTarget
import kotlin.reflect.KClass

/**
 * 能力调用上下文
 *
 * @param callerId 调用人标识(应包含平台和会话范围)
 * @param auth 调用人权限
 * @param capabilities 可调用的能力,null表示不限制
 * @param botApi 当前机器人,不涉及消息时可以不指定
 * @param message 主动调用消息插件时指定的用户和会话信息
 * @param target 明确的机器人调用目标,指定后优先于botApi
 */
data class CapabilityContext(
    val callerId: String,
    val auth: ApiAuth = ApiAuth.ORDINARY_MEMBER,
    val capabilities: Set<String>? = null,
    val botApi: BotApi? = null,
    val target: BotTarget? = null,
    val message: BotMessageContext? = null,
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
     * 获取当前机器人
     */
    fun requireBotApi(): BotApi {
        return botApi ?: throw IllegalStateException("当前调用没有指定机器人")
    }

    /**
     * 获取明确指定的机器人,不依赖收到消息
     */
    suspend fun resolveBotApi(originalClass: KClass<*>): BotApi {
        if (target != null) return AdapterApplication.resolveBot(target, originalClass, message, auth)
        return requireBotApi()
    }

}

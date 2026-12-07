package com.blr19c.falowp.bot.system.capability

import com.blr19c.falowp.bot.system.plugin.PluginRegister
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import kotlin.reflect.KClass
import tools.jackson.databind.JsonNode

/**
 * 能力注册器
 * block及其结构化子协程属于本次调用,BotApi启动的后台任务属于插件生命周期
 */
class CapabilityRegister(
    val info: CapabilityInfo,
    val block: suspend CapabilityContext.(JsonNode) -> JsonNode,
    override val originalClass: KClass<*> = PluginRuntime.currentOwner() ?: block::class,
) : PluginRegister() {
    override val pluginId: String = info.id

    init {
        require(info.id.matches(Regex("[a-zA-Z0-9_.-]{1,128}"))) { "无效的能力标识:${info.id}" }
        CapabilitySchema.check(info.inputSchema)
        CapabilitySchema.check(info.outputSchema)
    }

    /**
     * 注册能力
     */
    override fun register() {
        CapabilityManagement.register(this)
    }

    /**
     * 取消注册能力
     */
    override fun unregister() {
        CapabilityManagement.unregister(this)
    }
}

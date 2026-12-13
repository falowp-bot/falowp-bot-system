package com.blr19c.falowp.bot.system.capability.core

import com.blr19c.falowp.bot.system.capability.annotation.CapabilityCategory
import com.blr19c.falowp.bot.system.plugin.PluginRegister
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import tools.jackson.databind.JsonNode
import kotlin.reflect.KClass

/**
 * 能力注册器
 * block及其结构化子协程属于本次调用,BotApi启动的后台任务属于插件生命周期
 */
class CapabilityRegister(
    info: CapabilityInfo,
    val block: suspend CapabilityContext.(JsonNode) -> JsonNode,
    override val originalClass: KClass<*> = PluginRuntime.currentOwner() ?: block::class,
    /**
     * 当前上下文是否适合展示和发起调用,执行阶段仍由能力实现检查实际条件
     */
    val available: (CapabilityContext) -> Boolean = { true },
) : PluginRegister() {
    val info: CapabilityInfo = info.copy(
        pluginId = originalClass.java.name,
        category = info.category.trim().ifEmpty {
            originalClass.java.getAnnotation(CapabilityCategory::class.java)?.value.orEmpty().trim().ifEmpty { "其他扩展" }
        }
    )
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

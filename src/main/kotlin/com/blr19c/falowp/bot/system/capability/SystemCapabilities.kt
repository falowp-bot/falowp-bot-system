package com.blr19c.falowp.bot.system.capability

import com.blr19c.falowp.bot.system.capability.annotation.CapabilityCategory
import com.blr19c.falowp.bot.system.capability.core.annotatedCapabilities
import com.blr19c.falowp.bot.system.capability.extension.*
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import com.blr19c.falowp.bot.system.plugin.registerAll

/**
 * 系统能力统一注册入口
 */
@CapabilityCategory("系统管理")
object SystemCapabilities {
    /**
     * 注册系统能力,所有分组仍归属同一个生命周期
     */
    fun configure() = PluginRuntime.withOwner(SystemCapabilities::class) {
        listOf(
            StatusCapabilities, PluginCapabilities, AdapterCapabilities,
            MessageCapabilities, BotApiCapabilities, ConfigCapabilities, TaskCapabilities
        ).flatMap { annotatedCapabilities(it, SystemCapabilities::class) }.registerAll()
    }
}

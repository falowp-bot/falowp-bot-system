package com.blr19c.falowp.bot.system.plugin

import com.blr19c.falowp.bot.system.plugin.help.HelpName

/**
 * 插件信息
 */
data class PluginInfo(
    /**
     * 插件真实对象
     */
    val instance: Any,
    /**
     * 插件信息
     */
    val plugin: Plugin
) {
    internal val helpName = HelpName(plugin)

    internal val enabled: Boolean get() = plugin.enable && PluginRuntime.enabled(instance::class)

    companion object {
        /**
         * 创建空插件信息
         */
        fun empty(): PluginInfo {
            return PluginInfo(Any(), Plugin(name = ""))
        }
    }
}

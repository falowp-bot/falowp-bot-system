package com.blr19c.falowp.bot.system.capability.extension

import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.capability.annotation.Capability
import com.blr19c.falowp.bot.system.capability.annotation.CapabilityParam
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import com.blr19c.falowp.bot.system.plugin.PluginRuntimeInfo

/**
 * 插件生命周期能力
 */
internal object PluginCapabilities {
    /**
     * 插件运行状态
     */
    @Capability(
        id = "system.plugin.list", name = "插件运行状态",
        desc = "列出框架已登记的全部插件,包含名称、版本、说明、标签、生命周期状态、任务数量和最近错误,不要求插件提供消息入口",
        outputSchema = """
            {
              "type": "array",
              "items": {
                "type": "object",
                "properties": {
                  "name": {"type": "string", "description": "插件名称"},
                  "desc": {"type": "string", "description": "插件说明,可能包含HTML"},
                  "tag": {"type": "string", "description": "插件分类标签"},
                  "hidden": {"type": "boolean", "description": "是否在普通帮助中隐藏,管理目录仍列出"},
                  "id": {
                    "type": "string",
                    "description": "插件运行ID,用于system.plugin.enable"
                  },
                  "version": {"type": "string", "description": "所属模块版本,未声明时省略"},
                  "state": {
                    "type": "string",
                    "description": "运行状态:ENABLED、DISABLING、DISABLED、ENABLING、FAILED"
                  },
                  "running": {
                    "type": "integer",
                    "description": "框架跟踪的任务数量"
                  },
                  "error": {
                    "description": "最近的生命周期错误,无错误时为null"
                  }
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR, readOnly = true
    )
    fun list(): List<PluginRuntimeInfo> {
        return PluginRuntime.infos()
    }

    /**
     * 启停插件
     */
    @Capability(
        id = "system.plugin.enable", name = "启停插件",
        desc = "启停插件在框架中管理的消息、能力、Hook、事件、定时任务、HTTP接口及BotApi异步任务;停用时等待取消和生命周期清理完成",
        outputSchema = """
            {
              "type": "object",
              "properties": {
                "enabled": {
                  "type": "boolean",
                  "description": "本次启停操作完成后的启用状态"
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR
    )
    @CapabilityParam(name = "id", desc = "插件运行ID,来自system.plugin.list")
    @CapabilityParam(name = "enable", desc = "true启用,false停用")
    suspend fun enable(id: String, enable: Boolean): Map<String, Boolean> {
        if (enable) PluginRuntime.enable(id) else PluginRuntime.disable(id)
        return mapOf("enabled" to enable)
    }
}

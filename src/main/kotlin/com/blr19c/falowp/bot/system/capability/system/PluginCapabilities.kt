package com.blr19c.falowp.bot.system.capability.system

import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.capability.*
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import com.blr19c.falowp.bot.system.plugin.PluginRuntimeInfo

/**
 * 插件生命周期能力
 */
internal object PluginCapabilities {
    /**
     * 注册能力
     */
    fun configure() {
        capability<Map<String, Any?>, List<PluginRuntimeInfo>>(
            "system.plugin.list", "插件运行状态",
            "列出框架已登记的插件及生命周期状态、任务数量和最近错误",
            inputSchema = objectSchema,
            outputSchema = Json.readJsonNode("""
                {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "id": {"type": "string","description": "插件运行ID,用于system.plugin.enable"},
                      "state": {"type": "string","description": "运行状态:ENABLED、DISABLING、DISABLED、ENABLING、FAILED"},
                      "running": {"type": "integer","description": "框架跟踪的任务数量"},
                      "error": {"description": "最近的生命周期错误,无错误时为null"}
                    }
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR, readOnly = true
        ) {
            PluginRuntime.infos()
        }.register()

        capability<EnablePluginArgs, Map<String, Boolean>>(
            "system.plugin.enable", "启停插件",
            "启停插件在框架中管理的消息、能力、Hook、事件、定时任务、HTTP接口及BotApi异步任务;停用时等待取消和生命周期清理完成",
            inputSchema = schema("""
                {
                  "id": {"type": "string","description": "插件运行ID,来自system.plugin.list"},
                  "enable": {"type": "boolean","description": "true启用,false停用"}
                }
            """, "id", "enable"),
            outputSchema = Json.readJsonNode("""
                {
                  "type": "object",
                  "properties": {
                    "enabled": {"type": "boolean","description": "本次启停操作完成后的启用状态"}
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR
        ) { (id, enable) ->
            if (enable) PluginRuntime.enable(id) else PluginRuntime.disable(id)
            mapOf("enabled" to enable)
        }.register()
    }

    /**
     * 启停插件参数
     */
    data class EnablePluginArgs(val id: String, val enable: Boolean)
}

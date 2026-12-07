package com.blr19c.falowp.bot.system.capability

import com.blr19c.falowp.bot.system.adapter.AdapterApplication
import com.blr19c.falowp.bot.system.adapter.AdapterRuntime
import com.blr19c.falowp.bot.system.adapter.AdapterState
import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.capability.system.*
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.plugin.PluginManagement
import com.blr19c.falowp.bot.system.plugin.PluginRuntime

/**
 * 系统能力统一注册入口
 */
object SystemCapabilities {
    /**
     * 注册系统能力,所有分组仍归属同一个生命周期
     */
    fun configure() = PluginRuntime.withOwner(SystemCapabilities::class) {
        capability<Map<String, Any?>, Map<String, Any>>(
            "system.status", "系统状态",
            "查询适配器注册状态、消息注册器数量和当前调用者可调用的能力数量",
            inputSchema = objectSchema,
            outputSchema = Json.readJsonNode("""
                {
                  "type": "object",
                  "properties": {
                    "adaptersReady": {"type": "boolean","description": "初始化完成且所有适配器完成注册,不代表平台账号在线"},
                    "messagePluginCount": {"type": "integer","description": "已注册的消息处理器数量,包含停用项"},
                    "capabilityCount": {"type": "integer","description": "当前调用者可调用的能力数量"}
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR, readOnly = true
        ) {
            mapOf(
                "adaptersReady" to (AdapterApplication.isLoadingCompleted() && AdapterRuntime.infos().all { it.state == AdapterState.RUNNING }),
                "messagePluginCount" to PluginManagement.messagePluginInfos().size,
                "capabilityCount" to CapabilityManagement.infos(this).size
            )
        }.register()
        MessageCapabilities.configure()
        ConfigCapabilities.configure()
        PluginCapabilities.configure()
        AdapterCapabilities.configure()
        TaskCapabilities.configure()
    }
}

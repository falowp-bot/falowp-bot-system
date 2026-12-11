package com.blr19c.falowp.bot.system.capability.extension

import com.blr19c.falowp.bot.system.adapter.AdapterApplication
import com.blr19c.falowp.bot.system.adapter.AdapterRuntime
import com.blr19c.falowp.bot.system.adapter.AdapterState
import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.capability.annotation.Capability
import com.blr19c.falowp.bot.system.capability.core.CapabilityContext
import com.blr19c.falowp.bot.system.capability.core.CapabilityManagement
import com.blr19c.falowp.bot.system.plugin.PluginManagement

/**
 * 系统状态能力
 */
internal object StatusCapabilities {
    /**
     * 汇总当前系统状态
     */
    @Capability(
        id = "system.status", name = "系统状态",
        desc = "查询适配器注册状态、消息注册器数量和当前调用者可调用的能力数量",
        outputSchema = """
            {
              "type": "object",
              "properties": {
                "adaptersReady": {"type": "boolean","description": "初始化完成且所有适配器完成注册,不代表平台账号在线"},
                "messagePluginCount": {"type": "integer","description": "已注册的消息处理器数量,包含停用项"},
                "capabilityCount": {"type": "integer","description": "当前调用者可调用的能力数量"}
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR, readOnly = true
    )
    fun CapabilityContext.status(): Map<String, Any> = mapOf(
        "adaptersReady" to (AdapterApplication.isLoadingCompleted() && AdapterRuntime.infos()
            .all { it.state == AdapterState.RUNNING }),
        "messagePluginCount" to PluginManagement.messagePluginInfos().size,
        "capabilityCount" to CapabilityManagement.infos(this).size
    )
}

package com.blr19c.falowp.bot.system.capability.extension

import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.capability.annotation.Capability
import com.blr19c.falowp.bot.system.capability.annotation.CapabilityParam
import com.blr19c.falowp.bot.system.plugin.PluginManagement

/**
 * 消息能力
 */
internal object MessageCapabilities {
    /**
     * 消息插件列表
     */
    @Capability(
        id = "system.message.list", name = "消息插件列表",
        desc = "列出消息处理器及其启用状态，可用返回的 id 直接调用或启停对应的消息入口",
        outputSchema = """
            {
              "type": "array",
              "items": {
                "type": "object",
                "properties": {
                  "id": {
                    "type": "string",
                    "description": "消息入口 ID"
                  },
                  "name": {
                    "type": "string",
                    "description": "插件名称"
                  },
                  "desc": {
                    "type": "string",
                    "description": "插件描述"
                  },
                  "enabled": {
                    "type": "boolean",
                    "description": "消息注册器和所属插件是否均启用"
                  },
                  "regex": {
                    "description": "正则表达式，未设置时为 null"
                  },
                  "auth": {
                    "description": "权限枚举名称，未限制时为 null"
                  },
                  "adapterId": {
                    "description": "消息适配器匹配标识，未限制时为 null"
                  }
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR, readOnly = true
    )
    fun list(): List<Map<String, Any?>> {
        return PluginManagement.messagePluginInfos()
            .map { [pluginId, _, match, _, _, pluginName, pluginDesc, _, pluginEnable] ->
                mapOf(
                    "id" to pluginId, "name" to pluginName, "desc" to pluginDesc,
                    "enabled" to pluginEnable, "regex" to match.regex?.pattern,
                    "auth" to match.auth, "adapterId" to match.adapterId
                )
            }
    }

    /**
     * 启停消息插件
     */
    @Capability(
        id = "system.message.enable", name = "启停消息插件",
        desc = "启用或停用指定消息入口的消息触发和直接调用，不影响正在处理的消息或插件的其他功能",
        outputSchema = """
            {
              "type": "object",
              "properties": {
                "enabled": {
                  "type": "boolean",
                  "description": "本次设置的消息入口开关，所属插件停用时仍不可执行"
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR
    )
    @CapabilityParam(name = "pluginId", desc = "消息入口 ID，来自 system.message.list")
    @CapabilityParam(name = "enable", desc = "传入 true 启用，传入 false 停用")
    fun enable(pluginId: String, enable: Boolean): Map<String, Boolean> {
        PluginManagement.enableMessage(pluginId, enable)
        return mapOf("enabled" to enable)
    }

}

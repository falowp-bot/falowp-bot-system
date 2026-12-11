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
        desc = "列出已注册的消息处理器及启用状态,返回的id用于直接调用和控制消息入口",
        outputSchema = """
            {
              "type": "array",
              "items": {
                "type": "object",
                "properties": {
                  "id": {
                    "type": "string",
                    "description": "消息注册器ID"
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
                    "description": "正则表达式,未设置时为null"
                  },
                  "auth": {
                    "description": "权限枚举名称,未限制时为null"
                  },
                  "adapterId": {
                    "description": "消息适配器匹配标识,未限制时为null"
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
        desc = "控制指定消息注册器的消息触发和直接调用,不取消已运行的处理,不启停整个插件",
        outputSchema = """
            {
              "type": "object",
              "properties": {
                "enabled": {
                  "type": "boolean",
                  "description": "本次设置的消息入口开关,所属插件停用时仍不可执行"
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR
    )
    @CapabilityParam(name = "pluginId", desc = "消息注册器ID,来自system.message.list")
    @CapabilityParam(name = "enable", desc = "true启用,false停用")
    fun enable(pluginId: String, enable: Boolean): Map<String, Boolean> {
        PluginManagement.enableMessage(pluginId, enable)
        return mapOf("enabled" to enable)
    }

}

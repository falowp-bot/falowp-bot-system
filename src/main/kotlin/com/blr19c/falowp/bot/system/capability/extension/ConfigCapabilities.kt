package com.blr19c.falowp.bot.system.capability.extension

import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.capability.annotation.Capability
import com.blr19c.falowp.bot.system.capability.annotation.CapabilityParam
import com.blr19c.falowp.bot.system.config
import com.blr19c.falowp.bot.system.updateConfig
import tools.jackson.databind.JsonNode

/**
 * 配置能力
 */
internal object ConfigCapabilities {
    /**
     * 读取配置
     */
    @Capability(
        id = "system.config.get", name = "读取配置",
        desc = "按完整路径读取当前生效的配置值，包括运行时覆盖。管理员可读取凭据等敏感配置",
        outputSchema = """
            {
              "description": "指定路径当前生效的配置值，类型由配置内容决定"
            }
        """,
        auth = ApiAuth.ADMINISTRATOR, readOnly = true
    )
    @CapabilityParam(name = "key", desc = "以点分隔的完整配置路径")
    fun get(key: String): JsonNode {
        require(key.split('.').all { it.isNotBlank() }) { "配置路径不能为空" }
        return config(key).toJsonNode()
    }

    /**
     * 修改运行时配置
     */
    @Capability(
        id = "system.config.update", name = "修改运行时配置",
        desc = "临时修改内存中的配置，重启后恢复文件配置。将 value 设为 null 可清除该路径的覆盖。新值何时生效取决于组件读取配置的方式",
        inputSchema = """
            {
              "type": "object",
              "properties": {
                "key": {
                  "type": "string",
                  "description": "以点分隔的完整配置路径"
                },
                "value": {
                  "description": "临时配置值，传入 null 清除该路径的覆盖"
                }
              },
              "required": [
                "key",
                "value"
              ],
              "additionalProperties": false
            }
        """,
        outputSchema = """
            {
              "type": "object",
              "properties": {
                "updated": {
                  "type": "boolean",
                  "description": "运行时配置更新操作已完成"
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR
    )
    @CapabilityParam(name = "key", desc = "以点分隔的完整配置路径")
    @CapabilityParam(name = "value", desc = "临时配置值，传入 null 清除该路径的覆盖")
    fun update(key: String, value: JsonNode?): Map<String, Boolean> {
        updateConfig(key, value)
        return mapOf("updated" to true)
    }
}

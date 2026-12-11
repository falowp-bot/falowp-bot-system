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
        desc = "读取完整配置路径当前生效的值,包含运行时覆盖;管理员可读取包括凭据在内的配置",
        outputSchema = """
            {
              "description": "指定路径当前生效的配置值,类型由配置内容决定"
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
        desc = "修改内存中的配置覆盖,不写入文件;value为null时清除该路径的覆盖;组件是否立即使用新值取决于其读取方式,重启后恢复文件配置",
        inputSchema = """
            {
              "type": "object",
              "properties": {
                "key": {
                  "type": "string",
                  "description": "以点分隔的完整配置路径"
                },
                "value": {
                  "description": "运行时覆盖值,null清除该路径覆盖"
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
    @CapabilityParam(name = "value", desc = "运行时覆盖值,null清除该路径覆盖")
    fun update(key: String, value: JsonNode?): Map<String, Boolean> {
        updateConfig(key, value)
        return mapOf("updated" to true)
    }
}

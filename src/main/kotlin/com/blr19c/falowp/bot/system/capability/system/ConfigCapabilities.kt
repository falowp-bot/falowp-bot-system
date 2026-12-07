package com.blr19c.falowp.bot.system.capability.system

import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.capability.*
import com.blr19c.falowp.bot.system.config
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.updateConfig
import tools.jackson.databind.JsonNode

/**
 * 配置能力
 */
internal object ConfigCapabilities {
    /**
     * 注册能力
     */
    fun configure() {
        capability<ConfigArgs, Any>(
            "system.config.get", "读取配置",
            "读取完整配置路径当前生效的值,包含运行时覆盖;管理员可读取包括凭据在内的配置",
            inputSchema = schema("""
                {
                  "key": {"type": "string","description": "以点分隔的完整配置路径"}
                }
            """, "key"),
            outputSchema = Json.readJsonNode("""
                {"description": "指定路径当前生效的配置值,类型由配置内容决定"}
            """),
            auth = ApiAuth.ADMINISTRATOR, readOnly = true
        ) { (key) ->
            require(key.split('.').all { it.isNotBlank() }) { "配置路径不能为空" }
            config(key).toJsonNode()
        }.register()

        capability<UpdateConfigArgs, Map<String, Boolean>>(
            "system.config.update", "修改运行时配置",
            "修改内存中的配置覆盖,不写入文件;value为null时清除该路径的覆盖;组件是否立即使用新值取决于其读取方式,重启后恢复文件配置",
            inputSchema = schema("""
                {
                  "key": {"type": "string","description": "以点分隔的完整配置路径"},
                  "value": {"description": "运行时覆盖值,null清除该路径覆盖"}
                }
            """, "key", "value"),
            outputSchema = Json.readJsonNode("""
                {
                  "type": "object",
                  "properties": {
                    "updated": {"type": "boolean","description": "运行时配置更新操作已完成"}
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR
        ) { (key, value) ->
            updateConfig(key, value)
            mapOf("updated" to true)
        }.register()
    }

    /**
     * 读取配置参数
     */
    data class ConfigArgs(val key: String)

    /**
     * 更新配置参数
     */
    data class UpdateConfigArgs(val key: String, val value: JsonNode?)
}

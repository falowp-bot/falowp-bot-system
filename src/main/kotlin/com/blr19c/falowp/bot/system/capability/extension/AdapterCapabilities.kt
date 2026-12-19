package com.blr19c.falowp.bot.system.capability.extension

import com.blr19c.falowp.bot.system.adapter.AdapterApplication
import com.blr19c.falowp.bot.system.adapter.AdapterRuntime
import com.blr19c.falowp.bot.system.adapter.AdapterRuntimeInfo
import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.capability.annotation.Capability
import com.blr19c.falowp.bot.system.capability.annotation.CapabilityParam

/**
 * 适配器和机器人能力
 */
internal object AdapterCapabilities {
    /**
     * 协议适配器状态
     */
    @Capability(
        id = "system.adapter.list", name = "协议适配器状态",
        desc = "查看适配器版本、运行状态及是否支持停止和重启。RUNNING 仅表示已完成注册",
        outputSchema = """
            {
              "type": "array",
              "items": {
                "type": "object",
                "properties": {
                  "id": {
                    "type": "string",
                    "description": "适配器运行 ID，用于停止和重启"
                  },
                  "version": {"type": "string", "description": "所属模块版本，未声明时省略"},
                  "state": {
                    "type": "string",
                    "description": "运行状态可选值为 STARTING、RUNNING、STOPPING、STOPPED、FAILED。RUNNING 不代表平台在线"
                  },
                  "manageable": {
                    "type": "boolean",
                    "description": "是否支持停止和重启"
                  },
                  "error": {
                    "description": "最近的生命周期错误，无错误时为 null"
                  }
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR, readOnly = true
    )
    fun list(): List<AdapterRuntimeInfo> {
        return AdapterRuntime.infos()
    }

    /**
     * 机器人账号列表
     */
    @Capability(
        id = "system.bot.list", name = "机器人账号列表", category = "机器人",
        desc = "列出可选的适配器和机器人账号，平台在线状态和联系人可用性需另行确认",
        outputSchema = """
            {
              "type": "array",
              "items": {
                "type": "object",
                "properties": {
                  "adapterId": {
                    "type": "string",
                    "description": "选择机器人目标时使用的适配器 ID"
                  },
                  "botId": {
                    "type": "string",
                    "description": "机器人账号 ID"
                  },
                  "messageAdapterId": {
                    "type": "string",
                    "description": "消息匹配使用的适配器标识"
                  }
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR, readOnly = true
    )
    fun bots(): List<Map<String, String>> {
        return AdapterApplication.botInfos()
    }

    /**
     * 停止协议适配器
     */
    @Capability(
        id = "system.adapter.stop", name = "停止协议适配器",
        desc = "停止指定的适配器，要求适配器支持生命周期管理。可通过 system.adapter.list 获取 id",
        outputSchema = """
            {
              "type": "object",
              "properties": {
                "stopped": {
                  "type": "boolean",
                  "description": "适配器停止操作已完成"
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR
    )
    @CapabilityParam(name = "id", desc = "适配器运行 ID，来自 system.adapter.list")
    suspend fun stop(id: String): Map<String, Boolean> {
        AdapterRuntime.stop(id)
        return mapOf("stopped" to true)
    }

    /**
     * 重启协议适配器
     */
    @Capability(
        id = "system.adapter.restart", name = "重启协议适配器",
        desc = "重启支持生命周期管理的适配器，操作后可查询运行状态，确认是否已完成注册",
        outputSchema = """
            {
              "type": "object",
              "properties": {
                "started": {
                  "type": "boolean",
                  "description": "适配器启动方法已返回，实际状态请查询 system.adapter.list"
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR
    )
    @CapabilityParam(name = "id", desc = "适配器运行 ID，来自 system.adapter.list")
    suspend fun restart(id: String): Map<String, Boolean> {
        AdapterRuntime.restart(id)
        return mapOf("started" to true)
    }
}

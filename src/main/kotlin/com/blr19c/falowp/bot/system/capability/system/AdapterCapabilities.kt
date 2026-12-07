package com.blr19c.falowp.bot.system.capability.system

import com.blr19c.falowp.bot.system.adapter.AdapterApplication
import com.blr19c.falowp.bot.system.adapter.AdapterRuntime
import com.blr19c.falowp.bot.system.adapter.AdapterRuntimeInfo
import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.capability.*
import com.blr19c.falowp.bot.system.json.Json

/**
 * 适配器和机器人能力
 */
internal object AdapterCapabilities {
    /**
     * 注册能力
     */
    fun configure() {
        capability<Map<String, Any?>, List<AdapterRuntimeInfo>>(
            "system.adapter.list", "协议适配器状态",
            "列出协议适配器运行状态及是否支持停止和重启,RUNNING表示完成注册",
            inputSchema = objectSchema,
            outputSchema = Json.readJsonNode("""
                {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "id": {"type": "string","description": "适配器运行ID,用于停止和重启"},
                      "state": {"type": "string","description": "运行状态:STARTING、RUNNING、STOPPING、STOPPED、FAILED;RUNNING不代表平台在线"},
                      "manageable": {"type": "boolean","description": "是否支持停止和重启"},
                      "error": {"description": "最近的生命周期错误,无错误时为null"}
                    }
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR, readOnly = true
        ) {
            AdapterRuntime.infos()
        }.register()

        capability<Map<String, Any?>, List<Map<String, String>>>(
            "system.bot.list", "机器人账号列表",
            "列出可明确选择的适配器和机器人账号,不保证平台在线或目标联系人可用",
            inputSchema = objectSchema,
            outputSchema = Json.readJsonNode("""
                {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "adapterId": {"type": "string","description": "选择机器人目标时使用的适配器ID"},
                      "botId": {"type": "string","description": "机器人账号ID"},
                      "messageAdapterId": {"type": "string","description": "消息匹配使用的适配器标识"}
                    }
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR, readOnly = true
        ) {
            AdapterApplication.botInfos()
        }.register()

        capability<AdapterArgs, Map<String, Boolean>>(
            "system.adapter.stop", "停止协议适配器",
            "停止指定适配器,适配器必须支持生命周期管理;id来自system.adapter.list",
            inputSchema = schema("""
                {
                  "id": {"type": "string","description": "适配器运行ID,来自system.adapter.list"}
                }
            """, "id"),
            outputSchema = Json.readJsonNode("""
                {
                  "type": "object",
                  "properties": {
                    "stopped": {"type": "boolean","description": "适配器停止操作已完成"}
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR
        ) { args ->
            AdapterRuntime.stop(args.id)
            mapOf("stopped" to true)
        }.register()

        capability<AdapterArgs, Map<String, Boolean>>(
            "system.adapter.restart", "重启协议适配器",
            "停止并重新启动指定适配器,必须支持生命周期管理;返回后可查询运行状态确认注册是否完成",
            inputSchema = schema("""
                {
                  "id": {"type": "string","description": "适配器运行ID,来自system.adapter.list"}
                }
            """, "id"),
            outputSchema = Json.readJsonNode("""
                {
                  "type": "object",
                  "properties": {
                    "started": {"type": "boolean","description": "适配器启动方法已返回,实际状态请查询system.adapter.list"}
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR
        ) { args ->
            AdapterRuntime.restart(args.id)
            mapOf("started" to true)
        }.register()
    }

    /**
     * 协议适配器操作参数
     */
    data class AdapterArgs(val id: String)
}

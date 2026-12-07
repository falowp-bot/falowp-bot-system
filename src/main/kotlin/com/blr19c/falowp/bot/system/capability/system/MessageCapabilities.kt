package com.blr19c.falowp.bot.system.capability.system

import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.api.SendMessage
import com.blr19c.falowp.bot.system.capability.*
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.plugin.PluginManagement
import com.blr19c.falowp.bot.system.plugin.PluginManagement.invokeMessagePlugin

/**
 * 消息能力
 */
internal object MessageCapabilities {
    /**
     * 注册能力
     */
    fun configure() {
        capability<Map<String, Any?>, List<Map<String, Any?>>>(
            "system.message.list", "消息插件列表",
            "列出已注册的消息处理器及启用状态,返回的id用于直接调用和控制消息入口",
            inputSchema = objectSchema,
            outputSchema = Json.readJsonNode("""
                {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "id": {"type": "string","description": "消息注册器ID"},
                      "name": {"type": "string","description": "插件名称"},
                      "desc": {"type": "string","description": "插件描述"},
                      "enabled": {"type": "boolean","description": "消息注册器和所属插件是否均启用"},
                      "regex": {"description": "正则表达式,未设置时为null"},
                      "auth": {"description": "权限枚举名称,未限制时为null"},
                      "adapterId": {"description": "消息适配器匹配标识,未限制时为null"}
                    }
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR, readOnly = true
        ) {
            PluginManagement.messagePluginInfos().map { [pluginId, _, match, _, _, pluginName, pluginDesc, _, pluginEnable] ->
                mapOf(
                    "id" to pluginId, "name" to pluginName, "desc" to pluginDesc,
                    "enabled" to pluginEnable, "regex" to match.regex?.pattern,
                    "auth" to match.auth, "adapterId" to match.adapterId
                )
            }
        }.register()

        capability<MessagePluginArgs, Map<String, Boolean>>(
            "system.message.invoke", "调用消息插件",
            "按消息注册器ID直接调用,需要用户和会话上下文;args直接传给处理函数,不自动提取正则捕获组;仍检查权限和其他匹配条件,返回处理函数完成状态",
            inputSchema = schema("""
                {
                  "pluginId": {"type": "string","description": "消息注册器ID,来自system.message.list"},
                  "args": {
                    "type": "array",
                    "items": {"type": "string"},
                    "description": "按处理函数参数顺序传入,通常对应正则捕获组,默认空数组"
                  }
                }
            """, "pluginId"),
            outputSchema = Json.readJsonNode("""
                {
                  "type": "object",
                  "properties": {
                    "completed": {"type": "boolean","description": "消息处理函数已返回,不代表其启动的后台任务已结束"}
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR
        ) { (pluginId, args) ->
            resolveMessageBotApi(SystemCapabilities::class).invokeMessagePlugin(pluginId, args.toTypedArray())
            mapOf("completed" to true)
        }.register()

        capability<EnableMessageArgs, Map<String, Boolean>>(
            "system.message.enable", "启停消息插件",
            "控制指定消息注册器的消息触发和直接调用,不取消已运行的处理,不启停整个插件",
            inputSchema = schema("""
                {
                  "pluginId": {"type": "string","description": "消息注册器ID,来自system.message.list"},
                  "enable": {"type": "boolean","description": "true启用,false停用"}
                }
            """, "pluginId", "enable"),
            outputSchema = Json.readJsonNode("""
                {
                  "type": "object",
                  "properties": {
                    "enabled": {"type": "boolean","description": "本次设置的消息入口开关,所属插件停用时仍不可执行"}
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR
        ) { (pluginId, enable) ->
            PluginManagement.enableMessage(pluginId, enable)
            mapOf("enabled" to enable)
        }.register()

        capability<SendTextArgs, Map<String, Boolean>>(
            "system.message.send", "发送文本消息",
            "使用调用上下文选择的机器人发送文本;指定target时sourceId必须与target.sourceId一致",
            inputSchema = schema("""
                {
                  "sourceId": {"type": "string","description": "接收群或用户的ID,与group对应"},
                  "group": {"type": "boolean","description": "true发送群消息,false发送私聊消息"},
                  "text": {"type": "string","description": "非空消息文本"}
                }
            """, "sourceId", "group", "text"),
            outputSchema = Json.readJsonNode("""
                {
                  "type": "object",
                  "properties": {
                    "completed": {"type": "boolean","description": "发送接口已返回,不代表对方已收到或阅读"}
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR
        ) { (sourceId, group, text) ->
            require(sourceId.isNotBlank() && text.isNotBlank()) { "接收人和消息不能为空" }
            require(target == null || target.sourceId == sourceId) { "接收人与调用目标不一致" }
            checkTarget(sourceId)
            val bot = resolveBotApi(SystemCapabilities::class)
            val message = SendMessage.builder(text).build()
            if (group) bot.sendGroup(message, sourceId = sourceId)
            else bot.sendPrivate(message, sourceId = sourceId)
            mapOf("completed" to true)
        }.register()
    }

    /**
     * 调用消息插件参数
     */
    data class MessagePluginArgs(val pluginId: String, val args: List<String> = emptyList())

    /**
     * 启停消息插件参数
     */
    data class EnableMessageArgs(val pluginId: String, val enable: Boolean)

    /**
     * 发送文本参数
     */
    data class SendTextArgs(val sourceId: String, val group: Boolean, val text: String)
}

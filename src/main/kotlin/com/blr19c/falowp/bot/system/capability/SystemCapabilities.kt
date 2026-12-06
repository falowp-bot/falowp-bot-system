package com.blr19c.falowp.bot.system.capability

import com.blr19c.falowp.bot.system.adapter.AdapterApplication
import com.blr19c.falowp.bot.system.adapter.AdapterRuntime
import com.blr19c.falowp.bot.system.adapter.AdapterRuntimeInfo
import com.blr19c.falowp.bot.system.adapter.AdapterState
import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.api.SendMessage
import com.blr19c.falowp.bot.system.config
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.plugin.PluginManagement
import com.blr19c.falowp.bot.system.plugin.PluginManagement.invokeMessagePlugin
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import com.blr19c.falowp.bot.system.plugin.PluginRuntimeInfo
import com.blr19c.falowp.bot.system.plugin.task.TaskPluginRegister
import com.blr19c.falowp.bot.system.scheduling.Scheduling
import com.blr19c.falowp.bot.system.scheduling.SchedulingTaskInfo
import com.blr19c.falowp.bot.system.scheduling.cron.CronTrigger
import com.blr19c.falowp.bot.system.scheduling.cron.TriggerContext
import com.blr19c.falowp.bot.system.updateConfig
import tools.jackson.databind.JsonNode

/**
 * 系统能力
 */
object SystemCapabilities {
    private val objectSchema = Json.readJsonNode("""{"type":"object"}""")
    private val arraySchema = Json.readJsonNode("""{"type":"array"}""")

    /**
     * 注册系统能力
     */
    fun configure() = PluginRuntime.withOwner(SystemCapabilities::class) {
        capability<Map<String, Any?>, Map<String, Any>>(
            "system.status", "系统状态", inputSchema = objectSchema, outputSchema = objectSchema,
            auth = ApiAuth.ADMINISTRATOR, readOnly = true
        ) {
            mapOf(
                "adaptersReady" to (AdapterApplication.isLoadingCompleted() && AdapterRuntime.infos().all { it.state == AdapterState.RUNNING }),
                "messagePluginCount" to PluginManagement.messagePluginInfos().size,
                "capabilityCount" to CapabilityManagement.infos(this).size
            )
        }.register()
        capability<Map<String, Any?>, List<Map<String, Any?>>>(
            "system.message.list", "消息插件列表", inputSchema = objectSchema, outputSchema = arraySchema,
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
            "兼容旧消息插件,参数对应正则捕获组,返回完成状态而非业务结果;插件ID从列表中获取",
            schema("""{"pluginId":{"type":"string"},"args":{"type":"array","items":{"type":"string"}}}""", "pluginId"),
            objectSchema, auth = ApiAuth.ADMINISTRATOR
        ) { (pluginId, args) ->
            check(botApi != null || message != null) { "调用消息插件必须指定用户和会话上下文" }
            resolveBotApi(SystemCapabilities::class).invokeMessagePlugin(pluginId, args.toTypedArray())
            mapOf("completed" to true)
        }.register()
        capability<EnableMessageArgs, Map<String, Boolean>>(
            "system.message.enable", "启停消息插件",
            "仅控制消息入口,不影响同一插件的事件和定时任务",
            schema("""{"pluginId":{"type":"string"},"enable":{"type":"boolean"}}""", "pluginId", "enable"),
            objectSchema, auth = ApiAuth.ADMINISTRATOR
        ) { (pluginId, enable) ->
            PluginManagement.enableMessage(pluginId, enable)
            mapOf("enabled" to enable)
        }.register()
        capability<SendTextArgs, Map<String, Boolean>>(
            "system.message.send", "发送文本消息", "使用调用上下文中指定的机器人发送消息",
            schema("""{"sourceId":{"type":"string"},"group":{"type":"boolean"},"text":{"type":"string"}}""", "sourceId", "group", "text"),
            objectSchema, auth = ApiAuth.ADMINISTRATOR
        ) { (sourceId, group, text) ->
            require(sourceId.isNotBlank() && text.isNotBlank()) { "接收人和消息不能为空" }
            require(target == null || target.sourceId == sourceId) { "接收人与调用目标不一致" }
            val bot = resolveBotApi(SystemCapabilities::class)
            val message = SendMessage.builder(text).build()
            if (group) bot.sendGroup(message, sourceId = sourceId)
            else bot.sendPrivate(message, sourceId = sourceId)
            mapOf("completed" to true)
        }.register()
        capability<ConfigArgs, Any>(
            "system.config.get", "读取配置", "使用完整配置路径,管理员可读取包括凭据在内的配置",
            schema("""{"key":{"type":"string"}}""", "key"),
            Json.readJsonNode("{}"), auth = ApiAuth.ADMINISTRATOR, readOnly = true
        ) { (key) ->
            require(key.split('.').all { it.isNotBlank() }) { "配置路径不能为空" }
            config(key).toJsonNode()
        }.register()
        capability<UpdateConfigArgs, Map<String, Boolean>>(
            "system.config.update", "修改运行时配置",
            "重启后恢复文件配置;已经初始化的组件不会自动重启,value为null时恢复文件配置",
            schema("""{"key":{"type":"string"},"value":{}}""", "key", "value"),
            objectSchema, auth = ApiAuth.ADMINISTRATOR
        ) { (key, value) ->
            updateConfig(key, value)
            mapOf("updated" to true)
        }.register()
        capability<Map<String, Any?>, List<PluginRuntimeInfo>>(
            "system.plugin.list", "插件运行状态", inputSchema = objectSchema, outputSchema = arraySchema,
            auth = ApiAuth.ADMINISTRATOR, readOnly = true
        ) {
            PluginRuntime.infos()
        }.register()
        capability<EnablePluginArgs, Map<String, Boolean>>(
            "system.plugin.enable", "启停插件", "统一控制插件的消息、能力、Hook、事件和任务执行",
            schema("""{"id":{"type":"string"},"enable":{"type":"boolean"}}""", "id", "enable"),
            objectSchema, auth = ApiAuth.ADMINISTRATOR
        ) { (id, enable) ->
            if (enable) PluginRuntime.enable(id) else PluginRuntime.disable(id)
            mapOf("enabled" to enable)
        }.register()
        capability<Map<String, Any?>, List<AdapterRuntimeInfo>>(
            "system.adapter.list", "协议适配器状态", inputSchema = objectSchema, outputSchema = arraySchema,
            auth = ApiAuth.ADMINISTRATOR, readOnly = true
        ) {
            AdapterRuntime.infos()
        }.register()
        capability<Map<String, Any?>, List<Map<String, String>>>(
            "system.bot.list", "机器人账号列表", "返回可明确选择的适配器和账号,不保证平台在线或目标联系人可用",
            inputSchema = objectSchema, outputSchema = arraySchema,
            auth = ApiAuth.ADMINISTRATOR, readOnly = true
        ) {
            AdapterApplication.botInfos()
        }.register()
        capability<AdapterArgs, Map<String, Boolean>>(
            "system.adapter.stop", "停止协议适配器",
            inputSchema = schema("""{"id":{"type":"string"}}""", "id"),
            outputSchema = objectSchema, auth = ApiAuth.ADMINISTRATOR
        ) { args ->
            AdapterRuntime.stop(args.id)
            mapOf("stopped" to true)
        }.register()
        capability<AdapterArgs, Map<String, Boolean>>(
            "system.adapter.restart", "重启协议适配器",
            inputSchema = schema("""{"id":{"type":"string"}}""", "id"),
            outputSchema = objectSchema, auth = ApiAuth.ADMINISTRATOR
        ) { args ->
            AdapterRuntime.restart(args.id)
            mapOf("started" to true)
        }.register()
        capability<Map<String, Any?>, List<SchedulingTaskInfo>>(
            "system.task.list", "定时任务列表", inputSchema = objectSchema, outputSchema = arraySchema,
            auth = ApiAuth.ADMINISTRATOR, readOnly = true
        ) {
            Scheduling.taskInfos()
        }.register()
        capability<CreateTaskArgs, Map<String, String>>(
            "system.task.create", "创建能力定时任务",
            "按cron调用指定能力,保留当前调用身份;任务仅在本次运行中有效,重启后需要重新创建",
            schema("""{"capabilityId":{"type":"string"},"cron":{"type":"string"},"input":{}}""", "capabilityId", "cron", "input"),
            objectSchema, auth = ApiAuth.ADMINISTRATOR
        ) { (capabilityId, cron, input) ->
            val info = CapabilityManagement.infos(this).find { it.id == capabilityId }
                ?: throw IllegalArgumentException("能力不存在或没有调用权限")
            CapabilitySchema.validate(info.inputSchema, input)
            val trigger = CronTrigger(cron, false)
            require(trigger.nextExecutionTime(TriggerContext()) != null) { "定时任务没有可用的执行时间" }
            val context = this
            val task = TaskPluginRegister(trigger, {
                CapabilityManagement.invoke(capabilityId, context, input)
            }, SystemCapabilities::class)
            task.register()
            mapOf("id" to task.pluginId)
        }.register()
        capability<CancelTaskArgs, Map<String, Boolean>>(
            "system.task.cancel", "取消定时任务",
            inputSchema = schema("""{"id":{"type":"string"}}""", "id"),
            outputSchema = objectSchema, auth = ApiAuth.ADMINISTRATOR
        ) { args ->
            mapOf("cancelled" to Scheduling.cancelTask(args.id))
        }.register()
    }

    private fun schema(properties: String, vararg required: String): JsonNode {
        return Json.readJsonNode("""{"type":"object","properties":$properties,"required":${Json.toJsonString(required)},"additionalProperties":false}""")
    }

    /**
     * 启停插件参数
     */
    data class EnablePluginArgs(val id: String, val enable: Boolean)

    /**
     * 协议适配器操作参数
     */
    data class AdapterArgs(val id: String)

    /**
     * 创建能力定时任务参数
     */
    data class CreateTaskArgs(val capabilityId: String, val cron: String, val input: JsonNode)
    /**
     * 取消任务参数
     */
    data class CancelTaskArgs(val id: String)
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
    /**
     * 读取配置参数
     */
    data class ConfigArgs(val key: String)
    /**
     * 更新配置参数
     */
    data class UpdateConfigArgs(val key: String, val value: JsonNode?)
}

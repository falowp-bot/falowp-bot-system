package com.blr19c.falowp.bot.system.capability.system

import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.capability.*
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.plugin.task.TaskPluginRegister
import com.blr19c.falowp.bot.system.scheduling.Scheduling
import com.blr19c.falowp.bot.system.scheduling.SchedulingTaskInfo
import com.blr19c.falowp.bot.system.scheduling.cron.CronTrigger
import com.blr19c.falowp.bot.system.scheduling.cron.TriggerContext
import tools.jackson.databind.JsonNode

/**
 * 定时任务能力
 */
internal object TaskCapabilities {
    /**
     * 注册能力
     */
    fun configure() {
        capability<Map<String, Any?>, List<SchedulingTaskInfo>>(
            "system.task.list", "定时任务列表",
            "列出已注册的定时任务,包含系统内置任务和动态创建的任务",
            inputSchema = objectSchema,
            outputSchema = Json.readJsonNode("""
                {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "id": {"type": "string","description": "定时任务ID,用于system.task.cancel"},
                      "originalClass": {"type": "string","description": "所属插件类名"},
                      "trigger": {"type": "string","description": "触发器说明"}
                    }
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR, readOnly = true
        ) {
            Scheduling.taskInfos()
        }.register()

        capability<CreateTaskArgs, Map<String, String>>(
            "system.task.create", "创建能力定时任务",
            "按六段cron定时调用能力,包含秒,使用系统zoneOffset;保存创建时的身份、权限范围和机器人目标,每次调用重新获取机器人并检查能力权限和启用状态;不复制触发消息的文本、附件和引用,显式message中的文本除外;任务仅在本次运行中有效",
            inputSchema = schema("""
                {
                  "capabilityId": {"type": "string","description": "要定时调用的能力ID"},
                  "cron": {"type": "string","description": "六段表达式:秒 分 时 日 月 星期,使用系统zoneOffset"},
                  "input": {"description": "传给目标能力的输入,须符合目标能力的inputSchema"}
                }
            """, "capabilityId", "cron", "input"),
            outputSchema = Json.readJsonNode("""
                {
                  "type": "object",
                  "properties": {
                    "id": {"type": "string","description": "新建定时任务ID,用于查询和取消"}
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR
        ) { (capabilityId, cron, input) ->
            val info = CapabilityManagement.infos(this).find { it.id == capabilityId }
                ?: throw IllegalArgumentException("能力不存在或没有调用权限")
            CapabilitySchema.validate(info.inputSchema, input)
            val trigger = CronTrigger(cron, false)
            require(trigger.nextExecutionTime(TriggerContext()) != null) { "定时任务没有可用的执行时间" }
            val context = snapshotForTask()
            val savedInput = Json.toJsonString(input)
            val task = TaskPluginRegister(trigger, {
                CapabilityManagement.invoke(capabilityId, context, Json.readJsonNode(savedInput))
            }, SystemCapabilities::class)
            task.register()
            mapOf("id" to task.pluginId)
        }.register()

        capability<CancelTaskArgs, Map<String, Boolean>>(
            "system.task.cancel", "取消定时任务",
            "取消指定任务的后续调度,并向当前执行发出取消请求;不等待当前执行退出,id来自system.task.list或system.task.create",
            inputSchema = schema("""
                {
                  "id": {"type": "string","description": "定时任务ID,来自system.task.list或system.task.create"}
                }
            """, "id"),
            outputSchema = Json.readJsonNode("""
                {
                  "type": "object",
                  "properties": {
                    "cancelled": {"type": "boolean","description": "是否找到任务并发出取消请求,不保证当前执行已退出"}
                  }
                }
            """),
            auth = ApiAuth.ADMINISTRATOR
        ) { args ->
            mapOf("cancelled" to Scheduling.cancelTask(args.id))
        }.register()
    }

    /**
     * 创建能力定时任务参数
     */
    data class CreateTaskArgs(val capabilityId: String, val cron: String, val input: JsonNode)

    /**
     * 取消任务参数
     */
    data class CancelTaskArgs(val id: String)
}

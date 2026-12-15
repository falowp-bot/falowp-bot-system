package com.blr19c.falowp.bot.system.capability.extension

import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.capability.SystemCapabilities
import com.blr19c.falowp.bot.system.capability.annotation.Capability
import com.blr19c.falowp.bot.system.capability.annotation.CapabilityParam
import com.blr19c.falowp.bot.system.capability.core.CapabilityContext
import com.blr19c.falowp.bot.system.capability.core.CapabilityException
import com.blr19c.falowp.bot.system.capability.core.CapabilityFailure
import com.blr19c.falowp.bot.system.capability.core.CapabilityManagement
import com.blr19c.falowp.bot.system.capability.core.CapabilitySchema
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
     * 定时任务列表
     */
    @Capability(
        id = "system.task.list", name = "定时任务列表",
        desc = "列出已注册的定时任务,包含系统内置任务和动态创建的任务",
        outputSchema = """
            {
              "type": "array",
              "items": {
                "type": "object",
                "properties": {
                  "id": {
                    "type": "string",
                    "description": "定时任务ID,用于system.task.cancel"
                  },
                  "originalClass": {
                    "type": "string",
                    "description": "所属插件类名"
                  },
                  "trigger": {
                    "type": "string",
                    "description": "触发器说明"
                  }
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR, readOnly = true
    )
    fun list(): List<SchedulingTaskInfo> {
        return Scheduling.taskInfos()
    }

    /**
     * 创建能力定时任务
     */
    @Capability(
        id = "system.task.create", name = "创建能力定时任务",
        desc = "按六段cron定时调用能力,包含秒,使用系统zoneOffset;保存创建时的身份、权限范围和机器人目标,每次调用重新获取机器人并检查能力权限和启用状态;不复制触发消息的文本、附件和引用,显式message中的文本除外;任务仅在本次运行中有效",
        inputSchema = """
            {
              "type": "object",
              "properties": {
                "capabilityId": {
                  "type": "string",
                  "description": "要定时调用的能力ID"
                },
                "cron": {
                  "type": "string",
                  "description": "六段表达式:秒 分 时 日 月 星期,使用系统zoneOffset"
                },
                "input": {
                  "description": "传给目标能力的输入,须符合目标能力的inputSchema"
                }
              },
              "required": [
                "capabilityId",
                "cron",
                "input"
              ],
              "additionalProperties": false
            }
        """,
        outputSchema = """
            {
              "type": "object",
              "properties": {
                "id": {
                  "type": "string",
                  "description": "新建定时任务ID,用于查询和取消"
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR
    )
    @CapabilityParam(name = "capabilityId", desc = "要定时调用的能力ID")
    @CapabilityParam(name = "cron", desc = "六段表达式:秒 分 时 日 月 星期,使用系统zoneOffset")
    @CapabilityParam(name = "input", desc = "传给目标能力的输入,须符合目标能力的inputSchema")
    fun CapabilityContext.create(capabilityId: String, cron: String, input: JsonNode): Map<String, String> {
        val info = CapabilityManagement.infos(this).find { it.id == capabilityId }
            ?: throw IllegalArgumentException("能力不存在或没有调用权限")
        CapabilitySchema.validate(info.inputSchema, input)
        val trigger = CronTrigger(cron, false)
        require(trigger.nextExecutionTime(TriggerContext()) != null) { "定时任务没有可用的执行时间" }
        val context = snapshotForTask()
        val savedInput = Json.toJsonString(input)
        val task = TaskPluginRegister(trigger, {
            try {
                CapabilityManagement.invoke(capabilityId, context, Json.readJsonNode(savedInput))
            } catch (ex: Exception) {
                //调度器会记录任务异常,只向它传递可公开的失败信息
                throw CapabilityException(CapabilityFailure.from(ex))
            }
        }, SystemCapabilities::class)
        task.register()
        return mapOf("id" to task.pluginId)
    }

    /**
     * 取消定时任务
     */
    @Capability(
        id = "system.task.cancel", name = "取消定时任务",
        desc = "取消指定任务的后续调度,并向当前执行发出取消请求;不等待当前执行退出,id来自system.task.list或system.task.create",
        outputSchema = """
            {
              "type": "object",
              "properties": {
                "cancelled": {
                  "type": "boolean",
                  "description": "是否找到任务并发出取消请求,不保证当前执行已退出"
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR
    )
    @CapabilityParam(name = "id", desc = "定时任务ID,来自system.task.list或system.task.create")
    suspend fun cancel(id: String): Map<String, Boolean> {
        return mapOf("cancelled" to Scheduling.cancelTask(id))
    }
}

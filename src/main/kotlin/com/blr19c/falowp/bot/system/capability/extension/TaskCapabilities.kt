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
        desc = "列出已注册的定时任务，包含系统内置任务和动态创建的任务",
        outputSchema = """
            {
              "type": "array",
              "items": {
                "type": "object",
                "properties": {
                  "id": {
                    "type": "string",
                    "description": "定时任务 ID，用于 system.task.cancel"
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
        desc = "按系统 zoneOffset 和六段 cron 表达式定时调用能力，任务仅在本次运行期间有效。保留创建时的身份、权限范围和机器人目标，每次执行时重新获取机器人并检查权限和启用状态。仅保留显式传入的 message 文本，不复制触发消息的文本、附件和引用",
        inputSchema = """
            {
              "type": "object",
              "properties": {
                "capabilityId": {
                  "type": "string",
                  "description": "要定时调用的能力 ID"
                },
                "cron": {
                  "type": "string",
                  "description": "按系统 zoneOffset 依次填写秒、分、时、日、月、星期"
                },
                "input": {
                  "description": "传给目标能力的参数，格式须符合其 inputSchema"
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
                  "description": "新建定时任务 ID，用于查询和取消"
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR
    )
    @CapabilityParam(name = "capabilityId", desc = "要定时调用的能力 ID")
    @CapabilityParam(name = "cron", desc = "按系统 zoneOffset 依次填写秒、分、时、日、月、星期")
    @CapabilityParam(name = "input", desc = "传给目标能力的参数，格式须符合其 inputSchema")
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
        desc = "停止后续调度并请求取消正在执行的任务，无需等待任务退出。任务 ID 来自 system.task.list 或 system.task.create",
        outputSchema = """
            {
              "type": "object",
              "properties": {
                "cancelled": {
                  "type": "boolean",
                  "description": "是否找到任务并发出取消请求，不保证当前执行已退出"
                }
              }
            }
        """,
        auth = ApiAuth.ADMINISTRATOR
    )
    @CapabilityParam(name = "id", desc = "定时任务 ID，来自 system.task.list 或 system.task.create")
    suspend fun cancel(id: String): Map<String, Boolean> {
        return mapOf("cancelled" to Scheduling.cancelTask(id))
    }
}

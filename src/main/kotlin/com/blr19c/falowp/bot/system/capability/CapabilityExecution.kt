package com.blr19c.falowp.bot.system.capability

import com.blr19c.falowp.bot.system.api.BotTarget
import tools.jackson.databind.JsonNode

/**
 * 能力执行状态
 */
enum class CapabilityExecutionState {
    /**
     * 执行中
     */
    RUNNING,
    /**
     * 已完成
     */
    SUCCEEDED,
    /**
     * 执行失败
     */
    FAILED,
    /**
     * 执行超时
     */
    TIMED_OUT,
    /**
     * 已取消
     */
    CANCELLED,
}

/**
 * 能力执行记录
 *
 * @param id 本次执行ID
 * @param capabilityId 能力标识
 * @param callerId 调用人标识
 * @param startedAt 开始时间(毫秒时间戳)
 * @param completedAt 结束时间(毫秒时间戳)
 * @param result 执行结果
 * @param error 失败原因
 */
data class CapabilityExecution(
    val id: String,
    val capabilityId: String,
    val callerId: String,
    val state: CapabilityExecutionState,
    val startedAt: Long,
    val completedAt: Long? = null,
    val result: JsonNode? = null,
    val error: String? = null,
    val target: BotTarget? = null,
    val userId: String? = null,
)

package com.blr19c.falowp.bot.system.capability.core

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
     * 处理函数及其结构化子协程已完成,不包含插件后台任务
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
     * 本次调用已取消,不包含独立的插件后台任务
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
 * @param failure 失败或超时时的分类和错误码
 */
data class CapabilityExecution(
    val id: String,
    val capabilityId: String,
    val callerId: String,
    val state: CapabilityExecutionState,
    val startedAt: Long,
    val completedAt: Long? = null,
    val result: JsonNode? = null,
    val failure: CapabilityFailure? = null,
    val target: BotTarget? = null,
    val userId: String? = null,
    val identity: CapabilityIdentity = CapabilityIdentity(callerId, CapabilityIdentity.Type.SERVICE),
) {
    /**
     * 供调用端直接展示的安全提示
     */
    val error: String? get() = failure?.error
}

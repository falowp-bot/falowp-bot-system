package com.blr19c.falowp.bot.system.capability.core

/**
 * 能力执行选项
 *
 * @param timeoutMillis 执行授权和能力处理函数的超时时间,不包含提交前检查和输入输出校验
 */
data class CapabilityOptions(val timeoutMillis: Long = 60000) {
    init {
        require(timeoutMillis > 0) { "执行超时时间必须大于0" }
    }
}

/**
 * 能力执行超时
 */
class CapabilityTimeoutException : IllegalStateException("能力执行超时")

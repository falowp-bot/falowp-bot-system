package com.blr19c.falowp.bot.system.capability.core

/**
 * 适配器已有的异常可提供安全分类,通用能力与适配器扩展共用同一份映射
 */
interface CapabilityFailureSource {
    val failure: CapabilityFailure
}

/**
 * 能力实现可主动声明失败原因,平台异常在能力边界转换,不将原始响应交给调用方
 */
open class CapabilityException(final override val failure: CapabilityFailure) :
    IllegalStateException(failure.error), CapabilityFailureSource {
    constructor(reason: CapabilityFailure.Reason, code: Long? = null) : this(CapabilityFailure(reason, code))
}

/**
 * 本次能力调用超过执行时限,外部服务自身的超时由能力实现单独报告
 */
class CapabilityTimeoutException : CapabilityException(CapabilityFailure.Reason.TIMEOUT)

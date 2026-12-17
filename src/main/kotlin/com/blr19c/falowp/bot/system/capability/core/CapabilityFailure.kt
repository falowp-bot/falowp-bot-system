package com.blr19c.falowp.bot.system.capability.core

import com.blr19c.falowp.bot.system.systemText
import kotlinx.coroutines.CancellationException

/**
 * 调用端和执行记录共用的失败信息,不包含异常原文、请求参数或凭据
 *
 * @param reason 稳定的失败分类
 * @param code 外部服务返回的数字错误码
 */
data class CapabilityFailure(val reason: Reason, val code: Long? = null) {
    val error: String = reason.description.let { message ->
        if (code == null || message.isBlank()) message
        else systemText("capability.withCode", "message" to message, "code" to code)
    }

    /**
     * 调用权限和外部账号权限分别判断,外部请求失败时不能推断写操作是否生效
     */
    @Suppress("unused")
    enum class Reason {
        INVALID_INPUT,
        ACCESS_DENIED,
        INVALID_STATE,
        BUSY,
        TIMEOUT,
        INVALID_OUTPUT,
        INTERNAL,
        AUTHENTICATION,
        FORBIDDEN,
        RISK_CONTROL,
        RATE_LIMIT,
        QUOTA,
        NOT_FOUND,
        NETWORK,
        SERVICE_TIMEOUT,
        UNAVAILABLE,
        INVALID_RESPONSE,
        BUSINESS,
        UNKNOWN_RESULT;

        val description: String
            get() = systemText("capability.$name")
    }

    companion object {
        /**
         * 保留本地调用的异常语义,对外只公开约定的分类和提示。协程取消继续向上传播
         */
        fun from(exception: Throwable): CapabilityFailure = when (exception) {
            is CancellationException -> throw exception
            is CapabilityFailureSource -> exception.failure
            is SecurityException -> CapabilityFailure(Reason.ACCESS_DENIED)
            is IllegalArgumentException -> CapabilityFailure(Reason.INVALID_INPUT)
            is IllegalStateException -> CapabilityFailure(Reason.INVALID_STATE)
            else -> CapabilityFailure(Reason.INTERNAL)
        }
    }
}

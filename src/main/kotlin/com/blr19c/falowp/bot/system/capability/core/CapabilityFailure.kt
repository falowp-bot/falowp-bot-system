package com.blr19c.falowp.bot.system.capability.core

import kotlinx.coroutines.CancellationException

/**
 * 调用端和执行记录共用的失败信息,不包含异常原文、请求参数或凭据
 *
 * @param reason 稳定的失败分类
 * @param code 外部服务返回的数字错误码
 */
data class CapabilityFailure(val reason: Reason, val code: Long? = null) {
    val error: String = if (code == null) reason.description else "${reason.description}（$code）"

    /**
     * 调用权限和外部账号权限分别判断,外部请求失败时不能推断写操作是否生效
     */
    @Suppress("unused")
    enum class Reason(val description: String) {
        INVALID_INPUT("能力参数不正确，请检查输入"),
        ACCESS_DENIED("没有调用该能力的权限"),
        INVALID_STATE("当前状态不允许执行该能力"),
        BUSY("能力调用数量已达上限，请稍后再试"),
        TIMEOUT("能力执行超时，请先核对执行结果"),
        INVALID_OUTPUT("能力返回结果不符合声明"),
        INTERNAL("能力执行失败"),
        AUTHENTICATION("外部服务需要认证，请检查账号或凭据"),
        FORBIDDEN("外部服务拒绝访问，请检查账号权限"),
        RISK_CONTROL("外部服务要求安全验证，请检查账号状态，暂勿重复请求"),
        RATE_LIMIT("外部服务请求过于频繁，请稍后再试"),
        QUOTA("外部服务可用额度不足"),
        NOT_FOUND("外部服务未找到请求的资源"),
        NETWORK("外部服务连接异常，请先核对执行结果"),
        SERVICE_TIMEOUT("外部服务响应超时，请先核对执行结果"),
        UNAVAILABLE("外部服务暂不可用"),
        INVALID_RESPONSE("外部服务返回了无法解析的数据"),
        BUSINESS("外部服务未能处理该请求"),
        UNKNOWN_RESULT("操作结果尚未确认，请先核对，避免重复提交"),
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

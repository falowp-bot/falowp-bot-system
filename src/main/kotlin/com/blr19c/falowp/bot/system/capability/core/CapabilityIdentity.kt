package com.blr19c.falowp.bot.system.capability.core

/**
 * 能力调用身份,由可信入口建立,与消息中的用户和机器人目标分开
 * 用户身份的domain用于区分平台,服务身份的id由接入方配置
 */
data class CapabilityIdentity(val id: String, val type: Type, val domain: String = "") {
    init {
        require(id.isNotBlank()) { "调用身份不能为空" }
        require(type != Type.USER || domain.isNotBlank()) { "用户身份必须指定所属平台" }
    }

    /**
     * 执行身份类型
     */
    enum class Type {
        /**
         * 由可信消息或认证入口确认的用户
         */
        USER,

        /**
         * 由系统配置授权的服务
         */
        SERVICE,
    }
}

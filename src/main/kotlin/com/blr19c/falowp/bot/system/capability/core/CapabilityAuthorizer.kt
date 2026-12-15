package com.blr19c.falowp.bot.system.capability.core

import tools.jackson.databind.JsonNode

/**
 * 能力授权扩展,只能收窄基础权限,不能授予超出调用上下文的权限
 * 可见性检查应使用本地数据,执行检查允许挂起并查询当前授权
 */
fun interface CapabilityAuthorizer {
    /**
     * 是否展示能力,展示不代表具体参数已获得执行许可
     */
    @Suppress("SameReturnValue")
    fun visible(context: CapabilityContext, info: CapabilityInfo): Boolean = true

    /**
     * 检查本次操作,拒绝时抛出SecurityException,异常时不执行能力
     */
    suspend fun check(context: CapabilityContext, info: CapabilityInfo, input: JsonNode)

    /**
     * 是否允许查询和取消执行记录,基础身份和范围检查仍然生效
     */
    @Suppress("SameReturnValue")
    fun visible(context: CapabilityContext, execution: CapabilityExecution): Boolean = true
}

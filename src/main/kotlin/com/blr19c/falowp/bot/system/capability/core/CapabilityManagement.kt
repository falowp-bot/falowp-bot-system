@file:Suppress("UNUSED")

package com.blr19c.falowp.bot.system.capability.core

import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import kotlinx.coroutines.flow.SharedFlow
import tools.jackson.databind.JsonNode
import java.util.concurrent.ConcurrentHashMap

/**
 * 能力注册和调用入口
 */
object CapabilityManagement {
    private val capabilities = ConcurrentHashMap<String, CapabilityRegister>()

    /**
     * 注册能力
     */
    fun register(register: CapabilityRegister) {
        PluginRuntime.register(register.originalClass)
        require(capabilities.putIfAbsent(register.pluginId, register) == null) {
            "能力已注册:${register.pluginId}"
        }
    }

    /**
     * 取消注册能力,不影响正在执行的调用
     */
    fun unregister(register: CapabilityRegister) {
        capabilities.remove(register.pluginId, register)
    }

    /**
     * 获取可调用的能力
     */
    fun infos(context: CapabilityContext): List<CapabilityInfo> {
        val caller = CapabilityAuthorization.prepare(context)
        return capabilities.values
            .filter { PluginRuntime.enabled(it.originalClass) && it.available.invoke(caller) }
            .map { it.info }
            .filter { CapabilityAuthorization.visible(caller, it) }
            .sortedBy { it.id }
    }

    /**
     * 等待处理函数及其结构化子协程完成,不等待插件后台任务
     * 保留调用异常供本地处理,对外展示时使用[CapabilityFailure.from]转换
     */
    suspend fun invoke(
        id: String,
        context: CapabilityContext,
        input: JsonNode,
        options: CapabilityOptions = CapabilityOptions(),
    ): JsonNode {
        val caller = CapabilityAuthorization.prepare(context)
        return CapabilityRuntime.invoke(obtain(id, caller), caller, input, options)
    }

    /**
     * 提交能力调用,通过执行ID查询结果
     * 提交成功后的失败信息见[CapabilityExecution.failure]
     */
    fun submit(
        id: String,
        context: CapabilityContext,
        input: JsonNode,
        options: CapabilityOptions = CapabilityOptions(),
    ): CapabilityExecution {
        val caller = CapabilityAuthorization.prepare(context)
        return CapabilityRuntime.submit(obtain(id, caller), caller, input, options)
    }

    /**
     * 执行状态变更,慢消费者可能丢失通知,可查询仍保留的执行记录
     */
    fun events(): SharedFlow<CapabilityExecution> = CapabilityRuntime.events()

    /**
     * 查询可见的执行记录
     */
    fun execution(id: String, context: CapabilityContext): CapabilityExecution? {
        return CapabilityRuntime.execution(id, context)
    }

    /**
     * 查询可见的执行记录,管理员可查看所有调用人的记录
     */
    fun executions(context: CapabilityContext): List<CapabilityExecution> {
        return CapabilityRuntime.executions(context)
    }

    /**
     * 请求取消本次调用及其结构化子协程,不取消插件后台任务
     * 执行内容需要支持协程取消
     */
    fun cancel(id: String, context: CapabilityContext): Boolean {
        return CapabilityRuntime.cancel(id, context)
    }

    /**
     * 检查执行记录是否可见
     */
    fun visible(execution: CapabilityExecution, context: CapabilityContext): Boolean {
        return CapabilityRuntime.visible(execution, context)
    }

    private fun obtain(id: String, context: CapabilityContext): CapabilityRegister {
        val register = capabilities[id] ?: throw IllegalArgumentException("未找到能力:$id")
        check(PluginRuntime.enabled(register.originalClass)) { "插件未启用:${register.originalClass}" }
        if (!register.available.invoke(context) || !CapabilityAuthorization.visible(
                context,
                register.info
            )
        ) throw SecurityException("没有调用能力的权限:$id")
        return register
    }

}

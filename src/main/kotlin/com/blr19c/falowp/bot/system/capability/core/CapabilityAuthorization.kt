package com.blr19c.falowp.bot.system.capability.core

import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import kotlinx.coroutines.asContextElement
import tools.jackson.databind.JsonNode
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.reflect.KClass

/**
 * 公共能力授权,注册和身份建立仅供可信插件代码使用
 * 不是同进程插件代码的安全沙箱,接入方不得从请求参数直接反序列化调用身份
 */
object CapabilityAuthorization {
    private val providers = ConcurrentHashMap<String, Provider>()
    private val requiredProviders = ConcurrentHashMap.newKeySet<String>()
    private val current = ThreadLocal<CapabilityContext?>()

    /**
     * 注册授权提供方,后续调用默认经过所有已注册提供方
     */
    @Synchronized
    fun register(
        id: String,
        authorizer: CapabilityAuthorizer,
        originalClass: KClass<*> = PluginRuntime.currentOwner() ?: authorizer::class,
    ) {
        require(id.isNotBlank()) { "授权提供方标识不能为空" }
        PluginRuntime.register(originalClass)
        require(providers.putIfAbsent(id, Provider(authorizer, originalClass)) == null) { "授权提供方已注册:$id" }
        requiredProviders.add(id)
    }

    /**
     * 取消注册实现,保留授权要求,新调用和已绑定调用均不会退回基础授权
     */
    @Synchronized
    fun unregister(id: String, authorizer: CapabilityAuthorizer) {
        val provider = providers[id] ?: return
        if (provider.authorizer === authorizer) providers.remove(id, provider)
    }

    /**
     * 当前默认要求的授权提供方,包含已注销但尚未移除要求的提供方
     */
    fun providerIds(): Set<String> = snapshot(requiredProviders)

    /**
     * 显式移除已注销提供方的默认授权要求,仅用于可信配置变更
     * 已绑定该提供方的上下文仍然要求它存在
     */
    @Suppress("unused")
    @Synchronized
    fun removeRequirement(id: String) {
        check(!providers.containsKey(id)) { "请先注销授权提供方:$id" }
        requiredProviders.remove(id)
    }

    /**
     * 固化调用范围,嵌套调用只能保留身份并收窄授权
     */
    internal fun prepare(context: CapabilityContext): CapabilityContext {
        val parent = current.get()
        if (parent != null && parent.identity != context.identity) {
            throw SecurityException("嵌套能力调用不能切换身份")
        }
        return context.copy(
            callerId = parent?.callerId ?: context.callerId,
            auth = if (parent != null && parent.auth.code < context.auth.code) parent.auth else context.auth,
            capabilities = intersect(parent?.capabilities, context.capabilities),
            allowedTargets = intersect(parent?.allowedTargets, context.allowedTargets),
            authorizers = snapshot(buildSet {
                addAll(context.authorizers)
                addAll(parent?.authorizers.orEmpty())
                addAll(requiredProviders)
            }),
        )
    }

    /**
     * 能力可见性检查,不使用尚未提供的业务参数判断执行许可
     */
    internal fun visible(context: CapabilityContext, info: CapabilityInfo): Boolean {
        if (!context.allows(info)) return false
        return context.authorizers.all { id ->
            val provider = available(id) ?: return@all false
            provider.authorizer.visible(context, info)
        }
    }

    /**
     * 执行前重新检查范围和当前授权,提供方失效或检查异常时拒绝执行
     */
    internal suspend fun check(context: CapabilityContext, info: CapabilityInfo, input: JsonNode) {
        if (!context.allows(info)) throw SecurityException("没有调用能力的权限:${info.id}")
        context.checkTarget()
        for (id in context.authorizers) {
            val provider = available(id) ?: throw SecurityException("授权提供方不可用:$id")
            PluginRuntime.execute(provider.originalClass) {
                provider.authorizer.check(context, info, Json.readJsonNode(Json.toJsonString(input)))
            }
        }
    }

    /**
     * 执行记录的扩展授权
     */
    internal fun visible(context: CapabilityContext, execution: CapabilityExecution): Boolean {
        return context.authorizers.all { id ->
            val provider = available(id) ?: return@all false
            provider.authorizer.visible(context, execution)
        }
    }

    /**
     * 绑定调用身份,随协程切换恢复,同步提交接口也能读取当前调用约束
     */
    internal fun bind(context: CapabilityContext): CoroutineContext = current.asContextElement(context)

    /**
     * 插件后台任务继承权限约束,不改变其Job和插件生命周期
     */
    internal fun inherit(): CoroutineContext = current.get()?.let(::bind) ?: EmptyCoroutineContext

    private fun available(id: String): Provider? {
        return providers[id]?.takeIf { PluginRuntime.enabled(it.originalClass) }
    }

    private fun <T> intersect(parent: Set<T>?, requested: Set<T>?): Set<T>? {
        val values = when {
            parent == null -> requested
            requested == null -> parent
            else -> parent.intersect(requested)
        }
        return values?.let(::snapshot)
    }

    private fun <T> snapshot(values: Collection<T>): Set<T> {
        return Collections.unmodifiableSet(LinkedHashSet(values))
    }

    private class Provider(val authorizer: CapabilityAuthorizer, val originalClass: KClass<*>)
}

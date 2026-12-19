package com.blr19c.falowp.bot.system.plugin

import com.blr19c.falowp.bot.system.Log
import com.blr19c.falowp.bot.system.capability.core.CapabilityAuthorization
import com.blr19c.falowp.bot.system.pluginVersion
import com.blr19c.falowp.bot.system.runtime.PluginStateEvent
import com.blr19c.falowp.bot.system.runtime.SystemEvents
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.reflect.KClass
import kotlin.time.Duration.Companion.milliseconds

/**
 * 插件资源生命周期
 * 首次启动仍由插件初始化,再次启用时调用onEnable
 */
@Suppress("EmptyMethod")
interface PluginLifecycle {
    suspend fun onEnable() {}
    suspend fun onDisable() {}
}

/**
 * 插件运行状态
 */
enum class PluginState {
    ENABLED,
    DISABLING,
    DISABLED,
    ENABLING,
    FAILED,
}

/**
 * 插件运行信息
 */
data class PluginRuntimeInfo(
    val id: String,
    val state: PluginState,
    val running: Int,
    val error: String?,
    val name: String = "",
    val desc: String = "",
    val tag: String = "",
    val hidden: Boolean = false,
    val version: String? = null,
)

/**
 * 插件运行管理
 */
object PluginRuntime : Log {
    private val entries = ConcurrentHashMap<KClass<*>, Entry>()
    private val owner = ThreadLocal<KClass<*>?>()

    /**
     * 获取初始化中的插件
     */
    fun currentOwner(): KClass<*>? = owner.get()

    /**
     * 在插件初始化期间记录注册器归属
     */
    fun <T> withOwner(originalClass: KClass<*>, block: () -> T): T {
        val previous = owner.get()
        owner.set(originalClass)
        try {
            return block()
        } finally {
            if (previous == null) owner.remove() else owner.set(previous)
        }
    }

    /**
     * 记录插件实例
     */
    fun attach(instance: Any) {
        val entry = entries.computeIfAbsent(instance::class) { Entry() }
        synchronized(entry) {
            check(entry.instance == null || entry.instance === instance) { "插件实例已存在:${instance::class}" }
            entry.instance = instance
        }
    }

    /**
     * 仅查找指定插件自身提供的接口实现
     */
    internal fun <T : Any> enabledInstance(owner: KClass<*>, type: KClass<T>): T? {
        if (!type.java.isAssignableFrom(owner.java)) return null
        val entry = entries[owner] ?: return null
        return synchronized(entry) {
            if (entry.state == PluginState.ENABLED) type.java.cast(entry.instance) else null
        }
    }

    /**
     * 从已加载的插件中查找启用的接口实现，避免单独维护实例及启停状态
     */
    internal fun <T : Any> enabledInstances(type: KClass<T>): List<T> {
        return entries.keys.mapNotNull { enabledInstance(it, type) }.sortedBy { it.javaClass.name }
    }

    /**
     * 记录已加载的插件
     */
    fun register(originalClass: KClass<*>) {
        entries.computeIfAbsent(originalClass) { Entry() }
    }

    /**
     * 是否允许插件执行
     */
    fun enabled(originalClass: KClass<*>): Boolean {
        val entry = entries[originalClass] ?: return true
        return synchronized(entry) { entry.state == PluginState.ENABLED }
    }

    /**
     * 获取插件异步任务上下文,停用后返回已取消的作用域
     */
    internal fun coroutineContext(originalClass: KClass<*>): CoroutineContext {
        val entry = entries.computeIfAbsent(originalClass) { Entry() }
        val job = synchronized(entry) { entry.scopeJob }
        val exceptionHandler = CoroutineExceptionHandler { _, exception ->
            log().error("插件:${originalClass}异步任务执行失败", exception)
        }
        return Dispatchers.Default + job + exceptionHandler + Execution(setOf(originalClass)) + CapabilityAuthorization.inherit()
    }

    /**
     * 获取插件运行信息
     */
    fun infos(): List<PluginRuntimeInfo> {
        return entries.map { [type, entry] -> snapshot(type, entry) }.sortedBy { it.id }
    }

    /**
     * 记录尚未开始或正在执行的任务
     */
    fun track(originalClass: KClass<*>, job: Job) {
        val entry = entries.computeIfAbsent(originalClass) { Entry() }
        synchronized(entry) {
            if (entry.state != PluginState.ENABLED) {
                job.cancel(CancellationException("插件未启用"))
                return
            }
            entry.jobs.add(job)
        }
        job.invokeOnCompletion { synchronized(entry) { entry.jobs.remove(job) } }
    }

    /**
     * 在插件生命周期内执行
     */
    suspend fun <T> execute(originalClass: KClass<*>, block: suspend () -> T): T = coroutineScope {
        val entry = entries.computeIfAbsent(originalClass) { Entry() }
        val job = currentCoroutineContext().job
        synchronized(entry) {
            if (entry.state != PluginState.ENABLED) throw PluginUnavailableException(originalClass)
            entry.jobs.add(job)
        }
        try {
            val parents = currentCoroutineContext()[Execution]?.owners.orEmpty()
            withContext(Execution(parents + originalClass)) { block() }
        } finally {
            synchronized(entry) { entry.jobs.remove(job) }
        }
    }

    /**
     * 可选插件在调用前或执行中被停用时返回空，保留上层任务的取消和插件自身的异常
     */
    internal suspend fun <T> executeIfEnabled(originalClass: KClass<*>, block: suspend () -> T): T? {
        return try {
            execute(originalClass, block)
        } catch (ex: PluginUnavailableException) {
            if (ex.originalClass != originalClass) throw ex
            null
        } catch (ex: PluginDisabledException) {
            currentCoroutineContext().ensureActive()
            if (ex.originalClass != originalClass) throw ex
            null
        }
    }

    /**
     * 按运行标识停用插件
     */
    suspend fun disable(id: String, timeoutMillis: Long = 30000) {
        disable(type(id), timeoutMillis)
    }

    /**
     * 按运行标识启用插件
     */
    suspend fun enable(id: String, timeoutMillis: Long = 30000) {
        enable(type(id), timeoutMillis)
    }

    private fun type(id: String): KClass<*> {
        return entries.keys.singleOrNull { it.java.name == id }
            ?: throw IllegalArgumentException("插件未加载:$id")
    }

    /**
     * 停用插件,等待正在执行的调用结束后释放资源
     */
    suspend fun disable(originalClass: KClass<*>, timeoutMillis: Long = 30000) {
        require(timeoutMillis > 0) { "超时时间必须大于0" }
        check(originalClass !in currentCoroutineContext()[Execution]?.owners.orEmpty()) { "不能在插件自身执行期间停用插件" }
        val entry = entries[originalClass] ?: throw IllegalArgumentException("插件未加载:$originalClass")
        entry.mutex.withLock {
            if (synchronized(entry) { entry.state == PluginState.DISABLED }) return
            change(originalClass, entry, PluginState.DISABLING)
            try {
                withTimeout(timeoutMillis.milliseconds) {
                    val scopeJob = synchronized(entry) { entry.scopeJob }
                    val jobs = synchronized(entry) { entry.jobs.toList() }
                    scopeJob.cancel(CancellationException("插件已停用"))
                    jobs.forEach { it.cancel(PluginDisabledException(originalClass)) }
                    jobs.joinAll()
                    scopeJob.join()
                    (entry.instance as? PluginLifecycle)?.onDisable()
                }
                change(originalClass, entry, PluginState.DISABLED)
            } catch (ex: Throwable) {
                change(originalClass, entry, PluginState.FAILED, ex.message)
                throw ex
            }
        }
    }

    /**
     * 启用已停用的插件
     */
    suspend fun enable(originalClass: KClass<*>, timeoutMillis: Long = 30000) {
        require(timeoutMillis > 0) { "超时时间必须大于0" }
        val entry = entries[originalClass] ?: throw IllegalArgumentException("插件未加载:$originalClass")
        entry.mutex.withLock {
            if (synchronized(entry) { entry.state == PluginState.ENABLED }) return
            check(synchronized(entry) { entry.state == PluginState.DISABLED }) { "插件资源尚未清理,请先完成停用" }
            synchronized(entry) { entry.scopeJob = SupervisorJob() }
            change(originalClass, entry, PluginState.ENABLING)
            try {
                withTimeout(timeoutMillis.milliseconds) { (entry.instance as? PluginLifecycle)?.onEnable() }
                change(originalClass, entry, PluginState.ENABLED)
            } catch (ex: Throwable) {
                synchronized(entry) { entry.scopeJob }.cancel(CancellationException("插件启用失败"))
                change(originalClass, entry, PluginState.FAILED, ex.message)
                throw ex
            }
        }
    }

    private fun snapshot(type: KClass<*>, entry: Entry): PluginRuntimeInfo = synchronized(entry) {
        val jobs = entry.jobs + entry.scopeJob.children.toList()
        val plugin = type.java.getAnnotation(Plugin::class.java)
        PluginRuntimeInfo(
            type.java.name,
            entry.state,
            jobs.size,
            entry.error,
            plugin?.name ?: type.simpleName.orEmpty(),
            plugin?.desc.orEmpty(),
            plugin?.tag.orEmpty(),
            plugin?.hidden ?: false,
            pluginVersion(type)
        )
    }

    private fun change(type: KClass<*>, entry: Entry, state: PluginState, error: String? = null) {
        synchronized(entry) {
            entry.state = state
            entry.error = error
        }
        SystemEvents.publish(PluginStateEvent(snapshot(type, entry)))
    }

    private class PluginDisabledException(val originalClass: KClass<*>) :
        CancellationException("插件已停用:${originalClass.java.name}")

    private class Entry {
        val mutex = Mutex()
        val jobs = mutableSetOf<Job>()
        var scopeJob = SupervisorJob()
        var state = PluginState.ENABLED
        var instance: Any? = null
        var error: String? = null
    }

    private class Execution(val owners: Set<KClass<*>>) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<Execution>
    }
}

/**
 * 插件未启用异常
 */
internal class PluginUnavailableException(val originalClass: KClass<*>) :
    IllegalStateException("插件未启用:${originalClass.java.name}")

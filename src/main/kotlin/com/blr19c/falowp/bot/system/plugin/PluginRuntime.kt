package com.blr19c.falowp.bot.system.plugin

import com.blr19c.falowp.bot.system.runtime.PluginStateEvent
import com.blr19c.falowp.bot.system.runtime.SystemEvents
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.reflect.KClass
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
data class PluginRuntimeInfo(val id: String, val state: PluginState, val running: Int, val error: String?)

/**
 * 插件运行管理
 */
object PluginRuntime {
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
            check(entry.state == PluginState.ENABLED) { "插件未启用:${originalClass.java.name}" }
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
                    val jobs = synchronized(entry) { entry.jobs.toList() }
                    jobs.forEach { it.cancel(CancellationException("插件已停用")) }
                    jobs.joinAll()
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
            change(originalClass, entry, PluginState.ENABLING)
            try {
                withTimeout(timeoutMillis.milliseconds) { (entry.instance as? PluginLifecycle)?.onEnable() }
                change(originalClass, entry, PluginState.ENABLED)
            } catch (ex: Throwable) {
                change(originalClass, entry, PluginState.FAILED, ex.message)
                throw ex
            }
        }
    }

    private fun snapshot(type: KClass<*>, entry: Entry): PluginRuntimeInfo = synchronized(entry) {
        PluginRuntimeInfo(type.java.name, entry.state, entry.jobs.size, entry.error)
    }

    private fun change(type: KClass<*>, entry: Entry, state: PluginState, error: String? = null) {
        synchronized(entry) {
            entry.state = state
            entry.error = error
        }
        SystemEvents.publish(PluginStateEvent(snapshot(type, entry)))
    }

    private class Entry {
        val mutex = Mutex()
        val jobs = mutableSetOf<Job>()
        var state = PluginState.ENABLED
        var instance: Any? = null
        var error: String? = null
    }

    private class Execution(val owners: Set<KClass<*>>) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<Execution>
    }
}

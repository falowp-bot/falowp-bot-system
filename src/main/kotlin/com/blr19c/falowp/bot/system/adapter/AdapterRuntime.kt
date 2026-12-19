package com.blr19c.falowp.bot.system.adapter

import com.blr19c.falowp.bot.system.pluginVersion
import com.blr19c.falowp.bot.system.runtime.AdapterStateEvent
import com.blr19c.falowp.bot.system.runtime.SystemEvents
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * 支持停止和重启的协议适配器
 */
interface BotAdapterLifecycle : BotAdapterInterface {
    suspend fun stop()
}

/**
 * 协议适配器运行状态
 * RUNNING表示已完成注册,平台在线状态仍由适配器提供
 */
enum class AdapterState {
    STARTING,
    RUNNING,
    STOPPING,
    STOPPED,
    FAILED,
}

/**
 * 协议适配器运行信息
 */
data class AdapterRuntimeInfo(
    val id: String,
    val state: AdapterState,
    val manageable: Boolean,
    val error: String?,
    val version: String? = null,
)

/**
 * 协议适配器生命周期
 */
object AdapterRuntime {
    private val owner = ThreadLocal<String?>()
    private val entries = ConcurrentHashMap<String, Entry>()

    /**
     * 初始化中的协议适配器标识
     */
    internal fun currentOwner(): String? = owner.get()

    /**
     * 启动并记录协议适配器
     */
    suspend fun start(id: String, adapter: BotAdapterInterface, register: BotAdapterRegister) {
        require(id.isNotBlank()) { "协议适配器标识不能为空" }
        val entry = Entry(adapter, register)
        require(entries.putIfAbsent(id, entry) == null) { "协议适配器已注册:$id" }
        entry.mutex.withLock { start(id, entry) }
    }

    /**
     * 记录适配器完成注册
     */
    internal fun ready(adapter: BotAdapterInterface) {
        entries.forEach { [id, entry] ->
            val info = synchronized(entry) {
                if (entry.adapter !== adapter || entry.state != AdapterState.STARTING) return@synchronized null
                entry.state = AdapterState.RUNNING
                entry.error = null
                snapshot(id, entry)
            }
            info?.let { SystemEvents.publish(AdapterStateEvent(it)) }
        }
    }

    /**
     * 获取协议适配器状态
     */
    fun infos(): List<AdapterRuntimeInfo> = entries.map { [id, entry] -> snapshot(id, entry) }.sortedBy { it.id }

    /**
     * 是否允许使用协议适配器
     */
    fun available(id: String): Boolean {
        return entries[id]?.state == AdapterState.RUNNING
    }

    /**
     * 停止协议适配器
     */
    suspend fun stop(id: String) {
        val entry = entries[id] ?: throw IllegalArgumentException("协议适配器未注册:$id")
        entry.mutex.withLock { stop(id, entry) }
    }

    /**
     * 重新启动协议适配器
     */
    suspend fun restart(id: String) {
        val entry = entries[id] ?: throw IllegalArgumentException("协议适配器未注册:$id")
        entry.mutex.withLock {
            stop(id, entry)
            start(id, entry)
        }
    }

    private suspend fun start(id: String, entry: Entry) {
        change(id, entry, AdapterState.STARTING)
        try {
            withContext(owner.asContextElement(id)) { entry.adapter.start(entry.register) }
        } catch (ex: Throwable) {
            change(id, entry, AdapterState.FAILED, ex.message)
            throw ex
        }
    }

    private suspend fun stop(id: String, entry: Entry) {
        val lifecycle = entry.adapter as? BotAdapterLifecycle
            ?: throw UnsupportedOperationException("协议适配器尚未实现停止接口:$id")
        if (entry.state == AdapterState.STOPPED) return
        change(id, entry, AdapterState.STOPPING)
        try {
            lifecycle.stop()
            change(id, entry, AdapterState.STOPPED)
        } catch (ex: Throwable) {
            change(id, entry, AdapterState.FAILED, ex.message)
            throw ex
        }
    }

    private fun snapshot(id: String, entry: Entry): AdapterRuntimeInfo = synchronized(entry) {
        AdapterRuntimeInfo(
            id, entry.state, entry.adapter is BotAdapterLifecycle, entry.error, pluginVersion(entry.adapter::class)
        )
    }

    private fun change(id: String, entry: Entry, state: AdapterState, error: String? = null) {
        synchronized(entry) {
            entry.state = state
            entry.error = error
        }
        SystemEvents.publish(AdapterStateEvent(snapshot(id, entry)))
    }

    private class Entry(val adapter: BotAdapterInterface, val register: BotAdapterRegister) {
        val mutex = Mutex()

        @Volatile
        var state = AdapterState.STARTING
        var error: String? = null
    }
}

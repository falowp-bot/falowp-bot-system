package com.blr19c.falowp.bot.system.cache

import com.blr19c.falowp.bot.system.Log
import com.google.common.cache.CacheBuilder
import kotlinx.coroutines.*
import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty
import kotlin.time.Duration
import kotlin.time.toJavaDuration

/**
 * 缓存
 */
@Suppress("UNUSED")
class CacheMap<K : Any, V : Any>(
    duration: Duration,
    maximumSize: Long? = null,
    private val block: suspend (K) -> V,
) : Log, ReadOnlyProperty<Any?, suspend (K) -> V> {
    private val cache = CacheBuilder.newBuilder()
        .expireAfterWrite(duration.toJavaDuration())
        .apply { maximumSize?.let { maximumSize(it) } }
        .build<K, V>()
    private val executor = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val loading = mutableMapOf<K, Loading<V>>()

    /**
     * 作为委托属性读取缓存加载函数
     */
    override operator fun getValue(thisRef: Any?, property: KProperty<*>): suspend (K) -> V {
        return { key: K -> load(key) }
    }

    /**
     * 读取缓存,同一个key的等待者共用一次加载
     */
    private suspend fun load(key: K, refresh: Boolean = false): V {
        currentCoroutineContext().ensureActive()
        val entry = synchronized(loading) {
            if (!refresh) cache.getIfPresent(key)?.let { return it }
            if (loading[key]?.task?.isCompleted == true) loading.remove(key)
            loading.getOrPut(key) { createLoading(key) }.also { it.waiters++ }
        }
        try {
            return entry.task.await()
        } finally {
            val cancel = synchronized(loading) {
                entry.waiters--
                if (entry.waiters == 0) {
                    loading.remove(key, entry)
                    true
                } else false
            }
            if (cancel) entry.task.cancel()
        }
    }

    /**
     * 创建加载任务,取消或已被手动写入替代的结果不再写入缓存
     */
    private fun createLoading(key: K): Loading<V> {
        lateinit var entry: Loading<V>
        val task = executor.async(start = CoroutineStart.LAZY) {
            val value = block.invoke(key)
            currentCoroutineContext().ensureActive()
            synchronized(loading) {
                if (loading[key] === entry) cache.put(key, value)
            }
            value
        }
        entry = Loading(task)
        return entry
    }

    /**
     * 刷新指定缓存,保持同步调用方式,失败时保留原值
     */
    fun refresh(key: K) {
        runBlocking {
            try {
                load(key, refresh = true)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                log().warn("缓存刷新失败", ex)
            }
        }
    }

    /**
     * 清理所有可回收缓存
     */
    fun refreshAll() {
        cache.cleanUp()
    }

    /**
     * 写入缓存,不被先前的加载结果覆盖
     */
    fun put(key: K, value: V) {
        synchronized(loading) {
            loading.remove(key)
            cache.put(key, value)
        }
    }

    /**
     * 批量写入缓存
     */
    fun putAll(map: Map<K, V>) {
        map.forEach { (key, value) -> put(key, value) }
    }

    /**
     * 正在加载的缓存及等待者数量
     */
    private class Loading<V>(val task: Deferred<V>, var waiters: Int = 0)
}

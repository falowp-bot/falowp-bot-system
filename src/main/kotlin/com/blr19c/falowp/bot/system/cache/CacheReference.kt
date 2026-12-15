package com.blr19c.falowp.bot.system.cache

import kotlinx.coroutines.runBlocking
import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty
import kotlin.time.Duration

/**
 * 缓存
 */
@Suppress("UNUSED")
class CacheReference<T : Any>(
    duration: Duration,
    private val block: suspend () -> T,
) : ReadOnlyProperty<Any?, T> {
    private val cache = CacheMap<Unit, T>(duration) { block.invoke() }
    private val read by cache

    /**
     * 作为委托属性读取缓存值
     */
    override operator fun getValue(thisRef: Any?, property: KProperty<*>): T {
        return runBlocking { read(Unit) }
    }

    /**
     * 刷新缓存值
     */
    fun refresh() {
        return cache.refresh(Unit)
    }
}
package com.blr19c.falowp.bot.system.cache

import kotlinx.coroutines.runBlocking
import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty

/**
 * 仅能读取一次的数据
 */
class OnlyReadOnceReference<T>(
    private val block: suspend () -> T,
) : ReadOnlyProperty<Any?, T?> {
    @Volatile
    private var firstCall = true

    /**
     * 首次读取返回真实数据，之后返回null
     */
    @Synchronized
    override operator fun getValue(thisRef: Any?, property: KProperty<*>): T? {
        return if (firstCall) {
            firstCall = false
            runBlocking { block.invoke() }
        } else {
            null
        }
    }
}

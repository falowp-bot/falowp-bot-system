package com.blr19c.falowp.bot.system.plugin

import java.util.*
import kotlin.reflect.KClass

/**
 * 可注册对象
 */
interface Register {

    /**
     * 执行注册
     */
    fun register()
}

/**
 * 可取消注册对象
 */
interface UnRegister {

    /**
     * 取消注册
     */
    fun unregister()
}

/**
 * 插件注册器
 */
abstract class PluginRegister : Register, UnRegister {
    /**
     * id
     */
    open val pluginId: String = UUID.randomUUID().toString()

    /**
     * 声明plugin的class
     */
    abstract val originalClass: KClass<*>
}

/**
 * 按声明顺序注册。失败时仅撤销本次已成功注册的对象，保留最初的异常
 */
fun List<PluginRegister>.registerAll() {
    var completed = 0
    try {
        for (entry in this) {
            entry.register()
            completed++
        }
    } catch (failure: Throwable) {
        subList(0, completed).release(failure)
        throw failure
    }
}

/**
 * 按注册的逆序释放，单个对象清理失败时继续释放其余对象
 */
@Suppress("unused")
fun List<PluginRegister>.unregisterAll() {
    release(null)?.let { throw it }
}

private fun List<PluginRegister>.release(cause: Throwable?): Throwable? {
    var failure = cause
    for (entry in asReversed()) {
        try {
            entry.unregister()
        } catch (ex: Throwable) {
            if (failure == null) failure = ex else failure.addSuppressed(ex)
        }
    }
    return failure
}

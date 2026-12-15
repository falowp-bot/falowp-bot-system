package com.blr19c.falowp.bot.system.resource

import java.util.concurrent.atomic.AtomicReference

/**
 * 将资源发布为网络地址，组件停用时关闭注册凭据
 */
fun interface MediaStorage {
    /**
     * 发布资源并返回调用方可访问的地址
     */
    suspend fun upload(resource: MediaResource): String

    companion object {
        private class Registration(val storage: MediaStorage)

        private val registered = AtomicReference<Registration?>()

        /**
         * 注册默认存储。关闭返回的凭据只会解除本次注册
         */
        fun register(storage: MediaStorage): AutoCloseable {
            val registration = Registration(storage)
            check(registered.compareAndSet(null, registration)) { "已有默认媒体存储" }
            return AutoCloseable { registered.compareAndSet(registration, null) }
        }

        internal fun default(): MediaStorage = checkNotNull(registered.get()?.storage) { "未启用媒体存储" }
    }
}

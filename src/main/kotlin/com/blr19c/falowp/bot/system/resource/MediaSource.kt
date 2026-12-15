package com.blr19c.falowp.bot.system.resource

import java.io.File

/**
 * 适配器管理原始文件的生命周期。会话失效时，已缓存的文件也必须拒绝读取
 */
fun interface MediaSource {
    /**
     * 获取可读的本地文件。缓存过期或上次读取失败后可能再次调用
     */
    suspend fun load(): File

    /**
     * 会话失效时抛出异常，阻止后续读取及原生转发
     */
    fun checkActive() = Unit
}

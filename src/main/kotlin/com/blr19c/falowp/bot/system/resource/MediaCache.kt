package com.blr19c.falowp.bot.system.resource

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 只清理本组件创建的临时文件，不接管本地文件和适配器缓存
 */
internal object MediaCache {
    private const val CAPACITY = 1024L * 1024 * 1024
    private const val MAX_FILES = 4096
    private val retention = TimeUnit.MINUTES.toNanos(30)
    private val files = mutableMapOf<File, Entry>()
    private var total = 0L

    private class Entry(val size: Long, var expires: Long)

    init {
        val cleaner = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("media-cache").factory())
        cleaner.scheduleWithFixedDelay({ cleanup(System.nanoTime()) }, 1, 1, TimeUnit.MINUTES)
        Runtime.getRuntime().addShutdownHook(Thread {
            cleaner.shutdown()
            cleanup(Long.MAX_VALUE)
        })
    }

    @Synchronized
    fun touch(file: File) {
        files[file]?.expires = System.nanoTime() + retention
    }

    @Synchronized
    private fun register(file: File) {
        val size = file.length()
        val now = System.nanoTime()
        if (files.size >= MAX_FILES || size > CAPACITY - total) cleanup(now)
        check(files.size < MAX_FILES && size <= CAPACITY - total) { "媒体临时缓存已满" }
        files[file] = Entry(size, now + retention)
        total += size
    }

    @Synchronized
    private fun cleanup(now: Long) {
        files.entries.removeIf { [file, entry] ->
            if (entry.expires > now || !file.delete() && file.exists()) return@removeIf false
            total -= entry.size
            true
        }
    }

    /**
     * 仅在写入成功后登记文件，写入失败、取消或容量不足时立即删除
     */
    suspend fun write(name: String?, block: suspend (File) -> Unit): File = withContext(Dispatchers.IO) {
        val suffix = name?.substringAfterLast('.', "")?.takeIf { it.matches(Regex("[a-zA-Z0-9]{1,10}")) }
        val file = Files.createTempFile("falowp-media-", suffix?.let { ".$it" }).toFile()
        try {
            block(file)
            register(file)
            file
        } catch (error: Throwable) {
            file.delete()
            throw error
        }
    }
}

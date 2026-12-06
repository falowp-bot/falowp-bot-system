@file:Suppress("UNUSED")

package com.blr19c.falowp.bot.system.expand


import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.cancellation.CancellationException

/**
 * 协程中推荐使用的runCatching
 */
suspend inline fun <T> coRunCatching(
    block: () -> T
): Result<T> = runCatching(block).onFailure {
    currentCoroutineContext().ensureActive()
}

/**
 * 确保未忽略取消异常
 */
suspend fun Throwable.ensureNotCancelled() {
    if (this is CancellationException) {
        currentCoroutineContext().ensureActive()
    }
}
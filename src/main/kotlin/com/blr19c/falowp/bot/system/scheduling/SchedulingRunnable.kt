package com.blr19c.falowp.bot.system.scheduling

import com.blr19c.falowp.bot.system.Log
import com.blr19c.falowp.bot.system.adapter.AdapterApplication
import com.blr19c.falowp.bot.system.awaitZoneOffsetChange
import com.blr19c.falowp.bot.system.listener.hooks.TaskPluginExecutionHook
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import com.blr19c.falowp.bot.system.plugin.hook.withPluginHook
import com.blr19c.falowp.bot.system.plugin.task.TaskPluginRegister
import com.blr19c.falowp.bot.system.scheduling.api.SchedulingBotApi
import com.blr19c.falowp.bot.system.scheduling.cron.CronTrigger
import com.blr19c.falowp.bot.system.scheduling.cron.Trigger
import com.blr19c.falowp.bot.system.scheduling.cron.TriggerContext
import com.blr19c.falowp.bot.system.scheduling.tasks.GreetingTask
import com.blr19c.falowp.bot.system.systemZoneOffset
import com.blr19c.falowp.bot.system.utils.ReflectionUtils
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * 协程任务
 */
@Suppress("UNUSED")
class SchedulingRunnable(
    val plugin: TaskPluginRegister,
    private val executor: CoroutineScope,
    private val trigger: Trigger = plugin.trigger,
    private val triggerContext: TriggerContext = TriggerContext(),
) : Log {
    private val mutex = Mutex()
    private val cancelled = AtomicBoolean()

    @Volatile
    private var currentFuture: Deferred<Unit>? = null

    /**
     * 取消任务执行
     */
    suspend fun cancel() = mutex.withLock { requestCancellation() }

    /**
     * 注销任务时立即标记取消，调度期间新建的协程会在启动前再次检查标记
     */
    internal fun requestCancellation() {
        cancelled.set(true)
        currentFuture?.cancel(CancellationException("任务被手动取消"))
    }

    /**
     * 任务是否取消
     */
    suspend fun isCancelled(): Boolean = mutex.withLock { cancelled.get() || currentFuture?.isCancelled == true }

    /**
     * 任务是否完成
     */
    suspend fun isCompleted(): Boolean = mutex.withLock { currentFuture?.isCompleted != false }

    /**
     * 是否初始化完成
     */
    private suspend fun isInit() = mutex.withLock { AdapterApplication.isLoadingCompleted() }

    /**
     * 等待任务直至完成
     */
    suspend fun await() {
        mutex.withLock { currentFuture }?.await()
    }

    /**
     * 等待任务直至完成或超时
     */
    suspend fun await(timeout: Duration) = withTimeout(timeout) {
        await()
    }

    /**
     * 开始执行定时任务
     */
    fun schedule(): SchedulingRunnable? {
        if (cancelled.get()) return null
        val offset = systemZoneOffset()
        val scheduled = when (trigger) {
            is CronTrigger -> trigger.nextAfter(trigger.scheduledDate(triggerContext), offset)
            else -> trigger.nextExecutionTime(triggerContext)
        } ?: return null
        val future = executor.async(start = CoroutineStart.LAZY) { asyncRun(scheduled, offset) }
        this.currentFuture = future
        if (cancelled.get()) future.cancel() else future.start()
        return this
    }

    /**
     * 执行当前任务并调度下一次
     */
    private suspend fun run(scheduled: Instant) {
        val actualExecutionTime = Instant.now()
        delegateRun()
        val completionTime = Instant.now()
        mutex.withLock {
            triggerContext.update(scheduled, actualExecutionTime, completionTime)
            if (!cancelled.get()) {
                schedule()
            }
        }
    }

    /**
     * 委托执行任务插件
     */
    private suspend fun delegateRun() {
        if (!PluginRuntime.enabled(plugin.originalClass)) return
        try {
            val schedulingBotApi = SchedulingBotApi(plugin.originalClass)
            PluginRuntime.execute(plugin.originalClass) {
                withPluginHook(schedulingBotApi, TaskPluginExecutionHook(plugin)) {
                    plugin.block.invoke(schedulingBotApi)
                }
            }
        } catch (ex: CancellationException) {
            currentCoroutineContext().ensureActive()
        } catch (ex: Throwable) {
            log().error("计划任务异常[${plugin.originalClass}]", ReflectionUtils.skipReflectionException(ex))
        }
    }

    /**
     * 延迟到触发时间后执行任务
     */
    private suspend fun asyncRun(initial: Instant, initialOffset: ZoneOffset) {
        var scheduled = initial
        try {
            awaitInit()
            if (trigger is CronTrigger) {
                var offset = initialOffset
                while (true) {
                    val due = awaitScheduledTime(scheduled, offset)
                    if (due && (!trigger.useGreeting || GreetingTask.awaitMorning(offset))) break
                    // 时区变化只重算未执行的计划，不补发已错过的触发点
                    offset = systemZoneOffset()
                    scheduled = trigger.nextAfter(Instant.now(), offset) ?: return
                }
            } else {
                delay((scheduled.toEpochMilli() - System.currentTimeMillis()).milliseconds)
                GreetingTask.delayNextGoodMorning(trigger.useGreeting)
            }
            run(scheduled)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Throwable) {
            log().error(
                "定时任务调度异常[${plugin.originalClass}], 将尝试调度下一次执行",
                ReflectionUtils.skipReflectionException(ex)
            )
            rescheduleAfterFailure(scheduled)
        }
    }

    /**
     * 调度协程自身异常时，跳过当前触发点并尝试恢复后续调度
     */
    private suspend fun rescheduleAfterFailure(scheduled: Instant) {
        val now = Instant.now()
        mutex.withLock {
            if (cancelled.get()) {
                return
            }
            triggerContext.update(scheduled, now, now)
            schedule()
        }
    }

    /**
     * 等待协议适配器初始化完成
     */
    private suspend fun awaitInit() {
        while (!isInit()) {
            delay(500.milliseconds)
        }
    }

}

/**
 * 等待指定时刻。等待期间若系统时区发生变化，返回 false 提示调用方重新计算
 */
internal suspend fun awaitScheduledTime(scheduled: Instant, offset: ZoneOffset): Boolean {
    val remaining = scheduled.toEpochMilli() - System.currentTimeMillis()
    if (remaining > 0) {
        val changed = withTimeoutOrNull(remaining.milliseconds) { awaitZoneOffsetChange(offset) }
        if (changed != null) return false
    }
    return systemZoneOffset() == offset
}

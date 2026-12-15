package com.blr19c.falowp.bot.system.scheduling.cron

import com.blr19c.falowp.bot.system.cache.OnlyReadOnceReference
import com.blr19c.falowp.bot.system.systemConfigProperty
import java.time.Instant
import java.time.ZoneOffset
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * 任务触发器
 */
interface Trigger {
    /**
     * 跟随系统的闲时状态执行定时
     */
    val useGreeting: Boolean

    /**
     * 获取下次执行时间
     */
    fun nextExecutionTime(triggerContext: TriggerContext): Instant?

    /**
     * 任务执行时间
     */
    fun scheduledDate(triggerContext: TriggerContext): Instant {
        var completion = triggerContext.lastCompletionTime() ?: Instant.now()
        val scheduled = triggerContext.lastScheduledExecutionTime()
        //防止时钟毫秒内回拨
        if (scheduled != null && completion.isBefore(scheduled)) {
            completion = scheduled
        }
        return completion
    }
}

/**
 * Cron表达式
 */
data class CronTrigger(
    /**
     * cron
     */
    val cron: String,
    /**
     * 跟随系统的闲时状态执行定时
     */
    override val useGreeting: Boolean
) : Trigger {
    private val cronExpression: CronExpression = CronExpression.parse(cron)

    /**
     * 获取Cron下一次执行时间
     */
    override fun nextExecutionTime(triggerContext: TriggerContext): Instant? = nextAfter(scheduledDate(triggerContext))

    /**
     * 根据指定时刻计算下一次触发时间，供早晚安任务使用同一个时间基准
     */
    internal fun nextAfter(instant: Instant): Instant? {
        val zoneOffset = ZoneOffset.of(systemConfigProperty("zoneOffset") { "+8" })
        val date = instant.atZone(zoneOffset).toLocalDateTime()
        return cronExpression.next(date)?.toInstant(zoneOffset)
    }
}

/**
 * 周期循环
 */
data class PeriodicTrigger(
    /**
     * 固定速率执行
     */
    val fixedRate: Boolean = false,
    /**
     * 执行周期
     */
    val period: Duration,
    /**
     * 首次执行间隔
     */
    val initialDelay: Duration = 0.seconds,
    /**
     * 调度器通过 [Trigger.useGreeting] 判断是否等待闲时结束
     */
    override val useGreeting: Boolean,
) : Trigger {

    private val intervalMillis = period.inWholeMilliseconds.also {
        require(period.isFinite() && it > 0) { "任务周期必须为至少1毫秒的有限时长" }
    }

    /**
     * 固定间隔从任务完成时开始计时，固定频率沿用原计划的时间点
     * 登录等待、闲时或执行耗时跨过多个周期时跳过已错过的触发点，避免集中补跑
     */
    override fun nextExecutionTime(triggerContext: TriggerContext): Instant {
        val last = triggerContext.lastScheduledExecutionTime()
            ?: return Instant.ofEpochMilli(System.currentTimeMillis() + initialDelay.inWholeMilliseconds)
        val completion = scheduledDate(triggerContext)
        if (!fixedRate) return completion.plusMillis(intervalMillis)
        val elapsed = completion.toEpochMilli() - last.toEpochMilli()
        val nextIndex = elapsed / intervalMillis + 1
        return last.plusMillis(nextIndex * intervalMillis)
    }
}

/**
 * 在程序完全启动之后执行
 */
class ApplicationInitTrigger(override val useGreeting: Boolean) : Trigger {

    private val onlyReadOnceReference by OnlyReadOnceReference {
        Instant.ofEpochMilli(System.currentTimeMillis())
    }

    /**
     * 获取应用初始化后的首次执行时间
     */
    override fun nextExecutionTime(triggerContext: TriggerContext): Instant? {
        return onlyReadOnceReference
    }
}
package com.blr19c.falowp.bot.system.scheduling.tasks

import com.blr19c.falowp.bot.system.listener.events.GreetingEvent
import com.blr19c.falowp.bot.system.plugin.task.TaskPluginRegister
import com.blr19c.falowp.bot.system.scheduling.cron.CronTrigger
import com.blr19c.falowp.bot.system.systemConfigProperty
import kotlinx.coroutines.delay
import java.time.Instant
import kotlin.time.Duration.Companion.milliseconds

/**
 * 早晚安事件
 */
object GreetingTask {

    private val goodMorningCron = CronTrigger(systemConfigProperty("greeting.goodMorning") { "0 0 7 * * ?" }, false)
    private val goodNightCron = CronTrigger(systemConfigProperty("greeting.goodNight") { "0 0 23 * * ?" }, false)

    /**
     * 早安任务
     */
    val goodMorning = TaskPluginRegister(goodMorningCron, {
        this.publishEvent(GreetingEvent(goodMorning = true, goodNight = false))
    }, GreetingTask::class)

    /**
     * 晚安任务
     */
    val goodNight = TaskPluginRegister(goodNightCron, {
        this.publishEvent(GreetingEvent(goodMorning = false, goodNight = true))
    }, GreetingTask::class)

    /**
     * 根据当前时间判断是否处于闲时，不依赖早晚安事件的执行顺序
     * 登录完成时若已过早安时间，任务无需再等到次日
     */
    suspend fun delayNextGoodMorning(useGreeting: Boolean = true) {
        if (!useGreeting) return
        val now = Instant.now()
        val morning = goodMorningCron.nextAfter(now) ?: return
        val night = goodNightCron.nextAfter(now) ?: return
        if (morning.isBefore(night)) {
            delay((morning.toEpochMilli() - System.currentTimeMillis()).milliseconds)
        }
    }
}

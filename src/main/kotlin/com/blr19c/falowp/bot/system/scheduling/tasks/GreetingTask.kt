package com.blr19c.falowp.bot.system.scheduling.tasks

import com.blr19c.falowp.bot.system.listener.events.GreetingEvent
import com.blr19c.falowp.bot.system.plugin.task.TaskPluginRegister
import com.blr19c.falowp.bot.system.scheduling.awaitScheduledTime
import com.blr19c.falowp.bot.system.scheduling.cron.CronTrigger
import com.blr19c.falowp.bot.system.systemConfigProperty
import com.blr19c.falowp.bot.system.systemZoneOffset
import java.time.Instant
import java.time.ZoneOffset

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
     * 当前处于活动时段时立即返回，闲时等待到下一次早安时间
     */
    suspend fun delayNextGoodMorning(useGreeting: Boolean = true) {
        if (!useGreeting) return
        do {
            val offset = systemZoneOffset()
        } while (!awaitMorning(offset))
    }

    /**
     * 在同一时区判断早晚安的先后顺序，时区变更时交由调用方重新计算
     */
    internal suspend fun awaitMorning(offset: ZoneOffset): Boolean {
        val now = Instant.now()
        val morning = goodMorningCron.nextAfter(now, offset) ?: return true
        val night = goodNightCron.nextAfter(now, offset) ?: return true
        return !morning.isBefore(night) || awaitScheduledTime(morning, offset)
    }
}

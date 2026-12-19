package com.blr19c.falowp.bot.system.scheduling

import com.blr19c.falowp.bot.system.Log
import com.blr19c.falowp.bot.system.adapter.AdapterApplication.botApiSupportList
import com.blr19c.falowp.bot.system.api.BotApi
import com.blr19c.falowp.bot.system.plugin.PluginBotApi
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import com.blr19c.falowp.bot.system.plugin.task.TaskPluginRegister
import com.blr19c.falowp.bot.system.scheduling.tasks.GreetingTask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KClass

/**
 * 定时任务
 */
object Scheduling : Log {

    private val executor = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val executorTaskList = CopyOnWriteArrayList<SchedulingRunnable>()

    /**
     * 根据接收人选择可用BotApi
     */
    suspend fun selectBot(receive: String, originalClass: KClass<*>): BotApi? {
        return botApiSupportList()
            .firstOrNull { it.supportReceive(receive) }
            ?.bot(receive, originalClass)
            ?.let { PluginBotApi(it) }
    }

    /**
     * 获取所有可用BotApi
     */
    suspend fun allBot(originalClass: KClass<*>): List<BotApi> {
        return botApiSupportList().map { PluginBotApi(it.bot("", originalClass)) }
    }

    /**
     * 注册任务
     */
    @Synchronized
    fun registerTask(pluginRegister: TaskPluginRegister) {
        PluginRuntime.register(pluginRegister.originalClass)
        require(executorTaskList.none { it.plugin.pluginId == pluginRegister.pluginId }) { "定时任务已注册:${pluginRegister.pluginId}" }
        executorTaskList.add(schedulingRunnable(pluginRegister))
    }

    /**
     * 取消注册任务
     */
    fun unregisterTask(pluginRegister: TaskPluginRegister) {
        removeTask(pluginRegister.pluginId)
    }

    /**
     * 获取已注册的任务
     */
    fun taskInfos(): List<SchedulingTaskInfo> {
        return executorTaskList.map {
            SchedulingTaskInfo(
                it.plugin.pluginId,
                it.plugin.originalClass.qualifiedName.orEmpty(),
                it.plugin.trigger.toString()
            )
        }
    }

    /**
     * 仅首次移除任务时返回 true，不等待正在执行的任务退出
     */
    suspend fun cancelTask(pluginId: String): Boolean {
        currentCoroutineContext().ensureActive()
        return removeTask(pluginId)
    }

    /**
     * 与注册共用同一把锁，先移除旧任务，再在锁外通知其协程取消
     */
    private fun removeTask(pluginId: String): Boolean {
        val task = synchronized(this) {
            val current = executorTaskList.firstOrNull { it.plugin.pluginId == pluginId } ?: return false
            executorTaskList.remove(current)
            current
        }
        task.requestCancellation()
        return true
    }

    /**
     * 初始化定时任务
     */
    @Synchronized
    fun configure() {
        log().info("初始化(周期/cron)任务")
        PluginRuntime.register(GreetingTask::class)
        registerTask(GreetingTask.goodMorning)
        registerTask(GreetingTask.goodNight)
        log().info("已加载的(周期/cron)任务数量:{}", executorTaskList.size)
        log().info("初始化(周期/cron)任务完成")
    }

    /**
     * 创建并调度任务
     */
    private fun schedulingRunnable(plugin: TaskPluginRegister): SchedulingRunnable {
        val runnable = SchedulingRunnable(plugin, executor)
        runnable.schedule()
        return runnable
    }
}

/**
 * 定时任务信息
 */
data class SchedulingTaskInfo(val id: String, val originalClass: String, val trigger: String)

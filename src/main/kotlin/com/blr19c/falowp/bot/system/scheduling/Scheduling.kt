package com.blr19c.falowp.bot.system.scheduling

import com.blr19c.falowp.bot.system.Log
import com.blr19c.falowp.bot.system.adapter.AdapterApplication.botApiSupportList
import com.blr19c.falowp.bot.system.api.BotApi
import com.blr19c.falowp.bot.system.plugin.PluginBotApi
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import com.blr19c.falowp.bot.system.plugin.task.TaskPluginRegister
import com.blr19c.falowp.bot.system.scheduling.tasks.GreetingTask
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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
        return botApiSupportList().map { PluginBotApi(it.bot("", originalClass)) }.toList()
    }

    /**
     * 注册任务
     */
    fun registerTask(pluginRegister: TaskPluginRegister) {
        PluginRuntime.register(pluginRegister.originalClass)
        require(executorTaskList.none { it.plugin.pluginId == pluginRegister.pluginId }) { "定时任务已注册:${pluginRegister.pluginId}" }
        executorTaskList.add(schedulingRunnable(pluginRegister))
    }

    /**
     * 取消注册任务
     */
    fun unregisterTask(pluginRegister: TaskPluginRegister) {
        executor.launch {
            executorTaskList.singleOrNull { it.plugin.pluginId == pluginRegister.pluginId }?.let {
                it.cancel()
                executorTaskList.remove(it)
            }
        }
    }

    /**
     * 获取已注册的任务
     */
    fun taskInfos(): List<SchedulingTaskInfo> {
        return executorTaskList.map {
            SchedulingTaskInfo(it.plugin.pluginId, it.plugin.originalClass.qualifiedName.orEmpty(), it.plugin.trigger.toString())
        }
    }

    /**
     * 取消指定任务并等待取消请求完成
     */
    suspend fun cancelTask(pluginId: String): Boolean {
        val task = executorTaskList.firstOrNull { it.plugin.pluginId == pluginId } ?: return false
        task.cancel()
        executorTaskList.remove(task)
        return true
    }

    /**
     * 初始化定时任务
     */
    fun configure() {
        log().info("初始化(周期/cron)任务")
        PluginRuntime.register(GreetingTask::class)
        val systemTasks = initSystemTasks()
        executorTaskList.addAll(systemTasks)
        log().info("已加载的(周期/cron)任务数量:{}", executorTaskList.size)
        log().info("初始化(周期/cron)任务完成")
    }

    /**
     * 初始化系统内置任务
     */
    private fun initSystemTasks(): List<SchedulingRunnable> {
        return listOf(
            schedulingRunnable(GreetingTask.goodMorning),
            schedulingRunnable(GreetingTask.goodNight)
        )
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

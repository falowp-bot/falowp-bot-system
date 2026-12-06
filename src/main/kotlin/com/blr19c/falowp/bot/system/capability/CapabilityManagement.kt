@file:Suppress("UNUSED")

package com.blr19c.falowp.bot.system.capability

import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Semaphore
import tools.jackson.databind.JsonNode
import kotlin.time.Duration.Companion.milliseconds

/**
 * 能力管理
 */
object CapabilityManagement {
    private val capabilities = ConcurrentHashMap<String, CapabilityRegister>()
    private val executions = LinkedHashMap<String, CapabilityExecution>()
    private val jobs = ConcurrentHashMap<String, Job>()
    private val permits = Semaphore(64)
    private val executor = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val changes = MutableSharedFlow<CapabilityExecution>(
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    private const val HISTORY_LIMIT = 1000

    /**
     * 执行状态变更(消费不及时可查询执行记录)
     */
    fun events(): SharedFlow<CapabilityExecution> = changes.asSharedFlow()

    /**
     * 注册能力
     */
    fun register(register: CapabilityRegister) {
        PluginRuntime.register(register.originalClass)
        require(capabilities.putIfAbsent(register.pluginId, register) == null) {
            "能力已注册:${register.pluginId}"
        }
    }

    /**
     * 取消注册能力,不影响正在执行的调用
     */
    fun unregister(register: CapabilityRegister) {
        capabilities.remove(register.pluginId, register)
    }

    /**
     * 获取可调用的能力
     */
    fun infos(context: CapabilityContext): List<CapabilityInfo> {
        return capabilities.values
            .filter { PluginRuntime.enabled(it.originalClass) }
            .map { it.info }
            .filter(context::allows)
            .sortedBy { it.id }
    }

    /**
     * 执行能力并等待结果
     */
    suspend fun invoke(
        id: String,
        context: CapabilityContext,
        input: JsonNode,
        options: CapabilityOptions = CapabilityOptions(),
    ): JsonNode = coroutineScope {
        val caller = context.copy(capabilities = context.capabilities?.toSet())
        val register = obtain(id, caller)
        check(permits.tryAcquire()) { "能力调用数量已达上限" }
        try {
            val execution = createExecution(id, context)
            jobs[execution.id] = currentCoroutineContext().job
            update(execution)
            execute(register, caller, input, execution, options)
        } finally {
            permits.release()
        }
    }

    /**
     * 提交能力调用,通过执行ID查询结果
     */
    fun submit(
        id: String,
        context: CapabilityContext,
        input: JsonNode,
        options: CapabilityOptions = CapabilityOptions(),
    ): CapabilityExecution {
        val caller = context.copy(capabilities = context.capabilities?.toSet())
        val register = obtain(id, caller)
        val snapshot = Json.readJsonNode(Json.toJsonString(input))
        check(permits.tryAcquire()) { "能力调用数量已达上限" }
        val execution = createExecution(id, context)
        val job = executor.launch(start = CoroutineStart.LAZY) {
            try {
                execute(register, caller, snapshot, execution, options)
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                //异常已记录在执行结果中
            }
        }
        jobs[execution.id] = job
        job.invokeOnCompletion {
            permits.release()
            jobs.remove(execution.id, job)
            val unfinished = synchronized(executions) {
                executions[execution.id]?.state == CapabilityExecutionState.RUNNING
            }
            if (unfinished) {
                update(execution.copy(
                    state = CapabilityExecutionState.CANCELLED,
                    completedAt = System.currentTimeMillis()
                ))
            }
        }
        update(execution)
        PluginRuntime.track(register.originalClass, job)
        job.start()
        return execution
    }

    /**
     * 查询执行记录
     */
    fun execution(id: String, context: CapabilityContext): CapabilityExecution? = synchronized(executions) {
        executions[id]?.takeIf { visible(it, context) }
    }

    /**
     * 查询当前调用人的执行记录
     */
    fun executions(context: CapabilityContext): List<CapabilityExecution> = synchronized(executions) {
        executions.values.filter { visible(it, context) }.reversed()
    }

    /**
     * 取消执行,执行内容需要支持协程取消
     */
    fun cancel(id: String, context: CapabilityContext): Boolean {
        val execution = execution(id, context) ?: return false
        if (execution.state != CapabilityExecutionState.RUNNING) return false
        val job = jobs[id] ?: return false
        job.cancel(CancellationException("能力调用被取消"))
        return true
    }

    /**
     * 检查执行记录是否可见
     */
    fun visible(execution: CapabilityExecution, context: CapabilityContext): Boolean {
        return execution.callerId == context.callerId || context.auth == ApiAuth.ADMINISTRATOR
    }

    private fun obtain(id: String, context: CapabilityContext): CapabilityRegister {
        val register = capabilities[id] ?: throw IllegalArgumentException("未找到能力:$id")
        check(PluginRuntime.enabled(register.originalClass)) { "插件未启用:${register.originalClass}" }
        if (!context.allows(register.info)) throw SecurityException("没有调用能力的权限:$id")
        return register
    }

    private fun createExecution(id: String, context: CapabilityContext): CapabilityExecution {
        val execution = CapabilityExecution(
            UUID.randomUUID().toString(), id, context.callerId,
            CapabilityExecutionState.RUNNING, System.currentTimeMillis(),
            target = context.target, userId = context.message?.userId
        )
        return execution
    }

    private suspend fun execute(
        register: CapabilityRegister,
        context: CapabilityContext,
        input: JsonNode,
        execution: CapabilityExecution,
        options: CapabilityOptions,
    ): JsonNode {
        try {
            currentCoroutineContext().ensureActive()
            CapabilitySchema.validate(register.info.inputSchema, input)
            val result = withTimeoutOrNull(options.timeoutMillis.milliseconds) {
                PluginRuntime.execute(register.originalClass) { register.block(context, input) }
            } ?: throw CapabilityTimeoutException()
            CapabilitySchema.validate(register.info.outputSchema, result, "返回结果")
            currentCoroutineContext().ensureActive()
            update(execution.copy(
                state = CapabilityExecutionState.SUCCEEDED,
                completedAt = System.currentTimeMillis(), result = result
            ))
            return result
        } catch (ex: CapabilityTimeoutException) {
            update(execution.copy(
                state = CapabilityExecutionState.TIMED_OUT,
                completedAt = System.currentTimeMillis(), error = "能力执行超时"
            ))
            throw ex
        } catch (ex: CancellationException) {
            update(execution.copy(
                state = CapabilityExecutionState.CANCELLED,
                completedAt = System.currentTimeMillis()
            ))
            throw ex
        } catch (ex: Exception) {
            update(execution.copy(
                state = CapabilityExecutionState.FAILED,
                completedAt = System.currentTimeMillis(), error = ex.message ?: ex.javaClass.simpleName
            ))
            throw ex
        } finally {
            jobs.remove(execution.id)
        }
    }

    private fun update(execution: CapabilityExecution) {
        synchronized(executions) {
            executions[execution.id] = execution
            val completed = executions.values.filter { it.state != CapabilityExecutionState.RUNNING }
            completed.take((completed.size - HISTORY_LIMIT).coerceAtLeast(0)).forEach { executions.remove(it.id) }
        }
        changes.tryEmit(execution)
    }
}

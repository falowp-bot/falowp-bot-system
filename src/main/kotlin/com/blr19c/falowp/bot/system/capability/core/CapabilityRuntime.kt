@file:Suppress("UNUSED")

package com.blr19c.falowp.bot.system.capability.core

import com.blr19c.falowp.bot.system.Log
import com.blr19c.falowp.bot.system.adapter.AdapterApplication
import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Semaphore
import tools.jackson.databind.JsonNode
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds

/**
 * 能力执行、取消和运行记录管理
 */
internal object CapabilityRuntime : Log {
    private val executions = LinkedHashMap<String, CapabilityExecution>()
    private val jobs = ConcurrentHashMap<String, Job>()
    private val permits = Semaphore(64)
    private val executor =
        CoroutineScope(Dispatchers.Default + SupervisorJob() + CoroutineExceptionHandler { _, exception ->
            log().error("能力异步执行异常", exception)
        })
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
     * 执行能力并等待结果
     */
    suspend fun invoke(
        register: CapabilityRegister,
        context: CapabilityContext,
        input: JsonNode,
        options: CapabilityOptions = CapabilityOptions(),
    ): JsonNode = coroutineScope {
        check(permits.tryAcquire()) { "能力调用数量已达上限" }
        try {
            val execution = createExecution(register.pluginId, context)
            jobs[execution.id] = currentCoroutineContext().job
            update(execution)
            execute(register, context, Json.readJsonNode(Json.toJsonString(input)), execution, options)
        } finally {
            permits.release()
        }
    }

    /**
     * 提交能力调用,通过执行ID查询结果
     */
    fun submit(
        register: CapabilityRegister,
        context: CapabilityContext,
        input: JsonNode,
        options: CapabilityOptions = CapabilityOptions(),
    ): CapabilityExecution {
        val snapshot = Json.readJsonNode(Json.toJsonString(input))
        check(permits.tryAcquire()) { "能力调用数量已达上限" }
        val execution = createExecution(register.pluginId, context)
        val job = executor.launch(start = CoroutineStart.LAZY) {
            try {
                execute(register, context, snapshot, execution, options)
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                //异常已记录在执行结果中
            }
        }
        jobs[execution.id] = job
        job.invokeOnCompletion { cause ->
            permits.release()
            jobs.remove(execution.id, job)
            val unfinished = synchronized(executions) {
                executions[execution.id]?.state == CapabilityExecutionState.RUNNING
            }
            if (unfinished) {
                update(
                    execution.copy(
                        state = if (cause != null && cause !is CancellationException) CapabilityExecutionState.FAILED
                        else CapabilityExecutionState.CANCELLED,
                        completedAt = System.currentTimeMillis(),
                        error = cause?.takeUnless { it is CancellationException }
                            ?.let { it.message ?: it.javaClass.simpleName }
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
    fun execution(id: String, context: CapabilityContext): CapabilityExecution? {
        return synchronized(executions) { executions[id] }?.takeIf { visible(it, context) }
    }

    /**
     * 查询当前调用人的执行记录
     */
    fun executions(context: CapabilityContext): List<CapabilityExecution> {
        return synchronized(executions) { executions.values.toList() }.filter { visible(it, context) }.reversed()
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
        val caller = CapabilityAuthorization.prepare(context)
        val own = execution.callerId == caller.callerId && execution.identity == caller.identity
        if (!own && caller.auth != ApiAuth.ADMINISTRATOR) return false
        if (caller.capabilities?.contains(execution.capabilityId) == false) return false
        if (caller.allowedTargets != null && execution.target?.let { it in caller.allowedTargets } != true) return false
        return CapabilityAuthorization.visible(caller, execution)
    }

    private fun createExecution(id: String, context: CapabilityContext): CapabilityExecution {
        val execution = CapabilityExecution(
            UUID.randomUUID().toString(), id, context.callerId,
            CapabilityExecutionState.RUNNING, System.currentTimeMillis(),
            target = context.target
                ?: context.botApi?.let { runCatching { AdapterApplication.targetOf(it) }.getOrNull() },
            userId = context.message?.userId ?: context.botApi?.receiveMessage?.sender?.id,
            identity = context.identity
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
                withContext(CapabilityAuthorization.bind(context)) {
                    CapabilityAuthorization.check(context, register.info, input)
                    PluginRuntime.execute(register.originalClass) { register.block(context, input) }
                }
            } ?: throw CapabilityTimeoutException()
            CapabilitySchema.validate(register.info.outputSchema, result, "返回结果")
            currentCoroutineContext().ensureActive()
            update(
                execution.copy(
                    state = CapabilityExecutionState.SUCCEEDED,
                    completedAt = System.currentTimeMillis(), result = result
                )
            )
            return result
        } catch (ex: CapabilityTimeoutException) {
            update(
                execution.copy(
                    state = CapabilityExecutionState.TIMED_OUT,
                    completedAt = System.currentTimeMillis(), error = "能力执行超时"
                )
            )
            throw ex
        } catch (ex: CancellationException) {
            update(
                execution.copy(
                    state = CapabilityExecutionState.CANCELLED,
                    completedAt = System.currentTimeMillis()
                )
            )
            throw ex
        } catch (ex: Throwable) {
            update(
                execution.copy(
                    state = CapabilityExecutionState.FAILED,
                    completedAt = System.currentTimeMillis(), error = ex.message ?: ex.javaClass.simpleName
                )
            )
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

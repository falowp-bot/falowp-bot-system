@file:Suppress("UNUSED")

package com.blr19c.falowp.bot.system.capability.core

import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import tools.jackson.databind.JsonNode
import kotlin.reflect.KClass
import tools.jackson.core.JacksonException

/**
 * 能力
 * 本次调用的工作使用coroutineScope组织,其子协程完成后调用才结束
 * BotApi.launch/async属于插件后台任务,不随本次调用完成或取消
 *
 * @param id 稳定的能力标识
 * @param inputSchema 输入参数说明
 * @param outputSchema 返回结果说明
 * @param auth 所需权限
 * @param readOnly 是否只读
 * @param originalClass 所属插件,默认使用初始化中的插件类
 * @param category 展示分类
 * @param requiresTarget 无当前会话时是否需要选择调用目标
 * @param block 执行内容(负责业务参数校验)
 */
@Suppress("SameParameterValue")
inline fun <reified I : Any, reified O : Any> capability(
    id: String,
    name: String,
    desc: String = "",
    inputSchema: JsonNode,
    outputSchema: JsonNode,
    auth: ApiAuth = ApiAuth.ORDINARY_MEMBER,
    readOnly: Boolean = false,
    originalClass: KClass<*>? = PluginRuntime.currentOwner(),
    category: String = "",
    requiresTarget: Boolean = false,
    crossinline block: suspend CapabilityContext.(I) -> O,
): CapabilityRegister {
    val info = CapabilityInfo(
        id, name, desc, inputSchema, outputSchema, auth, readOnly, category = category, requiresTarget = requiresTarget
    )
    val execute: suspend CapabilityContext.(JsonNode) -> JsonNode = { input ->
        val argument = decodeCapabilityInput { Json.readObj<I>(input) }
        Json.readJsonNode(Json.toJsonString(block(argument)))
    }
    return CapabilityRegister(info, execute, originalClass ?: execute::class)
}

/**
 * 仅转换入参解码异常,处理函数内部解析外部响应失败不归为调用参数错误
 */
@PublishedApi
internal inline fun <T> decodeCapabilityInput(decode: () -> T): T = try {
    decode()
} catch (_: JacksonException) {
    throw CapabilityException(CapabilityFailure.Reason.INVALID_INPUT)
}

/**
 * 解析实例中通过注解声明的能力,不自动注册
 * 适合由适配器或插件自行管理启停的能力,与自动注册共用参数和返回值约定
 *
 * @param instance 声明能力的实例
 * @param originalClass 能力归属
 * @param available 是否适合在当前上下文展示和调用,执行时仍需检查实际目标
 */
fun annotatedCapabilities(
    instance: Any,
    originalClass: KClass<*> = instance::class,
    available: (CapabilityContext) -> Boolean = { true }
): List<CapabilityRegister> = CapabilityAnnotations.resolve(instance, originalClass, available)

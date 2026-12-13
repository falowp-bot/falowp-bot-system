@file:Suppress("UNUSED")

package com.blr19c.falowp.bot.system.capability.core

import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import tools.jackson.databind.JsonNode
import kotlin.reflect.KClass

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
    crossinline block: suspend CapabilityContext.(I) -> O,
): CapabilityRegister {
    val info = CapabilityInfo(id, name, desc, inputSchema, outputSchema, auth, readOnly, category = category)
    val execute: suspend CapabilityContext.(JsonNode) -> JsonNode = { input ->
        Json.readJsonNode(Json.toJsonString(block(Json.readObj<I>(input))))
    }
    return CapabilityRegister(info, execute, originalClass ?: execute::class)
}

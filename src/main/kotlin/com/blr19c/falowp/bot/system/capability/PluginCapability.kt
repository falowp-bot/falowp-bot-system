@file:Suppress("UNUSED")

package com.blr19c.falowp.bot.system.capability

import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import kotlin.reflect.KClass
import tools.jackson.databind.JsonNode

/**
 * 能力
 *
 * @param id 稳定的能力标识
 * @param inputSchema 输入参数说明
 * @param outputSchema 返回结果说明
 * @param auth 所需权限
 * @param readOnly 是否只读
 * @param originalClass 所属插件,默认使用初始化中的插件类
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
    crossinline block: suspend CapabilityContext.(I) -> O,
): CapabilityRegister {
    val info = CapabilityInfo(id, name, desc, inputSchema, outputSchema, auth, readOnly)
    val execute: suspend CapabilityContext.(JsonNode) -> JsonNode = { input ->
        Json.readJsonNode(Json.toJsonString(block(Json.readObj<I>(input))))
    }
    return CapabilityRegister(info, execute, originalClass ?: execute::class)
}

package com.blr19c.falowp.bot.system.capability.system

import com.blr19c.falowp.bot.system.json.Json
import tools.jackson.databind.JsonNode

/**
 * 无指定参数的对象说明,保持允许额外字段的调用行为
 */
internal val objectSchema = Json.readJsonNode("""{"type":"object"}""")

/**
 * 构建系统能力的输入参数说明
 */
internal fun schema(properties: String, vararg required: String): JsonNode {
    return Json.readJsonNode("""{"type":"object","properties":$properties,"required":${Json.toJsonString(required)},"additionalProperties":false}""")
}

package com.blr19c.falowp.bot.system.capability

import com.blr19c.falowp.bot.system.api.ApiAuth
import tools.jackson.databind.JsonNode

/**
 * 能力信息
 *
 * @param id 稳定的能力标识
 * @param name 名称
 * @param desc 描述
 * @param inputSchema 输入参数说明(JSON Schema)
 * @param outputSchema 返回结果说明(JSON Schema)
 * @param auth 所需权限
 * @param readOnly 是否只读
 */
data class CapabilityInfo(
    val id: String,
    val name: String,
    val desc: String,
    val inputSchema: JsonNode,
    val outputSchema: JsonNode,
    val auth: ApiAuth,
    val readOnly: Boolean,
)

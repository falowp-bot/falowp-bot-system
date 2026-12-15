package com.blr19c.falowp.bot.system.capability.core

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
    /**
     * 所属插件运行ID
     */
    val pluginId: String? = null,
    /**
     * 自动生成能力对应的消息入口ID,非消息能力为null
     */
    val messagePluginId: String? = null,
    /**
     * 展示分类,不参与能力标识、权限和生命周期判断
     */
    val category: String = "",
    /**
     * 在没有当前会话的入口调用时,需要先选择机器人和会话目标
     */
    val requiresTarget: Boolean = false,
)

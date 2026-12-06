package com.blr19c.falowp.bot.system.api

/**
 * 机器人调用目标
 *
 * @param adapterId 协议适配器运行标识
 * @param botId 机器人账号
 * @param sourceId 消息接收人
 */
data class BotTarget(val adapterId: String, val botId: String, val sourceId: String) {
    init {
        require(adapterId.isNotBlank() && botId.isNotBlank() && sourceId.isNotBlank()) { "机器人调用目标不能为空" }
    }
}

package com.blr19c.falowp.bot.system.scheduling.api

import com.blr19c.falowp.bot.system.api.BotApi
import kotlin.reflect.KClass

/**
 * 定时任务支持
 */
@Suppress("SameReturnValue")
interface SchedulingBotApiSupport {

    /**
     * 协议适配器运行标识,未实现时仅支持旧的自动选择方式
     */
    fun adapterId(): String? = null

    /**
     * 机器人账号
     */
    fun botId(): String? = null


    /**
     * @param receiveId 接收人id
     */
    suspend fun supportReceive(receiveId: String): Boolean

    /**
     * @param receiveId 接收人id
     */
    suspend fun bot(receiveId: String, originalClass: KClass<*>): BotApi

    /**
     * 排序
     */
    fun order(): Int = 0

}

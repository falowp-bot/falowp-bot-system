package com.blr19c.falowp.bot.system.listener.events

import com.blr19c.falowp.bot.system.api.ReceiveMessage
import com.blr19c.falowp.bot.system.plugin.Plugin


/**
 * 发送帮助事件
 */
data class HelpEvent(
    /**
     * 来源
     */
    override val source: ReceiveMessage.Source,
    /**
     * 触发人
     */
    override val actor: ReceiveMessage.User,
    /**
     * 显示隐藏插件
     */
    val showHidden: Boolean = false,

    /**
     * 显示禁用插件
     */
    val showDisable: Boolean = true,

    /**
     * 查询的功能名或别名。传 null 时获取目录，空白名称不匹配任何详情
     */
    val pluginName: String? = null
) : Plugin.Listener.Event

package com.blr19c.falowp.bot.system.plugin

import com.blr19c.falowp.bot.system.api.ReceiveMessage

/**
 * 标记由框架加载和管理的单例工具，声明目标必须是 object
 */
annotation class PluginUtils

/**
 * 插件
 */
@Suppress("UNUSED")
annotation class Plugin(
    /**
     * 插件名称
     */
    val name: String,
    /**
     * 插件简介，支持 HTML。需要结构化详情时可实现 [com.blr19c.falowp.bot.system.plugin.help.HelpProvider]
     * 图片相对路径以插件包对应的资源目录为准
     */
    val desc: String = "",
    /**
     * 帮助目录按标签分组
     */
    val tag: String = "其他",
    /**
     * 是否启用
     */
    val enable: Boolean = true,
    /**
     * 是否隐藏
     */
    val hidden: Boolean = false,
    /**
     * 二级帮助的别名正则，仅用于匹配帮助事件中的功能名
     * 注册名精确匹配和忽略空白、大小写的匹配均未命中时，才对去除首尾空白的功能名进行完整匹配
     * 空白或无效表达式不参与匹配，多个候选同时命中时不返回详情
     */
    val helpRegex: String = "",
) {

    /**
     * 监听器
     */
    interface Listener {

        /**
         * 事件
         */
        interface Event {
            /**
             * 来源
             */
            val source: ReceiveMessage.Source

            /**
             * 触发人
             */
            val actor: ReceiveMessage.User
        }

        /**
         * 在执行期间注入
         */
        interface Hook
    }
}
package com.blr19c.falowp.bot.system.listener.hooks

import com.blr19c.falowp.bot.system.plugin.Plugin

/**
 * 消息权限不足。终止或替换此钩子只影响拒绝提示，不能恢复原消息处理
 */
data class NoAuthorizationHook(val messagePluginExecutionHook: MessagePluginExecutionHook) : Plugin.Listener.Hook

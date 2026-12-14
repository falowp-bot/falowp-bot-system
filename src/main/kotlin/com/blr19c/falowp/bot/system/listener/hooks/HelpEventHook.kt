package com.blr19c.falowp.bot.system.listener.hooks

import com.blr19c.falowp.bot.system.plugin.Plugin
import com.blr19c.falowp.bot.system.plugin.PluginInfo

/**
 * 帮助渲染前可替换本次可见的插件列表，终止钩子可阻止回复
 */
data class HelpEventHook(var pluginInfo: List<PluginInfo>) : Plugin.Listener.Hook
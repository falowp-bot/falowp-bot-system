package com.blr19c.falowp.bot.system.plugin.help

import com.blr19c.falowp.bot.system.Log
import com.blr19c.falowp.bot.system.listener.events.HelpEvent
import com.blr19c.falowp.bot.system.plugin.Plugin
import com.blr19c.falowp.bot.system.plugin.PluginInfo
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import java.util.regex.PatternSyntaxException

/**
 * 从帮助钩子筛选后的插件中生成页面，目录和详情共用可见性规则
 */
internal suspend fun HelpEvent.resolvePage(plugins: List<PluginInfo>): HelpPage? {
    val visible = plugins.mapNotNull { info ->
        if (info.plugin.hidden && !showHidden) return@mapNotNull null
        val enabled = info.enabled
        if (!enabled && !showDisable) return@mapNotNull null
        Entry(info, enabled)
    }
    val name = pluginName?.trim() ?: return HelpPage.Menu(visible.map { it.item() })
    if (name.isEmpty()) return null
    val entry = visible.resolve(name) ?: return null
    val provider = entry.info.instance as? HelpProvider
    if (!entry.enabled || provider == null) return HelpPage.Detail(entry.item(), null)

    // 读取详情前若插件被停用，按事件设置隐藏或仅展示静态简介
    val content = PluginRuntime.executeIfEnabled(provider::class) { provider.help }
    if (content != null) return HelpPage.Detail(entry.item(), content)
    return if (showDisable) HelpPage.Detail(HelpItem(entry.info, false), null) else null
}

/**
 * 注册名优先于别名，同级匹配有歧义时不选取插件，也不降级匹配
 */
private fun List<Entry>.resolve(name: String): Entry? {
    val exact = filter { it.info.plugin.name == name }
    if (exact.isNotEmpty()) return exact.singleOrNull()
    val key = name.filterNot(Char::isWhitespace)
    val matches = filter { it.info.helpName.key.equals(key, ignoreCase = true) }
    if (matches.isNotEmpty()) return matches.singleOrNull()
    return singleOrNull { it.info.helpName.alias?.matches(name) == true }
}

private class Entry(val info: PluginInfo, val enabled: Boolean) {
    fun item() = HelpItem(info, enabled)
}

/**
 * 加载插件时生成匹配键并编译别名正则，表达式无效时仍可通过注册名查找
 */
internal class HelpName(plugin: Plugin) : Log {
    val key = plugin.name.filterNot(Char::isWhitespace)
    val alias = try {
        plugin.helpRegex.takeIf { it.isNotBlank() }?.toRegex()
    } catch (ex: PatternSyntaxException) {
        log().warn("插件「${plugin.name}」的二级帮助正则无效，已忽略别名", ex)
        null
    }
}

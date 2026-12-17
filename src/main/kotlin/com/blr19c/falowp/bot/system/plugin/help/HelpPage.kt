package com.blr19c.falowp.bot.system.plugin.help

import com.blr19c.falowp.bot.system.plugin.PluginInfo
import com.blr19c.falowp.bot.system.utils.ScanUtils

/**
 * 本次帮助事件可见的插件及其运行状态
 */
class HelpItem internal constructor(info: PluginInfo, val enabled: Boolean) {
    internal val owner = info.instance::class
    val plugin = info.plugin
    val name = if (enabled) plugin.name else "${plugin.name}（已停用）"

    /**
     * 供渲染器解析插图的插件资源根目录
     */
    @Suppress("unused")
    val resourceDirectory = ScanUtils.pluginPath(owner)
}

/**
 * 插件帮助内容
 * 目录和详情均保留原始插件信息，便于渲染器选择展示方式
 */
sealed class HelpPage(val title: String) {

    /**
     * 按插件标签分组的功能目录
     */
    class Menu internal constructor(items: List<HelpItem>) : HelpPage("功能菜单") {
        @Suppress("unused")
        val groups = items.groupBy { it.plugin.tag.ifBlank { "其他" } }
    }

    /**
     * 插件详情，渲染器共用本次请求的内容快照
     */
    class Detail internal constructor(val item: HelpItem, content: HelpContent?) : HelpPage(item.name) {
        val content = content?.takeIf { it.hero != null || it.blocks.isNotEmpty() } ?: help {
            html(item.plugin.desc.ifBlank { "暂无使用说明" })
        }
    }
}

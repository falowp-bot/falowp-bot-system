package com.blr19c.falowp.bot.system.plugin.event

import com.blr19c.falowp.bot.system.api.BotApi
import com.blr19c.falowp.bot.system.api.SendMessage
import com.blr19c.falowp.bot.system.api.SourceTypeEnum.GROUP
import com.blr19c.falowp.bot.system.api.SourceTypeEnum.PRIVATE
import com.blr19c.falowp.bot.system.expand.encodeToBase64String
import com.blr19c.falowp.bot.system.listener.events.HelpEvent
import com.blr19c.falowp.bot.system.listener.hooks.HelpEventHook
import com.blr19c.falowp.bot.system.plugin.PluginInfo
import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import com.blr19c.falowp.bot.system.plugin.help.HelpItem
import com.blr19c.falowp.bot.system.plugin.help.HelpPage
import com.blr19c.falowp.bot.system.plugin.help.HelpProvider
import com.blr19c.falowp.bot.system.plugin.help.render
import com.blr19c.falowp.bot.system.plugin.hook.withPluginHook
import com.blr19c.falowp.bot.system.web.WebServer
import io.ktor.server.response.*
import io.ktor.server.routing.*

/**
 * 帮助事件与插件目录
 */
class PluginHelp(pluginList: List<PluginInfo>) : suspend (BotApi, HelpEvent) -> Unit {
    private val plugins = pluginList.sortedBy { it.plugin.name }

    init {
        WebServer.registerRoute {
            post("/plugins") {
                call.respond(plugins.filterNot { it.plugin.hidden }.map {
                    mapOf("name" to it.plugin.name, "desc" to it.plugin.desc, "enable" to it.enabled())
                })
            }
        }
    }

    /**
     * 帮助钩子包围完整的处理过程，允许在渲染前修改列表或终止本次回复
     */
    override suspend fun invoke(botApi: BotApi, helpEvent: HelpEvent) {
        val hook = HelpEventHook(plugins)
        withPluginHook(botApi, hook) {
            val page = helpEvent.page(hook.pluginInfo)
            val message = if (page == null) {
                SendMessage.builder("没有此功能的帮助").build()
            } else {
                SendMessage.builder().image(page.render().encodeToBase64String()).build()
            }
            when (helpEvent.source.type) {
                GROUP -> botApi.sendGroup(message, sourceId = helpEvent.source.id)
                PRIVATE -> botApi.sendPrivate(message, sourceId = helpEvent.source.id)
                else -> {}
            }
        }
    }

    /**
     * 目录和详情共用可见性规则，仅在请求指定插件时读取详情
     */
    private suspend fun HelpEvent.page(plugins: List<PluginInfo>): HelpPage? {
        val items = mutableListOf<HelpItem>()
        for (info in plugins) {
            if (info.plugin.hidden && !showHidden) continue
            if (pluginName != null && info.plugin.name != pluginName) continue
            val enabled = info.enabled()
            if (!enabled && !showDisable) continue
            val item = HelpItem(info, enabled)
            if (pluginName != null) return detail(info, item)
            items.add(item)
        }
        return if (pluginName == null) HelpPage.Menu(items) else null
    }

    /**
     * 读取详情期间若插件被停用，按事件的可见性设置隐藏或仅展示静态简介
     */
    private suspend fun HelpEvent.detail(info: PluginInfo, item: HelpItem): HelpPage.Detail? {
        val provider = info.instance as? HelpProvider
        if (!item.enabled || provider == null) return HelpPage.Detail(item, null)
        val content = PluginRuntime.executeIfEnabled(provider::class) { provider.help }
        if (content != null) return HelpPage.Detail(item, content)
        return if (showDisable) HelpPage.Detail(HelpItem(info, false), null) else null
    }

    private fun PluginInfo.enabled(): Boolean {
        return plugin.enable && PluginRuntime.enabled(instance::class)
    }
}

package com.blr19c.falowp.bot.system.plugin.event

import com.blr19c.falowp.bot.system.api.BotApi
import com.blr19c.falowp.bot.system.api.SendMessage
import com.blr19c.falowp.bot.system.api.SourceTypeEnum.GROUP
import com.blr19c.falowp.bot.system.api.SourceTypeEnum.PRIVATE
import com.blr19c.falowp.bot.system.listener.events.HelpEvent
import com.blr19c.falowp.bot.system.listener.hooks.HelpEventHook
import com.blr19c.falowp.bot.system.plugin.PluginInfo
import com.blr19c.falowp.bot.system.plugin.help.render
import com.blr19c.falowp.bot.system.plugin.help.resolvePage
import com.blr19c.falowp.bot.system.plugin.hook.withPluginHook
import com.blr19c.falowp.bot.system.systemText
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
                    mapOf("name" to it.plugin.name, "desc" to it.plugin.desc, "enable" to it.enabled)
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
            val page = helpEvent.resolvePage(hook.pluginInfo)
            val message = if (page == null) {
                val hint = systemText("helpNotFound", "name" to helpEvent.pluginName)
                if (hint.isBlank()) return@withPluginHook
                SendMessage { text(hint) }
            } else {
                SendMessage { image(page.render()) }
            }
            when (helpEvent.source.type) {
                GROUP -> botApi.sendGroup(message, sourceId = helpEvent.source.id)
                PRIVATE -> botApi.sendPrivate(message, sourceId = helpEvent.source.id)
                else -> {}
            }
        }
    }
}

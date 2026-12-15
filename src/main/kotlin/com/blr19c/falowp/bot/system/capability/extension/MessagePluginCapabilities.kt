package com.blr19c.falowp.bot.system.capability.extension

import com.blr19c.falowp.bot.system.adapter.AdapterApplication
import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.api.BotApi
import com.blr19c.falowp.bot.system.api.BotSelf
import com.blr19c.falowp.bot.system.api.SendMessageChain
import com.blr19c.falowp.bot.system.api.SourceTypeEnum
import com.blr19c.falowp.bot.system.capability.core.CapabilityContext
import com.blr19c.falowp.bot.system.capability.core.CapabilityInfo
import com.blr19c.falowp.bot.system.capability.core.CapabilityRegister
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.plugin.PluginManagement
import com.blr19c.falowp.bot.system.plugin.PluginManagement.invokeMessagePlugin
import com.blr19c.falowp.bot.system.plugin.message.MessagePluginRegister
import java.util.concurrent.ConcurrentHashMap

/**
 * 将已注册的消息入口自动提供为独立能力,不要求插件重复声明
 */
internal object MessagePluginCapabilities {
    private val registers = ConcurrentHashMap<String, CapabilityRegister>()
    private val inputSchema = Json.readJsonNode(
        """
        {
          "type": "object",
          "properties": {
            "args": {
              "type": "array", "items": {"type": "string"}, "default": [],
              "description": "按处理函数参数顺序传入,通常对应正则捕获组;不会从消息中自动提取"
            }
          },
          "additionalProperties": false
        }
        """
    )
    private val outputSchema = Json.readJsonNode(
        """
        {
          "type": "object",
          "properties": {
            "completed": {"type": "boolean", "description": "消息处理函数已返回,不代表后台任务已经结束"},
            "replyByPlugin": {"type": "boolean", "description": "由插件自行处理回复,调用方无需重复回答"}
          },
          "required": ["completed", "replyByPlugin"]
        }
        """
    )

    /**
     * 能力ID跟随消息注册器ID,在同一次注册生命周期内保持不变
     */
    fun register(plugin: MessagePluginRegister) {
        if (registers.containsKey(plugin.pluginId)) return
        val info = CapabilityInfo(
            id = "plugin.message.${plugin.pluginId}",
            name = plugin.plugin.name,
            desc = buildString {
                append(plugin.plugin.desc)
                append("; 标签:${plugin.plugin.tag}")
                append("; 匹配规则:${plugin.match.regex?.pattern ?: "无固定正则"}")
                append("; 来源类型:${plugin.match.sourceType ?: "不限"}")
                append("; 消息类型:${plugin.match.messageType ?: "不限"}")
                append("; 适配器:${plugin.match.adapterId ?: "不限"}")
                append("; 显式调用不检查正则和@条件,仍检查权限与其他场景条件;插件自行回复或进入多轮交互")
            },
            inputSchema = inputSchema,
            outputSchema = outputSchema,
            auth = plugin.match.auth ?: ApiAuth.ORDINARY_MEMBER,
            readOnly = false,
            messagePluginId = plugin.pluginId,
            category = plugin.plugin.tag.takeUnless { it.isBlank() || it == "其他" } ?: "消息插件"
        )
        val register = CapabilityRegister(info, { input ->
            val args = input.path("args").iterator().asSequence().map { it.asString() }.toList()
            val bot = resolveMessageBotApi(plugin.originalClass)
            bot.withAuth(auth).invokeMessagePlugin(plugin.pluginId, args.toTypedArray())
            Json.readJsonNode("""{"completed":true,"replyByPlugin":true}""")
        }, plugin.originalClass, { context -> available(plugin, context) })
        register.register()
        registers[plugin.pluginId] = register
    }

    /**
     * 保留原消息和附件,将插件读取到的权限收窄到调用方上限
     */
    private fun BotApi.withAuth(auth: ApiAuth): BotApi {
        if (receiveMessage.sender.auth.code <= auth.code) return this
        val delegate = this
        val message = receiveMessage.copy(sender = receiveMessage.sender.copy(auth = auth))
        return object : BotApi(message, originalClass) {
            override suspend fun self(): BotSelf = delegate.self()

            override suspend fun sendGroup(
                vararg sendMessageChain: SendMessageChain, sourceId: String, reference: Boolean, forward: Boolean
            ) = delegate.sendGroup(*sendMessageChain, sourceId = sourceId, reference = reference, forward = forward)

            override suspend fun sendPrivate(
                vararg sendMessageChain: SendMessageChain, sourceId: String, reference: Boolean, forward: Boolean
            ) = delegate.sendPrivate(*sendMessageChain, sourceId = sourceId, reference = reference, forward = forward)

            override suspend fun sendAllGroup(
                vararg sendMessageChain: SendMessageChain, reference: Boolean, forward: Boolean
            ) = delegate.sendAllGroup(*sendMessageChain, reference = reference, forward = forward)
        }
    }

    /**
     * 消息入口注销时同步撤销能力,插件停用由能力生命周期统一检查
     */
    fun unregister(plugin: MessagePluginRegister) {
        registers.remove(plugin.pluginId)?.unregister()
    }

    /**
     * 根据已知上下文筛选工具,自定义匹配仍在真实调用时由原消息入口检查
     * 消息入口只在有发送者和会话的上下文中提供,管理端通过消息列表查看注册信息
     */
    private fun available(plugin: MessagePluginRegister, context: CapabilityContext): Boolean {
        if (PluginManagement.messagePluginInfos()
                .none { (val pluginId, val pluginEnable) -> pluginId == plugin.pluginId && pluginEnable }
        ) return false
        val received = context.botApi?.receiveMessage?.takeIf { context.target == null }
        val message = context.message
        if (received == null && message == null) return false
        val sourceType = message?.sourceType ?: received?.source?.type
        val userId = message?.userId ?: received?.sender?.id
        if (userId.isNullOrBlank() || (received != null && received.source.id.isBlank())) return false
        if (sourceType != SourceTypeEnum.PRIVATE && sourceType != SourceTypeEnum.GROUP) return false
        val adapterId = received?.adapter?.id ?: context.target?.let { (val adapterId, val botId) ->
            AdapterApplication.botInfos().singleOrNull {
                it["adapterId"] == adapterId && it["botId"] == botId
            }?.get("messageAdapterId")
        }
        (
            val requiredSourceType = sourceType,
            val allowedSenders = sendId,
            val requiredAdapterId = adapterId,
            val requiredMessageType = messageType
        ) = plugin.match
        return (requiredSourceType == null || requiredSourceType == sourceType)
                && (allowedSenders == null || userId in allowedSenders)
                && (requiredAdapterId == null || adapterId == null || requiredAdapterId == adapterId)
                && (requiredMessageType == null || received == null || requiredMessageType == received.messageType)
    }
}

package com.blr19c.falowp.bot.system.capability.extension

import com.blr19c.falowp.bot.system.api.*
import com.blr19c.falowp.bot.system.capability.SystemCapabilities
import com.blr19c.falowp.bot.system.capability.annotation.Capability
import com.blr19c.falowp.bot.system.capability.annotation.CapabilityCategory
import com.blr19c.falowp.bot.system.capability.annotation.CapabilityParam
import com.blr19c.falowp.bot.system.capability.core.CapabilityContext
import com.blr19c.falowp.bot.system.resource.MediaResource
import tools.jackson.databind.JsonNode
import java.net.URI

/**
 * BotApi操作入口,机器人解析和消息发送复用现有实现
 */
@CapabilityCategory("机器人")
internal object BotApiCapabilities {
    /**
     * 获取机器人自身信息
     */
    @Capability(
        requiresTarget = true,
        id = "system.bot.self", name = "机器人自身信息",
        desc = "获取调用上下文所选机器人的账号、昵称和头像信息",
        auth = ApiAuth.ORDINARY_MEMBER, readOnly = true
    )
    suspend fun CapabilityContext.self(): SelfInfo {
        val self = resolveBotApi(SystemCapabilities::class).self()
        return SelfInfo(self.id, self.nickname, self.avatar.urlOrNull().orEmpty())
    }

    /**
     * 发送群聊消息
     */
    @Capability(
        requiresTarget = true,
        id = "system.bot.sendGroup", name = "发送群聊消息",
        desc = "调用 BotApi.sendGroup 向群聊发送消息链，指定 target 时，接收方必须与 target 一致。接口返回后仍无法确认对方是否收到",
        inputSchema = SEND_SCHEMA,
        auth = ApiAuth.ADMINISTRATOR
    )
    @CapabilityParam(name = "messages", desc = "消息链数组，每条消息链中的元素按发送顺序排列")
    @CapabilityParam(name = "sourceId", desc = "接收消息的群 ID，省略时使用当前目标")
    @CapabilityParam(name = "reference", desc = "是否引用原消息，引用时需要包含原消息的 BotApi 上下文")
    @CapabilityParam(name = "forward", desc = "是否以转发形式发送，需适配器支持")
    suspend fun CapabilityContext.sendGroup(
        messages: JsonNode, sourceId: String? = null,
        reference: Boolean = false, forward: Boolean = false
    ): SendResult {
        val chains = messageChains(messages)
        val bot = sendingBot(reference)
        val recipient = recipient(bot, sourceId, SourceTypeEnum.GROUP)
        bot.sendGroup(*chains, sourceId = recipient, reference = reference, forward = forward)
        return SendResult()
    }

    /**
     * 发送私聊消息
     */
    @Capability(
        requiresTarget = true,
        id = "system.bot.sendPrivate", name = "发送私聊消息",
        desc = "调用 BotApi.sendPrivate 向私聊发送消息链，指定 target 时，接收方必须与 target 一致。接口返回后仍无法确认对方是否收到",
        inputSchema = SEND_SCHEMA,
        auth = ApiAuth.ADMINISTRATOR
    )
    @CapabilityParam(name = "messages", desc = "消息链数组，每条消息链中的元素按发送顺序排列")
    @CapabilityParam(name = "sourceId", desc = "接收消息的用户 ID，省略时使用当前目标")
    @CapabilityParam(name = "reference", desc = "是否引用原消息，引用时需要包含原消息的 BotApi 上下文")
    @CapabilityParam(name = "forward", desc = "是否以转发形式发送，需适配器支持")
    suspend fun CapabilityContext.sendPrivate(
        messages: JsonNode, sourceId: String? = null,
        reference: Boolean = false, forward: Boolean = false
    ): SendResult {
        val chains = messageChains(messages)
        val bot = sendingBot(reference)
        val recipient = recipient(bot, sourceId, SourceTypeEnum.PRIVATE)
        bot.sendPrivate(*chains, sourceId = recipient, reference = reference, forward = forward)
        return SendResult()
    }

    /**
     * 回复当前消息
     */
    @Capability(
        requiresTarget = true,
        id = "system.bot.sendReply", name = "回复当前消息",
        desc = "用消息链回复可信上下文中的群聊或私聊，不能更换接收人。普通成员可用，仍受能力范围和扩展授权限制。非管理员发送媒体时仅支持 HTTP、HTTPS 地址和 Base64 编码的图片",
        inputSchema = REPLY_SCHEMA,
        auth = ApiAuth.ORDINARY_MEMBER
    )
    @CapabilityParam(name = "messages", desc = "消息链数组，每条消息链中的元素按发送顺序排列")
    @CapabilityParam(name = "reference", desc = "是否引用原消息，引用时需要包含原消息的 BotApi 上下文")
    @CapabilityParam(name = "forward", desc = "是否以转发形式发送，需适配器支持")
    suspend fun CapabilityContext.sendReply(
        messages: JsonNode, reference: Boolean = false, forward: Boolean = false
    ): SendResult {
        val chains = messageChains(messages)
        checkReference(reference)
        val bot = resolveMessageBotApi(SystemCapabilities::class)
        recipient(bot, null, bot.receiveMessage.source.type)
        bot.sendReply(*chains, reference = reference, forward = forward)
        return SendResult()
    }

    /**
     * 发送给所有群聊
     */
    @Capability(
        requiresTarget = true,
        id = "system.bot.sendAllGroup", name = "向所有群聊发送消息",
        desc = "调用 BotApi.sendAllGroup 向所选机器人所在的所有群广播。调用者必须具备不受目标范围限制的权限，实际群列表和支持情况由适配器决定",
        inputSchema = REPLY_SCHEMA,
        auth = ApiAuth.ADMINISTRATOR
    )
    @CapabilityParam(name = "messages", desc = "消息链数组，每条消息链中的元素按发送顺序排列")
    @CapabilityParam(name = "reference", desc = "是否引用原消息，引用时需要包含原消息的 BotApi 上下文")
    @CapabilityParam(name = "forward", desc = "是否以转发形式发送，需适配器支持")
    suspend fun CapabilityContext.sendAllGroup(
        messages: JsonNode, reference: Boolean = false, forward: Boolean = false
    ): SendResult {
        if (allowedTargets != null) throw SecurityException("受目标范围限制时不能发送所有群聊")
        val chains = messageChains(messages)
        sendingBot(reference).sendAllGroup(*chains, reference = reference, forward = forward)
        return SendResult()
    }

    /**
     * 将消息JSON交给现有构建器,外层数组对应多条消息链,内层保留消息元素顺序
     */
    private fun CapabilityContext.messageChains(messages: JsonNode): Array<SendMessageChain> {
        require(messages.isArray && !messages.isEmpty) { "消息链不能为空" }
        return messages.iterator().asSequence().map { elements ->
            require(elements.isArray && !elements.isEmpty) { "消息链不能为空" }
            SendMessage {
                elements.forEach { element -> appendElement(this, element) }
            }
        }.toList().toTypedArray()
    }

    /**
     * 能力调用与 Kotlin DSL 共用消息构建器，按元素类型检查参数及媒体读取权限
     */
    private fun CapabilityContext.appendElement(builder: SendMessage.Builder, element: JsonNode) {
        val type = element.path("type").asString("")
        val value = element.path("value").asString("")
        val name = element.path("name").asString("").ifBlank { null }
        val emojiType = element.path("emojiType").asString("")
        val display = element.path("display").asString("")
        require(type == "EMOJI" || emojiType.isEmpty() && display.isEmpty()) { "非表情消息不能指定表情属性" }
        require(name == null || type == "FILE") { "只有文件消息可以指定文件名" }
        require(value.isNotBlank()) { "消息内容不能为空" }
        when (type) {
            "TEXT" -> builder.text(value)
            "AT" -> builder.at(value)
            "NUDGE" -> builder.nudge(value)
            "EMOJI" -> builder.emoji(value, emojiType, display)
            "IMAGE" -> {
                checkMedia(type, value)
                builder.image(value)
            }

            "VOICE", "VIDEO", "FILE" -> {
                checkMedia(type, value)
                val resource = MediaResource.uri(URI(value))
                when (type) {
                    "VOICE" -> builder.voice(resource)
                    "VIDEO" -> builder.video(resource)
                    else -> builder.file(resource, name ?: resource.metadata.name ?: "file")
                }
            }

            else -> throw IllegalArgumentException("不支持的消息类型 $type")
        }
    }

    /**
     * 普通消息回复不授予读取服务器文件的权限,本地媒体由管理员或可信插件处理
     */
    private fun CapabilityContext.checkMedia(type: String, value: String) {
        if (auth == ApiAuth.ADMINISTRATOR) return
        if (type == "IMAGE" && value.length % 4 == 0 && value.matches(Regex("[A-Za-z0-9+/]+={0,2}"))) return
        val uri = runCatching { URI(value) }.getOrNull()
        require(uri?.scheme?.lowercase() in setOf("http", "https") && !uri?.host.isNullOrBlank()) {
            "普通成员的媒体回复仅支持HTTP、HTTPS地址及图片Base64"
        }
    }

    /**
     * 解析当前机器人,引用消息不能使用重新构造的会话代替原消息
     */
    private suspend fun CapabilityContext.sendingBot(reference: Boolean): BotApi {
        checkReference(reference)
        return resolveBotApi(SystemCapabilities::class)
    }

    private fun CapabilityContext.checkReference(reference: Boolean) {
        require(!reference || target == null && botApi != null) { "当前调用没有可引用的原消息" }
    }

    /**
     * 检查实际接收人,受限调用不能切换同一ID对应的群聊和私聊场景
     */
    private fun CapabilityContext.recipient(bot: BotApi, sourceId: String?, sourceType: SourceTypeEnum): String {
        val recipient = sourceId ?: target?.sourceId ?: bot.receiveMessage.source.id
        require(recipient.isNotBlank()) { "接收人不能为空" }
        require(target == null || target.sourceId == recipient) { "接收人与调用目标不一致" }
        checkTarget(recipient)
        if (allowedTargets != null) {
            val expectedType = message?.sourceType ?: bot.receiveMessage.source.type
            if (sourceType != expectedType) throw SecurityException("不能改变调用目标的会话类型")
        }
        return recipient
    }

    /**
     * 发送接口完成状态
     */
    @CapabilityParam(desc = "发送接口的执行结果")
    data class SendResult(
        @CapabilityParam(desc = "发送接口已返回，无法据此确认送达或已读")
        val completed: Boolean = true,
    )

    /**
     * 对外提供的机器人信息
     */
    @CapabilityParam(desc = "当前机器人的自身信息")
    data class SelfInfo(
        @CapabilityParam(desc = "机器人账号 ID") val id: String,
        @CapabilityParam(desc = "机器人昵称") val nickname: String,
        @CapabilityParam(desc = "头像网络地址，未提供时为空") val avatar: String,
    )

    /**
     * 手写消息链说明,不要求消息接口支持多态反序列化
     * 非空消息链和表情专用属性在构建时校验
     */
    private const val MESSAGE_PROPERTIES = """
        "messages": {
          "type": "array",
          "description": "非空消息链数组，每条消息链是按发送顺序排列的非空消息元素数组",
          "items": {
            "type": "array",
            "items": {
              "type": "object",
              "properties": {
                "type": {
                  "type": "string",
                  "enum": ["TEXT", "AT", "IMAGE", "VOICE", "VIDEO", "FILE", "NUDGE", "EMOJI"],
                  "description": "消息元素类型，原生展示形式由适配器决定"
                },
                "value": {
                  "type": "string",
                  "description": "文本、用户或表情 ID、媒体 URI，图片也支持 Base64"
                },
                "name": {"type": "string", "description": "文件名，仅 FILE 可用"},
                "emojiType": {"type": "string", "description": "表情类型，仅 EMOJI 使用", "default": ""},
                "display": {"type": "string", "description": "表情展示文本，仅 EMOJI 使用", "default": ""}
              },
              "required": ["type", "value"],
              "additionalProperties": false
            }
          }
        },
        "reference": {"type": "boolean", "description": "是否引用原消息，需要原始消息上下文", "default": false},
        "forward": {"type": "boolean", "description": "是否以转发形式发送，具体支持情况由适配器决定", "default": false}
    """

    /**
     * 指定接收人的发送参数
     */
    private const val SEND_SCHEMA = """
        {
          "type": "object",
          "properties": {
    """ + MESSAGE_PROPERTIES + """,
            "sourceId": {"type": ["string", "null"], "description": "接收群或用户 ID，省略或 null 时使用当前目标"}
          },
          "required": ["messages"],
          "additionalProperties": false
        }
    """

    /**
     * 回复和广播参数,不允许指定接收人
     */
    private const val REPLY_SCHEMA = """
        {
          "type": "object",
          "properties": {
    """ + MESSAGE_PROPERTIES + """
          },
          "required": ["messages"],
          "additionalProperties": false
        }
    """
}

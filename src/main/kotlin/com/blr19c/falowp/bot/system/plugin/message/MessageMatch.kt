package com.blr19c.falowp.bot.system.plugin.message

import com.blr19c.falowp.bot.system.api.ApiAuth
import com.blr19c.falowp.bot.system.api.MessageDsl
import com.blr19c.falowp.bot.system.api.MessageTypeEnum
import com.blr19c.falowp.bot.system.api.ReceiveMessage
import com.blr19c.falowp.bot.system.api.SourceTypeEnum
import kotlin.reflect.KClass
import kotlin.reflect.full.safeCast

/**
 * 消息类插件匹配规则
 */
data class MessageMatch(
    /**
     * 正则匹配内容
     */
    val regex: Regex? = null,
    /**
     * 权限
     */
    val auth: ApiAuth? = null,
    /**
     * true时仅响应群聊@机器人或私聊,false/null不限制
     */
    val atMe: Boolean? = null,
    /**
     * 匹配发送人
     */
    val sendId: List<String>? = null,
    /**
     * 匹配消息来源
     */
    val sourceType: SourceTypeEnum? = null,
    /**
     * 匹配消息主类型或其中一个内容类型
     */
    val messageType: MessageTypeEnum? = null,
    /**
     * 来自的适配器
     */
    val adapterId: String? = null,
    /**
     * 自定义匹配
     */
    val customBlock: ((ReceiveMessage) -> Boolean)? = null,
) {

    /**
     * 消息匹配规则构建器
     */
    @MessageDsl
    @Suppress("unused")
    class Build(private var match: MessageMatch = allMatch()) {
        private var adapterFilter: ((Any) -> Boolean)? = null

        /**
         * 设置是否仅匹配at机器人的消息
         */
        fun atMe(enabled: Boolean = true) = apply {
            match = match.copy(atMe = enabled)
        }

        /**
         * 设置权限匹配
         */
        fun auth(auth: ApiAuth) = apply {
            match = match.copy(auth = auth)
        }

        /**
         * 设置正则匹配
         */
        fun regex(regex: Regex) = apply {
            match = match.copy(regex = regex)
        }

        /**
         * 设置发送人匹配
         */
        fun sendId(vararg ids: String) = apply {
            match = match.copy(sendId = ids.toList())
        }

        /**
         * 设置来源类型匹配
         */
        fun sourceType(type: SourceTypeEnum) = apply {
            match = match.copy(sourceType = type)
        }

        /**
         * 设置消息类型匹配
         */
        fun messageType(type: MessageTypeEnum) = apply {
            match = match.copy(messageType = type)
        }

        /**
         * 设置适配器匹配
         */
        fun adapterId(id: String) = apply {
            require(id.isNotBlank()) { "适配器标识不能为空" }
            require(match.adapterId == null || match.adapterId == id) { "同一条规则不能指定多个适配器" }
            match = match.copy(adapterId = id)
        }

        /**
         * 仅在适配器和挂载数据类型均匹配时检查平台消息
         */
        fun <T : Any> adapter(id: String, type: KClass<T>, predicate: T.() -> Boolean) = apply {
            adapterId(id)
            val previous = adapterFilter
            adapterFilter = { data ->
                previous?.invoke(data) != false && type.safeCast(data)?.let(predicate) == true
            }
        }

        /**
         * 设置自定义匹配
         */
        fun custom(customBlock: (ReceiveMessage) -> Boolean) = apply {
            match = match.copy(customBlock = customBlock)
        }

        /**
         * 追加自定义匹配
         */
        fun appendCustom(customBlock: (ReceiveMessage) -> Boolean) = apply {
            match = match.copy(
                customBlock = match.customBlock?.let { prev ->
                    { msg -> prev(msg) && customBlock(msg) }
                } ?: customBlock
            )
        }

        /**
         * 构建匹配规则
         */
        fun build(): MessageMatch {
            val filter = adapterFilter ?: return match
            val custom = match.customBlock
            return match.copy(customBlock = { message ->
                filter(message.adapter.data) && custom?.invoke(message) != false
            })
        }
    }

    companion object {
        /**
         * 组合消息匹配条件，所有条件均满足时触发插件
         */
        inline fun build(block: Build.() -> Unit): MessageMatch = Build().apply(block).build()

        /**
         * 匹配全部消息
         */
        fun allMatch(): MessageMatch {
            return MessageMatch()
        }
    }

    /**
     * 未声明最低权限时允许所有发送者
     */
    internal fun allows(role: ApiAuth): Boolean = auth == null || role.code >= auth.code

    /**
     * 检查消息是否匹配。未授权时不执行自定义条件
     */
    fun checkMath(receiveMessage: ReceiveMessage): Boolean {
        return allows(receiveMessage.sender.auth) && matchesInput(receiveMessage)
                && customBlock?.invoke(receiveMessage) != false
    }

    /**
     * 只有能通过声明式条件确定的指令才提示权限不足，避免对普通消息或未验证的自定义条件作出响应
     */
    internal fun deniedCommand(message: ReceiveMessage): Boolean {
        return regex != null && customBlock == null && !allows(message.sender.auth) && matchesInput(message)
    }

    private fun matchesInput(message: ReceiveMessage): Boolean {
        return sendId?.contains(message.sender.id) != false
                && (sourceType == null || sourceType == message.source.type)
                && (messageType == null || message.hasType(messageType))
                && (adapterId == null || adapterId == message.adapter.id)
                && (atMe != true || message.atMe())
                && regex?.matches(message.content.message) != false
    }
}

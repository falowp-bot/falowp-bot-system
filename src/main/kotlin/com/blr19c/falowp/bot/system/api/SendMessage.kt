package com.blr19c.falowp.bot.system.api

import com.blr19c.falowp.bot.system.listener.events.NudgeEvent
import com.blr19c.falowp.bot.system.resource.MediaResource
import java.net.URI
import java.util.*

/**
 * 消息链中的一个发送元素，适配器可实现此接口扩展消息类型
 */
interface SendMessage {

    companion object {
        /**
         * 按声明顺序构建一条消息链。构建期间不读取媒体，也不发送消息
         */
        inline operator fun invoke(block: Builder.() -> Unit): SendMessageChain = builder().apply(block).build()

        /**
         * 创建包含文本内容的消息链构建器
         */
        fun builder(content: String): Builder {
            return Builder().text(content)
        }

        /**
         * 创建消息链构建器
         */
        fun builder(): Builder {
            return Builder()
        }
    }

    /**
     * 消息链构建器
     */
    @MessageDsl
    @Suppress("unused")
    class Builder @PublishedApi internal constructor(private val context: BotApi?) {
        constructor() : this(null)

        private val elements = mutableListOf<SendMessage>()

        /**
         * 适配器扩展在追加消息或查询平台数据之前检查会话归属。
         * 独立构建消息时没有会话，发送时仍由目标适配器校验消息元素。
         */
        fun adapter(id: String): BotApi? {
            require(id.isNotBlank()) { "适配器标识不能为空" }
            val api = context ?: return null
            require(api.receiveMessage.adapter.id == id) { "当前会话不属于适配器 $id" }
            return api
        }

        /**
         * 插入自定义消息元素，包括适配器提供的扩展消息
         */
        fun append(element: SendMessage) = apply { elements.add(element) }

        /**
         * 按原始顺序合并已有消息链，构建时生成新的消息 ID
         */
        fun append(chain: SendMessageChain) = apply { elements.addAll(chain.messageList) }

        /**
         * 追加文本
         */
        operator fun String.unaryPlus() {
            text(this)
        }

        /**
         * 追加消息元素
         */
        operator fun SendMessage.unaryPlus() {
            append(this)
        }

        /**
         * 展开已有消息链
         */
        operator fun SendMessageChain.unaryPlus() {
            append(this)
        }

        /**
         * 添加文本消息
         */
        fun text(content: String) = append(TextSendMessage(content))

        /**
         * 添加文本消息并且换行
         */
        fun textLine(content: String = "") = text("${content.trimEnd('\n')}\n")

        /**
         * 添加单个at消息
         */
        fun at(at: String) = append(AtSendMessage(at))

        /**
         * 添加多个at消息
         */
        fun at(at: List<String>) = apply {
            at.forEach { at(it) }
        }

        /**
         * at消息发送人
         */
        fun at(receiveMessage: ReceiveMessage) = at(receiveMessage.sender.id)

        /**
         * 添加图片消息
         */
        fun image(image: MediaResource) = append(ImageSendMessage(image))

        /**
         * 字符串入口保留对网络地址、本地文件URI和Base64的支持
         */
        fun image(image: String) = image(
            when (image.substringBefore(':', "").lowercase()) {
                "https", "http" -> MediaResource.url(image)
                "file" -> MediaResource.uri(URI(image))
                else -> MediaResource.base64(image)
            }
        )

        fun image(images: List<String>) = apply { images.forEach { image(it) } }

        fun image(images: Iterable<MediaResource>) = apply { images.forEach { image(it) } }

        /**
         * 直接添加已编码的图片字节
         */
        fun image(bytes: ByteArray) = image(MediaResource.bytes(bytes))

        /**
         * 添加语音消息
         */
        fun voice(voice: MediaResource) = append(VoiceSendMessage(voice))

        fun voice(voice: URI) = voice(MediaResource.uri(voice))

        /**
         * 添加视频消息
         */
        fun video(video: MediaResource) = append(VideoSendMessage(video))

        fun video(video: URI) = video(MediaResource.uri(video))

        fun video(videos: List<URI>) = apply { videos.forEach { video(it) } }

        fun video(videos: Iterable<MediaResource>) = apply { videos.forEach { video(it) } }

        /**
         * 添加文件消息，默认沿用资源名称
         */
        fun file(resource: MediaResource, name: String = resource.metadata.name ?: "file") =
            append(FileSendMessage(resource, name))

        /**
         * 使用收到的文件资源和原文件名，不在构建期间读取文件
         */
        fun file(file: ReceiveMessage.File) = file(file.resource, file.name.ifBlank { "file" })

        /**
         * 添加轻推消息
         */
        fun nudge(id: String) = append(NudgeSendMessage(id))

        /**
         * 回复轻推事件
         */
        fun nudge(nudgeEvent: NudgeEvent) = nudge(nudgeEvent.actor.id)

        /**
         * 添加表情消息
         */
        fun emoji(id: String, type: String, display: String) = append(EmojiSendMessage(id, type, display))

        /**
         * 添加表情消息
         */
        fun emoji(emojiSendMessage: EmojiSendMessage) = append(emojiSendMessage)

        /**
         * 添加多个表情消息
         */
        fun emoji(emojiSendMessages: List<EmojiSendMessage>) = apply {
            elements.addAll(emojiSendMessages)
        }

        /**
         * 构建独立快照，后续追加元素不会改变已构建的消息链
         */
        fun build(): SendMessageChain {
            require(elements.isNotEmpty()) { "消息链不能为空" }
            return SendMessageChain(UUID.randomUUID().toString(), elements.toList())
        }
    }
}

/**
 * 限制嵌套构建器的隐式接收者，防止把元素添加到外层消息
 */
@DslMarker
annotation class MessageDsl

/**
 * 消息链
 */
data class SendMessageChain(
    /**
     * 消息id
     */
    val id: String,
    /**
     * 消息内容链
     */
    val messageList: List<SendMessage>
)

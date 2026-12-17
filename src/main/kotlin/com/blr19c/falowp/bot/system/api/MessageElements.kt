package com.blr19c.falowp.bot.system.api

import com.blr19c.falowp.bot.system.resource.MediaResource

/**
 * at消息
 */
data class AtSendMessage(
    /**
     * at谁
     */
    val at: String
) : SendMessage

/**
 * 文本消息
 */
data class TextSendMessage(
    /**
     * 消息内容
     */
    val content: String
) : SendMessage

/**
 * 语音消息
 */
data class VoiceSendMessage(
    /**
     * 语音
     */
    val voice: MediaResource
) : SendMessage

/**
 * 图片消息
 */
data class ImageSendMessage(
    /**
     * 图片
     */
    val image: MediaResource
) : SendMessage

/**
 * 视频消息
 */
data class VideoSendMessage(
    /**
     * 视频
     */
    val video: MediaResource
) : SendMessage

/**
 * 文件消息
 */
data class FileSendMessage(
    @Suppress("unused", "RedundantSuppression")
    val resource: MediaResource,
    val name: String
) : SendMessage {
    init {
        require(name.isNotBlank() && name.length <= 255 && name != "." && name != ".." &&
                name.none { it.isISOControl() || it in "/\\\"" }) {
            "无效的文件名"
        }
    }
}

/**
 * 轻推消息(戳一戳/拍一拍/无内容的强提醒)
 */
data class NudgeSendMessage(
    /**
     * 目标
     */
    val id: String
) : SendMessage

/**
 * 表情消息
 */
data class EmojiSendMessage(
    /**
     * 表情ID
     */
    val id: String,
    /**
     * 表情类型
     */
    val type: String,
    /**
     * 展示/描述
     */
    val display: String
) : SendMessage

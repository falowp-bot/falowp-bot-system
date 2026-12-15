package com.blr19c.falowp.bot.system.api

/**
 * 消息主类型和可单独匹配的内容类型
 */
enum class MessageTypeEnum {

    /**
     * 消息(图片/文本/表情消息)
     */
    MESSAGE,

    /**
     * 语音消息(发送的语音)
     */
    VOICE,

    /**
     * 视频消息
     */
    VIDEO,

    /**
     * 分享内容(应用和小程序分享的消息)
     */
    SHARE,

    /**
     * 上传的文件(上传文件或者是自动转换的音频视频文件等)
     */
    FILE,

    /**
     * 其他消息
     */
    OTHER,

    /**
     * 文本
     */
    TEXT,

    /**
     * 提及
     */
    AT,

    /**
     * 图片
     */
    IMAGE,

    /**
     * 表情
     */
    EMOJI,
}

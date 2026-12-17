package com.blr19c.falowp.bot.system.resource

/**
 * 来源已知的媒体信息，缺失字段无需提前下载补齐
 *
 * @param name 原始文件名，不包含目录
 * @param contentType 来源声明的 MIME 类型
 * @param size 文件字节数，未知时为空
 * @param md5 平台提供的 MD5 摘要，仅供去重
 * @param sha256 平台提供的 SHA-256 摘要，仅供去重
 * @param contentId 平台提供的稳定内容标识，包含平台前缀，不应包含下载凭据
 */
data class MediaMetadata(
    val name: String? = null,
    @Suppress("unused", "RedundantSuppression")
    val contentType: String? = null,
    val size: Long? = null,
    val md5: String? = null,
    val sha256: String? = null,
    val contentId: String? = null
) {
    init {
        require(size == null || size >= 0) { "媒体长度不能为负数" }
    }
}

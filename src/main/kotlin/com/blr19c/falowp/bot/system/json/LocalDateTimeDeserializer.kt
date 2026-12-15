package com.blr19c.falowp.bot.system.json

import tools.jackson.core.JsonParser
import tools.jackson.databind.DeserializationContext
import java.time.LocalDateTime
import tools.jackson.databind.ext.javatime.deser.LocalDateTimeDeserializer as JacksonLocalDateTimeDeserializer

/**
 * 兼容日期和时间以空格分隔的LocalDateTime
 */
object LocalDateTimeDeserializer : JacksonLocalDateTimeDeserializer() {

    /**
     * 仅将日期后的空格替换为ISO分隔符，保留Jackson的日期校验和精度处理
     */
    override fun _fromString(p: JsonParser, ctxt: DeserializationContext, value: String): LocalDateTime? {
        val text = value.trim()
        val normalized = if (text.getOrNull(10) == ' ') text.replaceRange(10, 11, "T") else text
        return super._fromString(p, ctxt, normalized)
    }
}

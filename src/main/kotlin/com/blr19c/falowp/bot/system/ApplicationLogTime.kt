package com.blr19c.falowp.bot.system

import ch.qos.logback.classic.pattern.ClassicConverter
import ch.qos.logback.classic.spi.ILoggingEvent
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 按当前进程时区输出日志，允许在运行期间调整偏移量
 */
internal class ApplicationLogTime : ClassicConverter() {
    private val format = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS")

    override fun convert(event: ILoggingEvent): String = format.format(event.instant.atZone(ZoneId.systemDefault()))
}

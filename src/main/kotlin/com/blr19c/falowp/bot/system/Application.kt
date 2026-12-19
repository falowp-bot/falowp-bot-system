package com.blr19c.falowp.bot.system

import com.blr19c.falowp.bot.system.adapter.AdapterApplication
import com.blr19c.falowp.bot.system.capability.SystemCapabilities
import com.blr19c.falowp.bot.system.plugin.PluginManagement
import com.blr19c.falowp.bot.system.scheduling.Scheduling
import com.blr19c.falowp.bot.system.utils.ReflectionUtils
import com.blr19c.falowp.bot.system.web.WebClient
import com.blr19c.falowp.bot.system.web.WebServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory

/**
 * 初始化框架并运行服务，启动失败时将异常交给宿主处理
 */
@Suppress("UNUSED")
fun start() = runBlocking {
    try {
        Resources.configure()
        WebClient.configure()
        SystemCapabilities.configure()
        PluginManagement.configure()
        Scheduling.configure()
        AdapterApplication.configure()
        WebServer.configure()
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        LoggerFactory.getLogger(Resources::class.java).error("启动失败", ReflectionUtils.skipReflectionException(ex))
        throw ex
    }
}

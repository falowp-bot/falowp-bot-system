package com.blr19c.falowp.bot.system.web

import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import com.blr19c.falowp.bot.system.plugin.PluginUnavailableException
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.application.*
import io.ktor.server.application.hooks.*
import io.ktor.server.response.*
import io.ktor.util.*
import io.ktor.utils.io.*
import kotlin.reflect.KClass

/**
 * 插件路由生命周期配置
 */
internal class PluginRouteLifecycleConfig {
    /**
     * 路由所属插件
     */
    lateinit var originalClass: KClass<*>
}

/**
 * 插件请求处理钩子
 */
private object PluginCall : Hook<suspend (ApplicationCall, suspend () -> Unit) -> Unit> {

    /**
     * 拦截完整请求处理过程
     */
    override fun install(
        pipeline: ApplicationCallPipeline,
        handler: suspend (ApplicationCall, suspend () -> Unit) -> Unit
    ) {
        pipeline.intercept(ApplicationCallPipeline.Setup) {
            handler(call) { proceed() }
            finish()
        }
    }
}

/**
 * 插件路由生命周期管理
 */
internal val PluginRouteLifecycle = createRouteScopedPlugin("PluginRouteLifecycle", ::PluginRouteLifecycleConfig) {
    val originalClass = pluginConfig.originalClass
    on(PluginCall) { call, proceed ->
        try {
            PluginRuntime.execute(originalClass) { proceed() }
        } catch (ex: PluginUnavailableException) {
            if (ex.originalClass != originalClass || call.response.isCommitted) throw ex
            call.respondText("插件未启用")
        }
    }
    on(ResponseBodyReadyForSend) { _, body ->
        transformBodyTo(body.withPluginLifecycle(originalClass))
    }
}

/**
 * 包装流式响应,请求处理结束后的写入仍受插件启停控制
 */
private fun OutgoingContent.withPluginLifecycle(originalClass: KClass<*>): OutgoingContent {
    return when (this) {
        is OutgoingContent.ContentWrapper -> copy(delegate().withPluginLifecycle(originalClass))
        is OutgoingContent.WriteChannelContent -> PluginResponseWriter(this, originalClass)
        else -> this
    }
}

/**
 * 插件流式响应写入器
 */
private class PluginResponseWriter(
    private val delegate: WriteChannelContent,
    private val originalClass: KClass<*>
) : OutgoingContent.WriteChannelContent() {
    override val contentType: ContentType?
        get() = delegate.contentType

    override val contentLength: Long?
        get() = delegate.contentLength

    override val status: HttpStatusCode?
        get() = delegate.status

    override val headers: Headers
        get() = delegate.headers

    override fun trailers(): Headers? {
        return delegate.trailers()
    }

    override fun <T : Any> getProperty(key: AttributeKey<T>): T? {
        return delegate.getProperty(key)
    }

    override fun <T : Any> setProperty(key: AttributeKey<T>, value: T?) {
        delegate.setProperty(key, value)
    }

    /**
     * 在插件生命周期内写入响应内容
     */
    override suspend fun writeTo(channel: ByteWriteChannel) {
        PluginRuntime.execute(originalClass) { delegate.writeTo(channel) }
    }
}

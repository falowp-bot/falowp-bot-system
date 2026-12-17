@file:Suppress("UNUSED")

package com.blr19c.falowp.bot.system.web

import com.blr19c.falowp.bot.system.Log
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.json.jackson3
import com.blr19c.falowp.bot.system.systemConfigProperty
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.api.SendingRequest
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.logging.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import tools.jackson.databind.JsonNode
import tools.jackson.databind.node.ArrayNode
import java.nio.charset.StandardCharsets.UTF_8
import kotlin.time.Duration.Companion.minutes

/**
 * WebClient管理器
 */
object WebClient : Log {

    /**
     * 初始化WebClient
     */
    fun configure() {
        log().info("初始化WebClient")
        client
        log().info("初始化WebClient完成")
    }
}

private const val DEFAULT_USER_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Safari/537.36"

/**
 * 请求头优先于客户端默认值，合并后仅保留第一个有效的 User-Agent
 */
private val defaultUserAgent = createClientPlugin("DefaultUserAgent") {
    on(SendingRequest) { request, _ ->
        val agents = request.headers.getAll(HttpHeaders.UserAgent)
        val agent = agents?.firstOrNull { it.isNotBlank() } ?: commonUserAgent()
        if (agents?.singleOrNull() != agent) request.headers[HttpHeaders.UserAgent] = agent
    }
}

private val client by lazy {
    HttpClient(CIO) {
        defaultRequest {
            contentType(ContentType.Application.Json)
        }
        install(defaultUserAgent)
        install(WebSockets)
        install(ContentNegotiation) {
            jackson3 {}
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 5000
            connectTimeoutMillis = 5000
            socketTimeoutMillis = 5000
        }
        install(Logging) {
            logger = Logger.DEFAULT
            level = LogLevel.NONE
        }
    }
}

/**
 * 获取webclient
 */
fun webclient(): HttpClient {
    return client
}

/**
 * 获取更长超时时间的webclient
 */
fun longTimeoutWebclient(): HttpClient {
    return client.config {
        install(HttpTimeout) {
            requestTimeoutMillis = 10.minutes.inWholeMilliseconds
            connectTimeoutMillis = 10.minutes.inWholeMilliseconds
            socketTimeoutMillis = 10.minutes.inWholeMilliseconds
        }
    }
}

/**
 * 读取当前默认 User-Agent，配置为空或包含非打印 ASCII 字符时使用内置值
 */
fun commonUserAgent(): String {
    val agent = systemConfigProperty("webClient.userAgent") { DEFAULT_USER_AGENT }
    return agent.trim(' ').takeIf { it.isNotEmpty() && it.all { char -> char in ' '..'~' } } ?: DEFAULT_USER_AGENT
}

/**
 * body转为JsonNode
 */
suspend fun HttpResponse.bodyAsJsonNode(): JsonNode {
    return Json.readJsonNode(this.bodyAsText(UTF_8))
}

/**
 * body转为ArrayNode
 */
suspend fun HttpResponse.bodyAsArrayNode(): ArrayNode {
    return bodyAsJsonNode() as ArrayNode
}

/**
 * body转为Map
 */
suspend inline fun <reified K, reified V> HttpResponse.bodyAsMap(): Map<K, V> {
    return Json.readObj(this.bodyAsText(UTF_8))
}

/**
 * 获取重定向地址
 */
suspend fun HttpClient.urlToRedirectUrl(url: String, httpMethod: HttpMethod = HttpMethod.Get): String? {
    return this.config { followRedirects = false }.request(url) { method = httpMethod }.headers["Location"]
}
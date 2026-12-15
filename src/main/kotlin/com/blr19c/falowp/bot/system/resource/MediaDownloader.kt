package com.blr19c.falowp.bot.system.resource

import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetAddress
import java.net.URI

/**
 * 网络资源的长度查询和限流下载。下载前检查目标地址，禁止自动跟随重定向
 */
internal object MediaDownloader {
    private const val LIMIT = 512L * 1024 * 1024
    private val downloads = Semaphore(4)
    private val client by lazy {
        HttpClient(CIO) {
            followRedirects = false
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 30_000
                requestTimeoutMillis = 120_000
            }
        }
    }

    private fun checkAddress(uri: URI) {
        require(InetAddress.getAllByName(uri.host).all { address ->
            !address.isAnyLocalAddress && !address.isLoopbackAddress && !address.isLinkLocalAddress &&
                    !address.isSiteLocalAddress && !address.isMulticastAddress &&
                    !(address.address.size == 16 && address.address[0].toInt() and 0xfe == 0xfc)
        }) { "不支持内网媒体地址" }
    }

    suspend fun size(uri: URI): Long? = withContext(Dispatchers.IO) {
        checkAddress(uri)
        val response = client.head(uri.toString()) {
            header(HttpHeaders.AcceptEncoding, "identity")
            timeout { requestTimeoutMillis = 5000 }
        }
        if (response.status.isSuccess()) response.contentLength() else null
    }

    suspend fun download(uri: URI, metadata: MediaMetadata, maxBytes: Long): File = downloads.withPermit {
        val limit = minOf(LIMIT, maxBytes)
        require((metadata.size ?: 0) <= limit) { "网络媒体超过下载限制" }
        withContext(Dispatchers.IO) { checkAddress(uri) }
        MediaCache.write(metadata.name ?: uri.path) { file ->
            client.prepareGet(uri.toString()) { header(HttpHeaders.AcceptEncoding, "identity") }.execute { response ->
                receive(response, file, limit)
            }
        }
    }

    /**
     * 同时检查响应头和实际写入量，防止分块传输绕过文件大小限制
     */
    private suspend fun receive(response: HttpResponse, file: File, limit: Long) = withContext(Dispatchers.IO) {
        check(response.status.isSuccess()) { "媒体下载失败 (${response.status.value})" }
        require(response.headers[HttpHeaders.ContentEncoding]?.let { it != "identity" } != true) {
            "不支持压缩传输的媒体"
        }
        require((response.contentLength() ?: 0) <= limit) { "网络媒体超过下载限制" }
        val input = response.bodyAsChannel()
        val buffer = ByteArray(64 * 1024)
        var size = 0L
        file.outputStream().use { output ->
            while (true) {
                val count = input.readAvailable(buffer)
                if (count < 0) break
                size += count
                require(size <= limit) { "网络媒体超过下载限制" }
                output.write(buffer, 0, count)
            }
        }
        check(response.contentLength()?.let { it == size } != false) { "媒体下载不完整" }
    }
}

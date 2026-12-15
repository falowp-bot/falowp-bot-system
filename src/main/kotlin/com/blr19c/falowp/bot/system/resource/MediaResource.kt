@file:Suppress("unused")

package com.blr19c.falowp.bot.system.resource

import com.blr19c.falowp.bot.system.expand.decodeFromBase64String
import com.blr19c.falowp.bot.system.expand.encodeToBase64String
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

/**
 * 收发消息共用的媒体资源。匹配、比较和日志输出只使用元数据
 * 本地文件由来源持有，长期保存请使用 [copyTo]
 */
class MediaResource private constructor(
    val metadata: MediaMetadata,
    private val source: MediaSource?,
    private val bytes: ByteArray? = null,
    private val remote: URI? = null
) {
    private val mutex = Mutex()
    private var cached: File? = null
    private val hashLock = Mutex()
    private var computedMd5: String? = null

    /**
     * 供原适配器复用平台文件标识，不向其他适配器暴露登录凭据
     */
    fun <T : MediaSource> source(type: Class<T>): T? {
        source?.checkActive()
        return source?.takeIf(type::isInstance)?.let(type::cast)
    }

    /**
     * 仅返回已有网络地址，不触发上传
     */
    fun urlOrNull(): String? = remote?.toString()

    /**
     * 本地资源通过已注册的存储服务生成可访问地址
     */
    suspend fun toUrl(storage: MediaStorage? = null): String =
        urlOrNull() ?: (storage ?: MediaStorage.default()).upload(this)

    /**
     * 合并并发加载，只缓存成功结果，文件过期后由来源重新加载
     */
    suspend fun toFile(): File = resolve(Long.MAX_VALUE)

    /**
     * 优先使用已有长度。仅网络资源缺少长度时查询响应头，不下载正文
     */
    suspend fun size(): Long? = metadata.size ?: remote?.let { MediaDownloader.size(it) }

    private suspend fun resolve(limit: Long): File = withContext(Dispatchers.IO) {
        mutex.withLock {
            source?.checkActive()
            cached?.takeIf { it.isFile && it.canRead() }?.let {
                MediaCache.touch(it)
                return@withLock it
            }
            val file = when {
                bytes != null -> MediaCache.write(metadata.name) { it.writeBytes(bytes) }
                remote != null -> MediaDownloader.download(remote, metadata, limit)
                else -> checkNotNull(source) { "媒体资源为空" }.load()
            }
            source?.checkActive()
            check(file.isFile && file.canRead()) { "媒体文件不可读" }
            cached = file
            file
        }
    }

    /**
     * 返回网络地址或按需解析的本地文件地址
     */
    suspend fun toUri(): URI = remote ?: toFile().toURI()

    /**
     * 在读取结束、取消或异常时关闭输入流
     */
    suspend fun <T> useStream(block: suspend (InputStream) -> T): T = withContext(Dispatchers.IO) {
        (bytes?.inputStream() ?: toFile().inputStream()).use { block(it) }
    }

    /**
     * 限制一次读入内存的大小，大文件请使用useStream或copyTo
     */
    suspend fun toBytes(maxBytes: Int = 64 * 1024 * 1024): ByteArray {
        require(maxBytes in 0 until Int.MAX_VALUE && (metadata.size ?: 0) <= maxBytes) { "媒体超过读取限制" }
        bytes?.let { return it.copyOf() }
        return withContext(Dispatchers.IO) {
            val file = resolve(maxBytes.toLong())
            require(file.length() <= maxBytes) { "媒体超过读取限制" }
            file.inputStream().use { stream ->
                stream.readNBytes(maxBytes + 1).also { require(it.size <= maxBytes) { "媒体超过读取限制" } }
            }
        }
    }

    /**
     * 按 [toBytes] 的默认大小限制读取并编码，不添加 Data URI 前缀
     */
    suspend fun toBase64(): String = toBytes().encodeToBase64String()

    /**
     * 写入调用方持有的文件，不覆盖正在读取的源文件
     */
    suspend fun copyTo(file: File): File = withContext(Dispatchers.IO) {
        if (bytes != null) file.writeBytes(bytes)
        else {
            val input = toFile()
            if (!file.exists() || !Files.isSameFile(input.toPath(), file.toPath())) input.copyTo(file, overwrite = true)
        }
        file
    }

    /**
     * 同一来源内去重，优先使用平台标识和已有摘要，缺失时才读取内容
     */
    suspend fun contentKey(): String {
        metadata.contentId?.takeIf { it.isNotBlank() }?.let { return "id:$it" }
        metadata.sha256?.takeIf { it.matches(SHA256) }?.let { return "sha256:${it.lowercase()}" }
        return "md5:${md5()}"
    }

    /**
     * 用于内容去重。平台提供的摘要不用于安全校验
     */
    suspend fun md5(): String {
        metadata.md5?.takeIf { it.matches(MD5) }?.let { return it.lowercase() }
        return hashLock.withLock {
            computedMd5 ?: useStream { digest(it) }.also { computedMd5 = it }
        }
    }

    private fun digest(input: InputStream): String {
        val digest = MessageDigest.getInstance("MD5")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        return HexFormat.of().formatHex(digest.digest())
    }

    override fun toString(): String = "MediaResource(size=${metadata.size})"

    companion object {
        private val SHA256 = Regex("[0-9a-fA-F]{64}")
        private val MD5 = Regex("[0-9a-fA-F]{32}")

        /**
         * 构造空资源，用于未提供头像或缩略图的场景
         */
        fun empty(): MediaResource = MediaResource(MediaMetadata(size = 0), null, byteArrayOf())

        /**
         * 复制字节数组，调用方后续修改原数组不会影响资源
         */
        fun bytes(data: ByteArray, metadata: MediaMetadata = MediaMetadata()): MediaResource =
            fromBytes(data.copyOf(), metadata)

        private fun fromBytes(data: ByteArray, metadata: MediaMetadata): MediaResource =
            MediaResource(metadata.copy(size = data.size.toLong()), null, data)

        /**
         * 解析 Base64 字符串或包含 Base64 数据的 Data URI
         */
        fun base64(value: String, metadata: MediaMetadata = MediaMetadata()): MediaResource =
            fromBytes(value.substringAfter("base64,").decodeFromBase64String(), metadata)

        /**
         * 引用现有文件，文件生命周期由调用方管理
         */
        fun file(file: File, metadata: MediaMetadata = MediaMetadata()): MediaResource {
            val target = file.absoluteFile
            val details = metadata.copy(
                name = metadata.name ?: target.name,
                size = metadata.size ?: target.takeIf { it.isFile }?.length()
            )
            return lazy(details) { target }
        }

        /**
         * 引用 HTTP 或 HTTPS 地址，构造时不访问网络
         */
        fun url(value: String, metadata: MediaMetadata = MediaMetadata()): MediaResource {
            val uri = URI.create(value)
            require(uri.scheme?.lowercase() in setOf("http", "https") && uri.host != null && uri.userInfo == null) {
                "媒体地址必须为HTTP或HTTPS"
            }
            return MediaResource(metadata, null, remote = uri)
        }

        /**
         * 用于平台返回的可选头像、封面和预览图，无效地址按缺失处理
         */
        fun urlOrEmpty(value: String): MediaResource =
            if (value.isBlank()) empty() else try {
                url(if (value.startsWith("//")) "https:$value" else value)
            } catch (_: IllegalArgumentException) {
                empty()
            }

        /**
         * 根据 URI 协议选择本地文件或网络资源
         */
        fun uri(value: URI, metadata: MediaMetadata = MediaMetadata()): MediaResource = when (value.scheme?.lowercase()) {
            "file" -> file(File(value), metadata)
            null -> file(File(value.path), metadata)
            else -> url(value.toString(), metadata)
        }

        /**
         * 按需读取适配器提供的资源，同一实例的并发读取共用加载结果
         */
        fun lazy(metadata: MediaMetadata = MediaMetadata(), source: MediaSource): MediaResource =
            MediaResource(metadata, source = source)
    }
}

fun File.toMediaResource(): MediaResource = MediaResource.file(this)
fun Path.toMediaResource(): MediaResource = toFile().toMediaResource()
fun ByteArray.toMediaResource(): MediaResource = MediaResource.bytes(this)
fun URI.toMediaResource(): MediaResource = MediaResource.uri(this)

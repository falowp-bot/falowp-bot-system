package com.blr19c.falowp.bot.system

import java.io.IOException
import kotlin.reflect.KClass

private val versionFormat = Regex("""[0-9A-Za-z][0-9A-Za-z._+-]*""")

/**
 * 读取模块独立的版本资源，忽略未展开的构建模板
 */
private fun Class<*>.readVersion(path: String): String? = try {
    getResourceAsStream(path)?.bufferedReader()?.use { it.readLine()?.trim()?.takeIf(versionFormat::matches) }
} catch (_: IOException) {
    null
}

private val frameworkJar = Regex("""falowp-bot-system-(\d+\.\d+\.\d+(?:-[0-9A-Za-z]+(?:\.[0-9A-Za-z]+)*)?)\.jar""")

private val frameworkVersion by lazy {
    val type = Resources::class.java
    type.readVersion("/META-INF/falowp-bot-system.version")?.let { return@lazy it }
    val name = type.protectionDomain.codeSource?.location?.path?.substringAfterLast('/') ?: return@lazy null
    frameworkJar.matchEntire(name)?.groupValues?.get(1)
}

/**
 * 获取当前框架版本，缺少版本资源时仅从独立框架 JAR 的文件名识别
 */
fun systemVersion(): String? = frameworkVersion

/**
 * 获取插件、工具或适配器所属模块的版本，未声明时返回 null
 *
 * 模块在 META-INF/falowp/ 下以完整根包名加 .version 声明版本。
 * 子包优先使用最近的声明，合并打包后仍按模块区分。
 */
fun pluginVersion(type: KClass<*>): String? = moduleVersions.get(type.java)

/**
 * 按类缓存查询结果，随类加载器一同释放
 */
private val moduleVersions = object : ClassValue<String?>() {
    override fun computeValue(type: Class<*>): String? {
        var name = type.packageName
        while (name.isNotEmpty()) {
            if (name == Resources::class.java.packageName) return systemVersion()
            type.readVersion("/META-INF/falowp/$name.version")?.let { return it }
            name = name.substringBeforeLast('.', "")
        }
        return null
    }
}

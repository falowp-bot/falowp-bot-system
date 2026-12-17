package com.blr19c.falowp.bot.system

import com.blr19c.falowp.bot.system.utils.ScanUtils.configPath
import java.time.LocalDate

private val placeholder = Regex("""\{(\w+)}""")

/**
 * 单次替换命名占位符，未提供的变量保留原样。变量值只作为普通文本，不再解析
 */
@Suppress("unused")
fun String.renderText(vararg variables: Pair<String, Any?>): String = substitute(variables) { null }

private fun String.substitute(variables: Array<out Pair<String, Any?>>, fallback: (String) -> String?): String {
    if ('{' !in this) return this
    val values = variables.toMap()
    return placeholder.replace(this) { match ->
        val key = match.groupValues[1]
        if (key in values) values[key]?.toString().orEmpty() else fallback(key) ?: match.value
    }
}

/**
 * 绑定文案配置路径，每次渲染读取当前配置。公共变量 {nickname} 可由调用方覆盖
 *
 * @param path 完整配置路径
 */
class TextTemplates(private val path: String) {

    /**
     * 字符串保留换行，列表随机选择一项。未配置时使用默认值，显式留空时不显示
     */
    operator fun invoke(key: String, vararg variables: Pair<String, Any?>): String =
        render(key, variables, null)

    /**
     * 按日期轮换，支持每行一句或列表。列表中的单项可包含换行
     */
    @Suppress("unused")
    fun daily(key: String, date: LocalDate = systemDate(), vararg variables: Pair<String, Any?>): String =
        render(key, variables, date)

    private fun render(key: String, variables: Array<out Pair<String, Any?>>, date: LocalDate?): String {
        return select(key, date).substitute(variables) { name ->
            if (name == "nickname") botDisplayName() else null
        }
    }

    private fun select(key: String, date: LocalDate?): String {
        val node = declaredConfigValue("$path.$key")
        val entries = when {
            node.isString && date == null -> return node.asString().ifBlank { "" }
            node.isString -> node.asString().lines()
            node.isArray -> node.filter { it.isString }.map { it.asString() }
            else -> return ""
        }
        val choices = entries.map(String::trim).filter(String::isNotEmpty).distinct()
        if (choices.isEmpty()) return ""
        return if (date == null) choices.random() else choices[date.toEpochDay().mod(choices.size)]
    }
}

/**
 * 机器人对外展示的名称，未配置昵称时使用默认署名。默认署名不参与指令匹配
 */
fun botDisplayName(): String = systemConfigProperty("nickname") { "" }.trim().ifEmpty {
    declaredConfigValue("bot.system.messages.defaultNickname").asString("").trim()
}

private val systemMessages = TextTemplates("bot.system.messages")

/**
 * 读取系统默认文案或应用覆盖的同名文案
 */
fun systemText(key: String, vararg variables: Pair<String, Any?>): String = systemMessages(key, *variables)

/**
 * 读取当前插件 messages 节点下的文案。跨包或异步调用可直接绑定 [TextTemplates]
 */
@Suppress("unused")
fun pluginText(key: String, vararg variables: Pair<String, Any?>): String =
    TextTemplates(configPath() + "messages")(key, *variables)

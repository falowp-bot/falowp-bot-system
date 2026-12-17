@file:Suppress("UNUSED")

package com.blr19c.falowp.bot.system

import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.json.foldPath
import com.blr19c.falowp.bot.system.json.safeString
import com.blr19c.falowp.bot.system.json.safeStringOrNull
import com.blr19c.falowp.bot.system.runtime.ConfigChangedEvent
import com.blr19c.falowp.bot.system.runtime.SystemEvents
import com.blr19c.falowp.bot.system.utils.ResourceUtils
import com.blr19c.falowp.bot.system.utils.ScanUtils.configPath
import com.blr19c.falowp.bot.system.utils.ScanUtils.pluginPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tools.jackson.databind.JsonNode
import tools.jackson.databind.node.NullNode
import tools.jackson.databind.node.ObjectNode
import tools.jackson.dataformat.yaml.YAMLFactory
import tools.jackson.dataformat.yaml.YAMLMapper
import tools.jackson.module.kotlin.convertValue
import java.io.InputStream
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone

/**
 * 资源&配置
 */
object Resources : Log {

    /**
     * 初始化资源和配置
     */
    fun configure() {
        currentApplicationConfig()
        log().info("初始化资源文件完成，系统时区为 {}", systemZoneOffset())
    }
}

/**
 * 加载YAML
 */
private fun loadYaml(inputStream: InputStream): JacksonYAMLValue {
    val yamlMapper = YAMLMapper(YAMLFactory())
    return JacksonYAMLValue(yamlMapper.readTree(inputStream))
}

/**
 * 加载 application.yml
 */
private fun localApplicationYaml(): JacksonYAMLValue {
    val resource = Thread.currentThread().contextClassLoader.getResource("application.yaml")
    resource ?: throw IllegalArgumentException("未找到有效的application.yaml配置")
    return resource.openStream().use { loadYaml(it) }
}

private val applicationConfig by lazy {
    var applicationYaml = localApplicationYaml()
    for (resource in Thread.currentThread().contextClassLoader.getResources("plugin-conf")) {
        val subConfig = ResourceUtils.resourceToInputStream(resource, ".yaml") { loadYaml(it) }
            .reduceOrNull { a1, a2 -> a1.merge(a2) }
        subConfig?.let { applicationYaml = applicationYaml.merge(it) }
    }
    applicationYaml
}

/**
 * 配置和解析后的偏移量一起生效，避免任务和插件读取到不同版本的配置
 */
private class ConfigSnapshot(val overrides: ObjectNode = Json.objectMapper().createObjectNode()) {
    val config = if (overrides.isEmpty) applicationConfig else {
        JacksonYAMLValue(mergeConfig(applicationConfig.toJsonNode(), overrides))
    }

    val offset: ZoneOffset = try {
        val value = config.getStringOrNull("bot.system.zoneOffset")?.trim() ?: "+8"
        if (value.length in 1..2 && value.all(Char::isDigit)) ZoneOffset.ofHours(value.toInt()) else ZoneOffset.of(value)
    } catch (ex: DateTimeException) {
        throw IllegalArgumentException("bot.system.zoneOffset 必须是有效的 UTC 偏移量", ex)
    }
}

/**
 * 将进程默认时区与配置同步，使依赖 JVM 默认时区的日期转换遵循相同约定
 */
private fun ConfigSnapshot.applyTimeZone() {
    TimeZone.setDefault(TimeZone.getTimeZone(offset))
}

private val configState by lazy {
    MutableStateFlow(ConfigSnapshot().apply { applyTimeZone() })
}

private fun currentApplicationConfig(): JacksonYAMLValue = configState.value.config

/**
 * 按运行时、应用、默认配置的顺序读取首个声明的值，保留显式空值和完整列表
 */
internal fun declaredConfigValue(path: String): JsonNode {
    val value = configState.value.overrides.foldPath(path)
    return if (value.isMissingNode) applicationConfig.declaredValue(path) else value
}

/**
 * 系统时区的 UTC 偏移量，默认东八区
 */
fun systemZoneOffset(): ZoneOffset = configState.value.offset

/**
 * 按 [systemZoneOffset] 获取当前日期
 */
fun systemDate(): LocalDate = LocalDate.now(systemZoneOffset())

/**
 * 仅在偏移量变化时唤醒等待中的任务，其他配置修改不改变执行计划
 */
internal suspend fun awaitZoneOffsetChange(offset: ZoneOffset) {
    configState.first { it.offset != offset }
}

/**
 * 覆盖运行时配置中的字段
 */
private fun mergeConfig(base: JsonNode, changes: JsonNode): JsonNode {
    if (!base.isObject || !changes.isObject) return changes
    val result = Json.objectMapper().createObjectNode()
    (base.propertyNames() + changes.propertyNames()).forEach { key ->
        val value = changes.path(key)
        result.set(key, if (value.isMissingNode) base.path(key) else mergeConfig(base.path(key), value))
    }
    return result
}

/**
 * 修改运行时配置,重启后恢复文件配置
 *
 * @param key 完整配置路径
 * @param value 配置值,null表示恢复文件配置
 */
@Synchronized
fun updateConfig(key: String, value: JsonNode?) {
    val segments = key.split('.')
    require(segments.all { it.isNotBlank() }) { "配置路径不能为空" }
    val root = Json.readJsonNode(Json.toJsonString(configState.value.overrides)) as ObjectNode
    var node = root
    val parents = mutableListOf<Pair<ObjectNode, String>>()
    for (segment in segments.dropLast(1)) {
        val child = node.path(segment)
        if ((value == null || value.isNull) && !child.isObject) return
        parents.add(node to segment)
        if (child.isObject) {
            node = child as ObjectNode
        } else {
            val next = Json.objectMapper().createObjectNode()
            node.set(segment, next)
            node = next
        }
    }
    if (value == null || value.isNull) {
        node.remove(segments.last())
        for ([parent, segment] in parents.asReversed()) {
            if (!node.isEmpty) break
            parent.remove(segment)
            node = parent
        }
    } else {
        node.set(segments.last(), Json.readJsonNode(Json.toJsonString(value)))
    }
    val next = ConfigSnapshot(root)
    if (next.offset != configState.value.offset) next.applyTimeZone()
    configState.value = next
    SystemEvents.publish(ConfigChangedEvent(key))
}

private val configDefaultValue: (String) -> String = { throw IllegalArgumentException("未找到配置:$it") }
private val configDefaultListValue: (String) -> List<String> = { throw IllegalArgumentException("未找到配置:$it") }

/**
 * YAML配置值
 */
open class JacksonYAMLValue(
    /**
     * 当前配置节点
     */
    val jsonNode: JsonNode,
) {

    /**
     * 空配置值
     */
    constructor() : this(NullNode.instance)

    internal open fun declaredValue(path: String): JsonNode = jsonNode.foldPath(path)

    /**
     * 读取子配置
     */
    open fun getConfig(path: String): JacksonYAMLValue {
        return JacksonYAMLValue(jsonNode.foldPath(path))
    }

    /**
     * 读取子配置列表
     */
    open fun getListConfig(path: String): List<JacksonYAMLValue> {
        val value = jsonNode.foldPath(path)
        return value.mapNotNull { JacksonYAMLValue(it) }.toList()
    }

    /**
     * 读取字符串配置
     */
    open fun getStringOrNull(path: String): String? {
        return jsonNode.foldPath(path).safeStringOrNull()
    }

    /**
     * 读取字符串列表配置
     */
    open fun getListStringOrNull(path: String): List<String>? {
        val firstValue = jsonNode.foldPath(path)
        if (firstValue.isArray) {
            return firstValue.mapNotNull { it.safeString() }.toList()
        }
        return null
    }

    /**
     * 获取配置节点
     */
    open fun toJsonNode(): JsonNode {
        return jsonNode
    }

    /**
     * 转为Map
     */
    open fun toMap(): Map<String, Any?> {
        return Json.objectMapper().convertValue(jsonNode)
    }

    /**
     * 合并配置值
     */
    fun merge(value: JacksonYAMLValue?): JacksonYAMLValue {
        return JacksonYAMLMergeValue(this, value ?: return this)
    }
}

/**
 * 合并后的YAML配置值
 */
internal class JacksonYAMLMergeValue(
    private val first: JacksonYAMLValue,
    private val second: JacksonYAMLValue,
) : JacksonYAMLValue() {

    override fun declaredValue(path: String): JsonNode {
        val value = first.declaredValue(path)
        return if (value.isMissingNode) second.declaredValue(path) else value
    }

    /**
     * 合并并读取子配置
     */
    override fun getConfig(path: String): JacksonYAMLValue {
        val firstValue = first.getConfig(path)
        val secondValue = second.getConfig(path)
        return firstValue.merge(secondValue)
    }

    /**
     * 合并并读取子配置列表
     */
    override fun getListConfig(path: String): List<JacksonYAMLValue> {
        return (first.getListConfig(path) + second.getListConfig(path)).distinct()
    }

    /**
     * 按优先级读取字符串配置
     */
    override fun getStringOrNull(path: String): String? {
        val firstValue = first.getStringOrNull(path)
        val secondValue = second.getStringOrNull(path)
        return firstValue ?: secondValue
    }

    /**
     * 合并并读取字符串列表配置
     */
    override fun getListStringOrNull(path: String): List<String>? {
        val firstValue = first.getListStringOrNull(path)
        val secondValue = second.getListStringOrNull(path)
        if (firstValue == null && secondValue == null) {
            return null
        }
        val list = mutableListOf<String>()
        firstValue?.let { list.addAll(it) }
        secondValue?.let { list.addAll(it) }
        return list.distinct()
    }

    /**
     * 获取合并后的配置节点
     */
    override fun toJsonNode(): JsonNode {
        val left = first.toJsonNode()
        val right = second.toJsonNode()
        if (left.isMissingNode || left.isNull) return right
        if (right.isMissingNode || right.isNull) return left
        if (left.isObject && right.isObject) {
            val result = Json.objectMapper().createObjectNode()
            (left.propertyNames() + right.propertyNames()).forEach { key ->
                result.set(key, first.getConfig(key).merge(second.getConfig(key)).toJsonNode())
            }
            return result
        }
        if (left.isArray && right.isArray) {
            val result = Json.objectMapper().createArrayNode()
            (left.iterator().asSequence() + right.iterator().asSequence()).distinct().forEach { result.add(it) }
            return result
        }
        return left
    }

    /**
     * 合并为Map
     */
    override fun toMap(): Map<String, Any?> {
        return Json.objectMapper().convertValue(toJsonNode())
    }
}

/**
 * 读取application.conf配置文件
 */
fun configProperty(
    key: String,
    defaultValue: (String) -> String = configDefaultValue
): String {
    val finalKey = key.takeIf { !it.endsWith(".") } ?: key.dropLast(1)
    return currentApplicationConfig().getStringOrNull(finalKey) ?: defaultValue.invoke(finalKey)
}


/**
 * 读取application.conf配置文件
 */
fun configListProperty(
    key: String,
    defaultValue: (String) -> List<String> = configDefaultListValue
): List<String> {
    val finalKey = key.takeIf { !it.endsWith(".") } ?: key.dropLast(1)
    return currentApplicationConfig().getListStringOrNull(finalKey) ?: defaultValue.invoke(finalKey)
}


/**
 * 读取application.conf配置文件
 */
fun configList(key: String): List<JacksonYAMLValue> {
    val finalKey = key.takeIf { !it.endsWith(".") } ?: key.dropLast(1)
    return currentApplicationConfig().getListConfig(finalKey)
}

/**
 * 读取application.conf配置文件
 */
fun config(key: String): JacksonYAMLValue {
    val finalKey = key.takeIf { !it.endsWith(".") } ?: key.dropLast(1)
    return currentApplicationConfig().getConfig(finalKey)
}


/**
 * 读取application.conf配置文件-添加系统的前缀
 */
fun systemConfigProperty(
    key: String,
    defaultValue: (String) -> String = configDefaultValue
): String {
    return configProperty("bot.system.".plus(key), defaultValue)
}


/**
 * 读取application.conf配置文件-添加系统的前缀
 */
fun systemConfigListProperty(
    key: String,
    defaultValue: (String) -> List<String> = configDefaultListValue
): List<String> {
    return configListProperty("bot.system.".plus(key), defaultValue)
}

/**
 * 读取application.conf配置文件-添加系统的前缀
 */
fun systemConfig(key: String): JacksonYAMLValue {
    return config("bot.system.".plus(key))
}

/**
 * 读取application.conf配置文件-添加系统的前缀
 */
fun systemConfigList(key: String): List<JacksonYAMLValue> {
    return configList("bot.system.".plus(key))
}

/**
 * 读取application.conf配置文件-添加适配器前缀
 */
fun adapterConfigProperty(
    key: String,
    defaultValue: (String) -> String = configDefaultValue
): String {
    return configProperty("bot.adapter.".plus(key), defaultValue)
}

/**
 * 读取application.conf配置文件-添加适配器前缀
 */
fun adapterConfigListProperty(
    key: String,
    defaultValue: (String) -> List<String> = configDefaultListValue
): List<String> {
    return configListProperty("bot.adapter.".plus(key), defaultValue)
}

/**
 * 读取application.conf配置文件-添加适配器前缀
 */
fun adapterConfigList(key: String): List<JacksonYAMLValue> {
    return configList("bot.adapter.".plus(key))
}

/**
 * 读取application.conf配置文件-添加适配器前缀
 */
fun adapterConfig(key: String): JacksonYAMLValue {
    return config("bot.adapter.".plus(key))
}

/**
 * 读取application.conf配置文件-添加当前插件的前缀
 */
fun pluginConfigProperty(
    key: String,
    defaultValue: (String) -> String = configDefaultValue
): String {
    return configProperty(configPath().plus(key), defaultValue)
}

/**
 * 读取application.conf配置文件-添加当前插件的前缀
 */
fun pluginConfigListProperty(
    key: String,
    defaultValue: (String) -> List<String> = configDefaultListValue
): List<String> {
    return configListProperty(configPath().plus(key), defaultValue)
}

/**
 * 读取application.conf配置文件-添加当前插件的前缀
 */
fun pluginConfig(key: String): JacksonYAMLValue {
    return config(configPath().plus(key))
}

/**
 * 读取application.conf配置文件-添加当前插件的前缀
 */
fun pluginConfigList(key: String): List<JacksonYAMLValue> {
    return configList(configPath().plus(key))
}

/**
 * 读取资源文件
 */
suspend fun readResource(path: String): ByteArray {
    return readResource(path) { it.readBytes() }
}

/**
 * 读取资源文件
 */
suspend fun <R> readResource(path: String, block: (InputStream) -> R): R {
    return withContext(Dispatchers.IO) {
        (Thread.currentThread().contextClassLoader.getResourceAsStream(path)
            ?: throw IllegalStateException("资源${path}不存在"))
            .use { block.invoke(it) }
    }
}

/**
 * 读取当前插件的资源文件
 */
suspend fun readPluginResource(path: String): ByteArray {
    return readPluginResource(path) { it.readBytes() }
}

/**
 * 读取当前插件的资源文件
 */
suspend fun <R> readPluginResource(path: String, block: (InputStream) -> R): R {
    val pluginPath = pluginPath()
    return readResource("$pluginPath/$path") { block.invoke(it) }
}

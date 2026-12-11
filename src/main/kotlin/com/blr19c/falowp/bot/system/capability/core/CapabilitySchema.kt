package com.blr19c.falowp.bot.system.capability.core

import tools.jackson.databind.JsonNode

/**
 * 能力参数校验
 * 支持type、properties、required、items、enum和additionalProperties
 */
internal object CapabilitySchema {
    private val keywords = setOf(
        "type", "properties", "required", "items", "enum", "additionalProperties",
        "title", "description", "default", "examples", "$" + "schema", "$" + "id"
    )
    private val types = setOf("object", "array", "string", "integer", "number", "boolean", "null")

    /**
     * 检查参数说明
     */
    fun check(schema: JsonNode) {
        require(schema.isObject) { "参数说明必须为JSON对象" }
        require(schema.propertyNames().all { it in keywords }) { "参数说明包含不支持的校验规则" }
        val type = schema.path("type")
        if (!type.isMissingNode) {
            require(
                type.isString && type.asString() in types ||
                        type.isArray && !type.isEmpty && type.all { it.isString && it.asString() in types }
            ) { "不支持的参数类型:$type" }
        }
        val properties = schema.path("properties")
        if (!properties.isMissingNode) {
            require(properties.isObject) { "properties必须为对象" }
            properties.iterator().forEach(::check)
        }
        val required = schema.path("required")
        if (!required.isMissingNode) {
            require(
                required.isArray && required.iterator().asSequence().all { it.isString }) { "required必须为字符串数组" }
        }
        val items = schema.path("items")
        if (!items.isMissingNode) check(items)
        val additional = schema.path("additionalProperties")
        require(additional.isMissingNode || additional.isBoolean || additional.isObject) {
            "additionalProperties必须为布尔值或参数说明"
        }
        if (additional.isObject) check(additional)
        val enum = schema.path("enum")
        require(enum.isMissingNode || enum.isArray) { "enum必须为数组" }
    }

    /**
     * 校验参数或返回结果
     */
    fun validate(schema: JsonNode, value: JsonNode, path: String = "参数") {
        val type = schema.path("type")
        val declaredTypes = if (type.isArray) type.iterator().asSequence().map { it.asString() }.toList()
        else listOf(if (type.isMissingNode) "" else type.asString())
        val matched = declaredTypes.any { matches(it, value) }
        require(matched) { "$path 类型不符合要求:$type" }
        val enum = schema.path("enum")
        require(enum.isMissingNode || enum.iterator().asSequence().any { it == value }) { "$path 不在允许值范围内" }
        if (value.isObject) {
            schema.path("required").iterator().forEach {
                require(value.has(it.asString())) { "$path 缺少字段:${it.asString()}" }
            }
            val properties = schema.path("properties")
            value.propertyNames().forEach { key ->
                val property = properties.path(key)
                val additional = schema.path("additionalProperties")
                if (!property.isMissingNode) validate(property, value.path(key), "$path.$key")
                else if (additional.isObject) validate(additional, value.path(key), "$path.$key")
                else require(additional.asBoolean(true)) { "$path 包含未知字段:$key" }
            }
        }
        val items = schema.path("items")
        if (value.isArray && !items.isMissingNode) {
            value.iterator().asSequence().forEachIndexed { index, item -> validate(items, item, "$path[$index]") }
        }
    }

    private fun matches(type: String, value: JsonNode): Boolean = when (type) {
        "object" -> value.isObject
        "array" -> value.isArray
        "string" -> value.isString
        "integer" -> value.isIntegralNumber
        "number" -> value.isNumber
        "boolean" -> value.isBoolean
        "null" -> value.isNull
        else -> true
    }
}

package com.blr19c.falowp.bot.system.capability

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
            require(type.isString && type.asString() in types) { "不支持的参数类型:$type" }
        }
        val properties = schema.path("properties")
        if (!properties.isMissingNode) {
            require(properties.isObject) { "properties必须为对象" }
            properties.iterator().forEach(::check)
        }
        val required = schema.path("required")
        if (!required.isMissingNode) {
            require(required.isArray && required.iterator().asSequence().all { it.isString }) { "required必须为字符串数组" }
        }
        val items = schema.path("items")
        if (!items.isMissingNode) check(items)
        val additional = schema.path("additionalProperties")
        require(additional.isMissingNode || additional.isBoolean) { "additionalProperties必须为布尔值" }
        val enum = schema.path("enum")
        require(enum.isMissingNode || enum.isArray) { "enum必须为数组" }
    }

    /**
     * 校验参数或返回结果
     */
    fun validate(schema: JsonNode, value: JsonNode, path: String = "参数") {
        val type = schema.path("type")
        val matched = when (if (type.isMissingNode) "" else type.asString()) {
            "object" -> value.isObject
            "array" -> value.isArray
            "string" -> value.isString
            "integer" -> value.isIntegralNumber
            "number" -> value.isNumber
            "boolean" -> value.isBoolean
            "null" -> value.isNull
            else -> true
        }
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
                if (!property.isMissingNode) validate(property, value.path(key), "$path.$key")
                else require(schema.path("additionalProperties").asBoolean(true)) { "$path 包含未知字段:$key" }
            }
        }
        val items = schema.path("items")
        if (value.isArray && !items.isMissingNode) {
            value.iterator().asSequence().forEachIndexed { index, item -> validate(items, item, "$path[$index]") }
        }
    }
}

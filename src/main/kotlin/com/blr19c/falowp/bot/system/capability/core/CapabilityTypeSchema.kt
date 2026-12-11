package com.blr19c.falowp.bot.system.capability.core

import com.blr19c.falowp.bot.system.capability.annotation.CapabilityParam
import com.blr19c.falowp.bot.system.json.Json
import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonProperty
import tools.jackson.databind.JsonNode
import kotlin.reflect.*
import kotlin.reflect.full.*
import kotlin.reflect.jvm.javaField

/**
 * 根据声明类型生成能力参数说明,无法确定的类型要求显式提供Schema
 */
internal object CapabilityTypeSchema {
    /**
     * 多个业务参数统一按名称组织,默认参数允许省略,可空参数允许显式传null
     */
    fun input(function: KFunction<*>, parameters: List<KParameter>): JsonNode {
        val descriptions = descriptions(function, parameters)
        val properties = parameters.associate { parameter ->
            parameter.name!! to describe(parameter.type, true, emptySet()).apply {
                (descriptions[parameter.name] ?: description(parameter))?.let { put("description", it) }
            }
        }
        return json(objectSchema(properties, parameters.filterNot { it.isOptional }.map { it.name!! }))
    }

    /**
     * 返回值使用实际序列化字段,可空字段允许被序列化器省略
     */
    fun output(type: KType): JsonNode = json(describe(type, false, emptySet()))

    /**
     * 检查方法上的参数名,避免描述拼写错误或指向框架注入的上下文
     */
    fun descriptions(function: KFunction<*>, parameters: List<KParameter>): Map<String, String> {
        val result = mutableMapOf<String, String>()
        function.findAnnotations<CapabilityParam>().forEach {
            val name = it.name.ifBlank {
                require(parameters.size == 1) { "多个入参或无入参时不能省略参数描述的name:${function.name}" }
                parameters.single().name!!
            }
            require(parameters.any { parameter -> parameter.name == name }) { "参数描述不存在对应入参:$name" }
            require(result.putIfAbsent(name, it.desc) == null) { "参数描述重复:$name" }
            require(
                parameters.single { parameter -> parameter.name == name }.findAnnotations<CapabilityParam>().isEmpty()
            ) {
                "不能同时在方法和参数上重复描述:$name"
            }
        }
        return result
    }

    private fun describe(type: KType, input: Boolean, visiting: Set<KClass<*>>): MutableMap<String, Any> {
        val klass = type.classifier as? KClass<*> ?: error("无法确定能力参数类型:$type,请显式提供Schema")
        val schema: MutableMap<String, Any> = when (klass) {
            String::class, Char::class -> mutableMapOf("type" to "string")
            Boolean::class -> mutableMapOf("type" to "boolean")
            Byte::class, Short::class, Int::class, Long::class, java.math.BigInteger::class -> mutableMapOf("type" to "integer")
            Float::class, Double::class, java.math.BigDecimal::class -> mutableMapOf("type" to "number")
            Unit::class -> mutableMapOf("type" to "null")
            List::class, Set::class, Collection::class -> mutableMapOf(
                "type" to "array", "items" to describe(argument(type, 0), input, visiting)
            )

            Map::class -> {
                require(argument(type, 0).classifier == String::class && !argument(type, 0).isMarkedNullable) {
                    "能力对象的键必须是非空字符串:$type"
                }
                mutableMapOf("type" to "object", "additionalProperties" to describe(argument(type, 1), input, visiting))
            }

            else -> when {
                klass.java.isEnum -> mutableMapOf(
                    "type" to "string",
                    "enum" to klass.java.enumConstants.map { Json.readJsonNode(Json.toJsonString(it)) }
                )

                klass.primaryConstructor != null && !klass.isAbstract && !klass.isValue && klass != Any::class -> objectType(
                    type,
                    klass,
                    input,
                    visiting
                )

                else -> error("不支持自动生成能力参数说明:$type,请显式提供Schema")
            }
        }
        description(klass)?.let { schema["description"] = it }
        if (type.isMarkedNullable && schema["type"] != "null") {
            schema["type"] = listOf(schema.getValue("type"), "null")
            if (schema.containsKey("enum")) schema["enum"] =
                (schema["enum"] as List<*>) + listOf(Json.readJsonNode("null"))
        }
        return schema
    }

    private fun objectType(
        type: KType,
        klass: KClass<*>,
        input: Boolean,
        visiting: Set<KClass<*>>
    ): MutableMap<String, Any> {
        require(klass !in visiting) { "递归对象不能自动生成能力参数说明:$type,请显式提供Schema" }
        val bindings =
            klass.typeParameters.zip(type.arguments.map { it.type ?: error("不支持星投影类型:$type") }).toMap()
        val constructor = klass.primaryConstructor!!.parameters.associateBy { it.name }
        val properties = linkedMapOf<String, Any>()
        val required = mutableListOf<String>()
        klass.memberProperties.filter { it.visibility == KVisibility.PUBLIC }.sortedBy { it.name }.forEach { property ->
            val parameter = constructor[property.name]
            if (input && parameter == null) return@forEach
            val field = property.javaField
            val ignored = field?.getAnnotation(JsonIgnore::class.java) ?: property.getter.findAnnotation<JsonIgnore>()
            if (ignored?.value == true) return@forEach
            val name = (parameter?.findAnnotation<JsonProperty>() ?: field?.getAnnotation(JsonProperty::class.java)
            ?: property.getter.findAnnotation<JsonProperty>())?.value?.ifBlank { null } ?: property.name
            val propertyType = resolve(property.returnType, bindings)
            val schema = describe(propertyType, input, visiting + klass)
            val fieldDescriptions = field?.getAnnotationsByType(CapabilityParam::class.java)?.toList().orEmpty()
            val annotations = buildList {
                addAll(property.findAnnotations<CapabilityParam>())
                addAll(fieldDescriptions)
                addAll(parameter?.findAnnotations<CapabilityParam>().orEmpty())
            }
            singleDescription(annotations.distinct())?.let { schema["description"] = it }
            require(properties.putIfAbsent(name, schema) == null) { "能力对象字段名称重复:$name" }
            if (if (input) parameter?.isOptional == false else !propertyType.isMarkedNullable) required.add(name)
        }
        return objectSchema(properties, required)
    }

    private fun resolve(type: KType, bindings: Map<KTypeParameter, KType>): KType {
        val classifier = type.classifier
        if (classifier is KTypeParameter) {
            val bound = bindings[classifier] ?: error("无法确定泛型参数:$type")
            return (bound.classifier as KClass<*>).createType(
                bound.arguments,
                bound.isMarkedNullable || type.isMarkedNullable
            )
        }
        return (classifier as KClass<*>).createType(type.arguments.map { (val variance, val argumentType = type) ->
            KTypeProjection(variance, argumentType?.let { resolve(it, bindings) })
        }, type.isMarkedNullable)
    }

    private fun argument(type: KType, index: Int): KType =
        type.arguments.getOrNull(index)?.type ?: error("无法确定能力参数元素类型:$type")

    private fun description(element: KAnnotatedElement): String? =
        singleDescription(element.findAnnotations<CapabilityParam>())

    private fun singleDescription(annotations: List<CapabilityParam>): String? {
        require(annotations.size <= 1 && annotations.all { it.name.isBlank() }) { "对象、字段或参数本身只能声明一个不带name的描述" }
        return annotations.singleOrNull()?.desc
    }

    private fun objectSchema(properties: Map<String, Any>, required: List<String>): MutableMap<String, Any> =
        mutableMapOf(
            "type" to "object", "properties" to properties, "required" to required, "additionalProperties" to false
        )

    private fun json(value: Any): JsonNode = Json.readJsonNode(Json.toJsonString(value))
}

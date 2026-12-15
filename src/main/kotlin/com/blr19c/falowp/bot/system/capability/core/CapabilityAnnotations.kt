package com.blr19c.falowp.bot.system.capability.core

import com.blr19c.falowp.bot.system.capability.annotation.Capability
import com.blr19c.falowp.bot.system.capability.annotation.categoryOf
import com.blr19c.falowp.bot.system.json.Json
import com.blr19c.falowp.bot.system.plugin.registerAll
import java.lang.reflect.InvocationTargetException
import kotlin.reflect.KClass
import kotlin.reflect.KFunction
import kotlin.reflect.KParameter
import kotlin.reflect.KVisibility
import kotlin.reflect.full.callSuspendBy
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.memberExtensionFunctions
import kotlin.reflect.full.memberFunctions
import kotlin.reflect.jvm.javaType
import tools.jackson.databind.JsonNode

/**
 * 将插件方法转换为能力注册器
 */
internal object CapabilityAnnotations {
    /**
     * 检查所有声明后注册,注册失败时撤销本次已注册的能力
     * originalClass指定统一的生命周期归属,默认归属声明能力的实例类
     */
    fun register(instance: Any, originalClass: KClass<*> = instance::class) {
        annotatedCapabilities(instance, originalClass).registerAll()
    }

    /**
     * 解析注解但不注册,由调用方管理注册时机和可用范围
     */
    fun resolve(
        instance: Any, originalClass: KClass<*>, available: (CapabilityContext) -> Boolean
    ): List<CapabilityRegister> {
        val functions = instance::class.memberFunctions + instance::class.memberExtensionFunctions
        return functions.mapNotNull { function ->
            function.findAnnotation<Capability>()?.let { create(instance, function, it, originalClass, available) }
        }
    }

    /**
     * 绑定插件实例和可信调用上下文,业务参数按声明类型反序列化
     */
    private fun create(
        instance: Any, function: KFunction<*>, annotation: Capability,
        originalClass: KClass<*>, available: (CapabilityContext) -> Boolean
    ): CapabilityRegister {
        require(function.visibility == KVisibility.PUBLIC && function.typeParameters.isEmpty()) {
            "能力方法必须公开且不能声明泛型:${function.name}"
        }
        val parameters = function.parameters.filter { it.kind != KParameter.Kind.INSTANCE }
        val contexts = parameters.filter { it.type.classifier == CapabilityContext::class }
        val inputs = parameters - contexts.toSet()
        require(contexts.size <= 1 && contexts.none { it.type.isMarkedNullable }) {
            "能力方法最多接收一个非空调用上下文:${function.name}"
        }
        require(inputs.none { it.isVararg || it.kind == KParameter.Kind.EXTENSION_RECEIVER }) {
            "能力业务参数不能是可变参数或扩展接收者:${function.name}"
        }
        require(inputs.all { it.name != null }) { "能力业务参数必须具有参数名:${function.name}" }
        CapabilityTypeSchema.descriptions(function, inputs)
        val inputTypes = inputs.associateWith { Json.objectMapper().typeFactory.constructType(it.type.javaType) }
        val info = CapabilityInfo(
            annotation.id, annotation.name, annotation.desc,
            if (annotation.inputSchema.isBlank()) CapabilityTypeSchema.input(function, inputs)
            else Json.readJsonNode(annotation.inputSchema),
            if (annotation.outputSchema.isBlank()) CapabilityTypeSchema.output(function.returnType)
            else Json.readJsonNode(annotation.outputSchema),
            annotation.auth, annotation.readOnly, category = annotation.categoryOf(instance.javaClass),
            requiresTarget = annotation.requiresTarget
        )
        return CapabilityRegister(info, { value ->
            val arguments = mutableMapOf<KParameter, Any?>()
            function.parameters.firstOrNull { it.kind == KParameter.Kind.INSTANCE }?.let { arguments[it] = instance }
            contexts.singleOrNull()?.let { arguments[it] = this }
            require(value.isObject && value.propertyNames().all { name -> inputs.any { it.name == name } }) {
                "能力输入必须为按业务参数名组织的对象"
            }
            inputs.forEach { parameter ->
                val name = parameter.name!!
                if (value.has(name)) {
                    val argument = value.path(name)
                    val jsonNode = parameter.type.classifier == JsonNode::class
                    require(!argument.isNull || parameter.type.isMarkedNullable || jsonNode) { "能力参数不能为空:$name" }
                    arguments[parameter] = if (jsonNode && !parameter.type.isMarkedNullable) {
                        argument
                    } else decodeCapabilityInput {
                        Json.objectMapper().readValue<Any>(argument.toString(), inputTypes.getValue(parameter))
                    }
                } else {
                    require(parameter.isOptional) { "缺少能力参数:$name" }
                }
            }
            val result = try {
                function.callSuspendBy(arguments)
            } catch (exception: InvocationTargetException) {
                throw exception.targetException
            }
            if (result == null || result == Unit) Json.readJsonNode("null")
            else Json.readJsonNode(Json.toJsonString(result))
        }, originalClass) { context ->
            val hasMessage = if (context.target == null) context.botApi != null else context.message != null
            available(context) && (!annotation.requiresMessage || hasMessage)
        }
    }
}

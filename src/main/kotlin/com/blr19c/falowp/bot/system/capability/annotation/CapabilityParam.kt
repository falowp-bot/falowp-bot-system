package com.blr19c.falowp.bot.system.capability.annotation

/**
 * 能力参数和返回对象说明
 * 用于类时描述整个对象,用于属性或字段时描述该字段
 * 用于方法时通过name指定业务参数,多个参数分别声明,单个参数可省略name
 * 用于类、属性、字段或参数本身时不填写name
 */
@Target(
    AnnotationTarget.CLASS, AnnotationTarget.PROPERTY, AnnotationTarget.FIELD,
    AnnotationTarget.FUNCTION, AnnotationTarget.VALUE_PARAMETER
)
@Retention(AnnotationRetention.RUNTIME)
@Repeatable
annotation class CapabilityParam(
    val desc: String,
    val name: String = "",
)

package com.blr19c.falowp.bot.system.capability.annotation

import java.lang.annotation.Inherited

/**
 * 一组能力的默认展示分类,支持声明在插件基类或适配器扩展文件上
 */
@Inherited
@Target(AnnotationTarget.CLASS, AnnotationTarget.FILE)
@Retention(AnnotationRetention.RUNTIME)
annotation class CapabilityCategory(val value: String)

/**
 * 方法上的分类优先于声明能力的类或文件
 */
fun Capability.categoryOf(owner: Class<*>): String =
    category.ifBlank { owner.getAnnotation(CapabilityCategory::class.java)?.value.orEmpty() }

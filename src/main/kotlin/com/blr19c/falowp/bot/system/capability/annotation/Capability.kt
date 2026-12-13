package com.blr19c.falowp.bot.system.capability.annotation

import com.blr19c.falowp.bot.system.api.ApiAuth

/**
 * 插件额外提供的能力,插件初始化后自动注册
 * 方法必须公开,支持普通方法和挂起方法
 * 业务参数按参数名组成输入对象,可通过扩展接收者或方法参数注入CapabilityContext
 * 默认根据类型和CapabilityParam生成输入输出说明,显式Schema用于无法自动描述的类型
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class Capability(
    val id: String,
    val name: String,
    val desc: String = "",
    val inputSchema: String = "",
    val outputSchema: String = "",
    val auth: ApiAuth = ApiAuth.ORDINARY_MEMBER,
    val readOnly: Boolean = false,
    /**
     * 展示分类,未指定时使用所属类或文件的默认分类
     */
    val category: String = "",
)

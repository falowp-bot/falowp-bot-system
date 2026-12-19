package com.blr19c.falowp.bot.system.utils

import java.lang.reflect.UndeclaredThrowableException
import java.util.*

/**
 * 反射异常处理工具
 */
object ReflectionUtils {

    /**
     * 跳过反射和代理包装，遇到缺少原因或循环引用的异常时停止解包
     */
    fun skipReflectionException(throwable: Throwable): Throwable {
        val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        var current = throwable
        while (current is ReflectiveOperationException || current is UndeclaredThrowableException) {
            if (!visited.add(current)) break
            current = current.cause ?: break
        }
        return current
    }
}

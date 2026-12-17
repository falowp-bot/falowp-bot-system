package com.blr19c.falowp.bot.system.web

import com.blr19c.falowp.bot.system.capability.core.CapabilityFailure
import com.blr19c.falowp.bot.system.capability.core.CapabilityFailure.Reason
import com.blr19c.falowp.bot.system.json.Json
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*

/**
 * 仅包装能力的执行或提交,接入方自行处理登录、请求校验和授权
 */
@Suppress("unused")
suspend inline fun ApplicationCall.respondCapability(status: HttpStatusCode = HttpStatusCode.OK, block: () -> Any) {
    val result = try {
        block()
    } catch (ex: Exception) {
        val failure = CapabilityFailure.from(ex)
        respondText(Json.toJsonString(failure), ContentType.Application.Json, failure.status())
        return
    }
    respondText(Json.toJsonString(result), ContentType.Application.Json, status)
}

/**
 * 外部服务拒绝请求时保留本地会话,避免误触发登录或凭据重置
 */
@PublishedApi
internal fun CapabilityFailure.status(): HttpStatusCode = when (reason) {
    Reason.INVALID_INPUT -> HttpStatusCode.BadRequest
    Reason.ACCESS_DENIED -> HttpStatusCode.Forbidden
    Reason.INVALID_STATE -> HttpStatusCode.Conflict
    Reason.BUSY -> HttpStatusCode.TooManyRequests
    Reason.TIMEOUT -> HttpStatusCode.GatewayTimeout
    Reason.INVALID_OUTPUT, Reason.INTERNAL -> HttpStatusCode.InternalServerError
    else -> HttpStatusCode.FailedDependency
}

/**
 * 根据外部服务的HTTP状态提供默认分类,有业务错误码时由插件优先判断
 */
@Suppress("unused")
fun serviceFailure(status: Int, code: Long? = null): CapabilityFailure {
    val reason = when (status) {
        in 200..299 -> if (code == null) Reason.INVALID_RESPONSE else Reason.BUSINESS
        401 -> Reason.AUTHENTICATION
        403 -> Reason.FORBIDDEN
        404 -> Reason.NOT_FOUND
        408, 504 -> Reason.SERVICE_TIMEOUT
        429 -> Reason.RATE_LIMIT
        in 500..599 -> Reason.UNAVAILABLE
        else -> Reason.BUSINESS
    }
    return CapabilityFailure(reason, code ?: status.takeIf { it in 400..599 }?.toLong())
}

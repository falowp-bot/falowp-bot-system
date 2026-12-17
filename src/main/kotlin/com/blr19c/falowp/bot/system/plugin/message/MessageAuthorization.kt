package com.blr19c.falowp.bot.system.plugin.message

import com.blr19c.falowp.bot.system.api.BotApi
import com.blr19c.falowp.bot.system.listener.hooks.MessagePluginExecutionHook
import com.blr19c.falowp.bot.system.listener.hooks.NoAuthorizationHook
import com.blr19c.falowp.bot.system.plugin.hook.HookJoinPoint
import com.blr19c.falowp.bot.system.plugin.hook.HookManager
import com.blr19c.falowp.bot.system.systemText

/**
 * 收到指令和手动触发执行钩子共用拒绝流程，仅对可回复的会话发送默认提示
 */
internal fun deniedMessage(botApi: BotApi, hook: MessagePluginExecutionHook): HookJoinPoint {
    return HookManager.buildHookJoinPoint(NoAuthorizationHook(hook), botApi) {
        val message = botApi.receiveMessage
        if (message.group() || message.private()) botApi.sendReplyIfNotBlank(systemText("permissionDenied"))
    }
}

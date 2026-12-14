package com.blr19c.falowp.bot.system.plugin.help

import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import com.blr19c.falowp.bot.system.systemConfigListProperty
import kotlinx.coroutines.CancellationException

/**
 * 帮助图片渲染器，由插件实现并随插件启停
 */
fun interface HelpRenderer {
    /**
     * 实现方可覆盖默认顺序，数值越小越先尝试
     */
    @Suppress("SameReturnValue")
    val order: Int get() = 0

    /**
     * 返回渲染后的图片字节，无法展示当前内容时返回 null 交给下一个渲染器
     */
    suspend fun renderHelp(page: HelpPage): ByteArray?
}

/**
 * 按配置中的实现类名优先尝试，未指定的渲染器沿用默认顺序
 * 每次请求读取当前配置，插件停用时继续尝试其他实现
 */
internal suspend fun HelpPage.render(): ByteArray {
    val renderers = PluginRuntime.enabledInstances(HelpRenderer::class)
    check(renderers.isNotEmpty()) { "没有已启用的帮助渲染器，请加载或启用帮助渲染插件" }
    val preferred = systemConfigListProperty("help.renderers") { emptyList() }.map { it.trim() }.filter { it.isNotEmpty() }
    val failures = mutableListOf<Exception>()
    val candidates = renderers.mapNotNull { renderer ->
        val order = renderer.attempt(failures) { order } ?: return@mapNotNull null
        val index = preferred.indexOfFirst { it == renderer.javaClass.name || it == renderer.javaClass.simpleName }
        Candidate(renderer, if (index < 0) Int.MAX_VALUE else index, order)
    }.sortedWith(compareBy(Candidate::priority, Candidate::order))
    for (candidate in candidates) {
        val image = candidate.renderer.attempt(failures) {
            renderHelp(this@render)?.also { check(it.isNotEmpty()) { "返回的图片为空" } }
        }
        if (image != null) return image
    }
    val names = renderers.joinToString { it.javaClass.name }
    val error = IllegalStateException("无法渲染帮助「$title」，已尝试 $names", failures.firstOrNull())
    failures.drop(1).forEach(error::addSuppressed)
    throw error
}

private class Candidate(val renderer: HelpRenderer, val priority: Int, val order: Int)

/**
 * 读取优先级和执行渲染均受插件生命周期约束，单个实现失败不影响其他实现
 */
private suspend fun <T> HelpRenderer.attempt(failures: MutableList<Exception>, block: suspend HelpRenderer.() -> T): T? {
    return try {
        PluginRuntime.executeIfEnabled(this::class) { block() }
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        failures.add(IllegalStateException("${javaClass.name} 渲染失败", ex))
        null
    }
}

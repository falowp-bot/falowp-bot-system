package com.blr19c.falowp.bot.system.plugin.help

import com.blr19c.falowp.bot.system.plugin.PluginRuntime
import com.blr19c.falowp.bot.system.plugin.PluginUtils
import com.blr19c.falowp.bot.system.systemConfigListProperty
import com.blr19c.falowp.bot.system.systemConfigProperty
import kotlinx.coroutines.CancellationException

/**
 * 每次请求独立选择渲染器，不缓存插件实例和运行状态
 */
internal suspend fun HelpPage.render(): ByteArray = HelpRenderManager().render(this)

private class HelpRenderManager {
    private val failures = mutableListOf<Exception>()

    suspend fun render(page: HelpPage): ByteArray {
        val image = when (page) {
            is HelpPage.Menu -> menuRenderer()?.draw(page)
            is HelpPage.Detail -> detailRenderer(page.item)?.draw(page)
        }
        if (image != null) return image
        for (candidate in commonRenderers()) {
            candidate.renderer.draw(page)?.let { return it }
        }
        val error = IllegalStateException("无法渲染帮助「${page.title}」，请检查已启用的帮助渲染器", failures.firstOrNull())
        failures.drop(1).forEach(error::addSuppressed)
        throw error
    }

    /**
     * 目录仅接受应用指定的实现，简单类名重复时回退到通用渲染器
     */
    private fun menuRenderer(): HelpMenuRenderer? {
        val name = systemConfigProperty("help.menuRenderer") { "" }.trim()
        if (name.isEmpty()) return null
        return PluginRuntime.enabledInstances(HelpMenuRenderer::class).singleOrNull {
            it.javaClass.isAnnotationPresent(PluginUtils::class.java) && it.matches(name)
        }
    }

    private fun detailRenderer(item: HelpItem): HelpDetailRenderer? {
        if (!item.enabled) return null
        return PluginRuntime.enabledInstance(item.owner, HelpDetailRenderer::class)
    }

    private suspend fun commonRenderers(): List<Candidate> {
        val preferred = systemConfigListProperty("help.renderers") { emptyList() }.map { it.trim() }
        return PluginRuntime.enabledInstances(CommonHelpRenderer::class).mapNotNull { renderer ->
            if (!renderer.javaClass.isAnnotationPresent(PluginUtils::class.java)) return@mapNotNull null
            val order = renderer.attempt { renderer.order } ?: return@mapNotNull null
            val index = preferred.indexOfFirst { renderer.matches(it) }
            Candidate(renderer, if (index < 0) Int.MAX_VALUE else index, order)
        }.sortedWith(compareBy(Candidate::priority, Candidate::order))
    }

    private fun HelpRenderer<*>.matches(name: String) = javaClass.name == name || javaClass.simpleName == name

    private suspend fun <P : HelpPage> HelpRenderer<P>.draw(page: P): ByteArray? = attempt {
        renderHelp(page)?.also { check(it.isNotEmpty()) { "返回的图片为空" } }
    }

    /**
     * 读取优先级和执行渲染均受插件生命周期约束，单个实现失败不影响其他实现
     */
    private suspend fun <T> HelpRenderer<*>.attempt(block: suspend () -> T): T? {
        return try {
            PluginRuntime.executeIfEnabled(this::class) { block() }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            failures.add(IllegalStateException("${javaClass.name} 渲染失败", ex))
            null
        }
    }

    private class Candidate(val renderer: CommonHelpRenderer, val priority: Int, val order: Int)
}

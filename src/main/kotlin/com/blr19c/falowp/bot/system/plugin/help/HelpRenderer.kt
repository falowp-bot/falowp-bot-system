package com.blr19c.falowp.bot.system.plugin.help

/**
 * 帮助图片渲染器。框架仅发现 [HelpMenuRenderer]、[HelpDetailRenderer] 和 [CommonHelpRenderer] 三种实现
 */
interface HelpRenderer<in P : HelpPage> {
    /**
     * 返回渲染后的图片字节，无法展示当前内容时返回 null 交给通用渲染器
     */
    suspend fun renderHelp(page: P): ByteArray?
}

/**
 * 应用目录渲染器，由 bot.system.help.menuRenderer 显式指定插件工具类名
 */
fun interface HelpMenuRenderer : HelpRenderer<HelpPage.Menu>

/**
 * 插件专属详情渲染器，仅在请求该插件的帮助时调用，可由多个插件委托给同一实现
 */
fun interface HelpDetailRenderer : HelpRenderer<HelpPage.Detail>

/**
 * 通用渲染器，由插件工具实现，为目录和详情提供默认样式
 */
fun interface CommonHelpRenderer : HelpRenderer<HelpPage> {
    /**
     * 未在 bot.system.help.renderers 指定顺序时，数值越小越先尝试
     */
    @Suppress("SameReturnValue")
    val order: Int get() = 0
}

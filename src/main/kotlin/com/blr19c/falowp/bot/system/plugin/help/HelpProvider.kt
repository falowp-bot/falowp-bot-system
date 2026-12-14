package com.blr19c.falowp.bot.system.plugin.help

/**
 * 插件的结构化帮助
 * 启用期间请求详情时读取 [help]，目录不会调用该属性
 * 停用、无结构化内容或仅查询简介时使用插件注解中的 desc
 */
interface HelpProvider {
    val help: HelpContent
}

/**
 * 帮助文档，[accent] 为 RGB 主题色，[hero] 可替换默认标题区
 */
class HelpContent internal constructor(
    val accent: Int,
    val hero: HelpHero?,
    val blocks: List<HelpBlock>
)

/**
 * 标题区，可附带小标题、简介和插件内的插图
 */
data class HelpHero(val title: String, val subtitle: String, val label: String, val image: String?)

/**
 * 提示和卡片的语义颜色，默认使用文档主题色
 */
@Suppress("unused")
enum class HelpTone { PRIMARY, INFO, SUCCESS, WARNING, ERROR }

/**
 * 正文和插图的水平对齐方式
 */
@Suppress("unused")
enum class HelpAlign { LEFT, CENTER, RIGHT }

/**
 * 正文层级，由渲染器匹配字体和字号
 */
@Suppress("unused")
enum class HelpTextStyle { BODY, STRONG, CAPTION }

/**
 * 帮助内容元素，具体排版由渲染器决定
 */
sealed interface HelpBlock {
    data class Text(val value: String, val style: HelpTextStyle, val align: HelpAlign) : HelpBlock
    data class Section(val title: String, val blocks: List<HelpBlock>) : HelpBlock
    data class Item(val name: String, val description: String) : HelpBlock
    data class Image(val path: String, val alt: String, val width: Int?, val align: HelpAlign) : HelpBlock
    data class Note(val value: String, val tone: HelpTone) : HelpBlock
    data class Code(val value: String) : HelpBlock
    data class Badges(val labels: List<String>, val tone: HelpTone) : HelpBlock
    data class Steps(val steps: List<String>) : HelpBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : HelpBlock
    data class Grid(val columns: Int, val cards: List<HelpCard>) : HelpBlock
    data object Divider : HelpBlock
    data class Html(val value: String) : HelpBlock
}

/**
 * 分栏卡片，同一行的卡片按内容自动等高
 */
data class HelpCard(val title: String, val tone: HelpTone, val blocks: List<HelpBlock>)

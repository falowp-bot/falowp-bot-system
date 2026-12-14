@file:Suppress("unused")

package com.blr19c.falowp.bot.system.plugin.help

/**
 * 构建插件详情，[accent] 使用 0xRRGGBB 格式的主题色
 */
fun help(accent: Int = 0x475AC4, block: HelpBuilder.() -> Unit): HelpContent {
    require(accent in 0..0xFFFFFF) { "主题色必须是 RGB 颜色" }
    return HelpBuilder().apply(block).build(accent)
}

/**
 * 限定分组、卡片和表格的构建作用域
 */
@DslMarker
annotation class HelpDsl

/**
 * 帮助文档构建器
 */
@HelpDsl
class HelpBuilder internal constructor() : HelpGroupBuilder() {
    private var header: HelpHero? = null

    /**
     * 自定义标题区，[image] 为插件资源目录内的插图
     */
    fun hero(title: String, subtitle: String = "", label: String = "", image: String? = null) {
        require(header == null) { "帮助文档只能设置一个标题区" }
        require(title.isNotBlank()) { "帮助标题不能为空" }
        image?.let(::checkImagePath)
        header = HelpHero(title, subtitle, label, image)
    }

    internal fun build(accent: Int) = HelpContent(accent, header, snapshot())
}

/**
 * 正文及分组内可使用的内容
 */
@HelpDsl
open class HelpGroupBuilder internal constructor() {
    private val blocks = mutableListOf<HelpBlock>()

    /**
     * 添加正文，保留换行
     */
    fun text(value: String, style: HelpTextStyle = HelpTextStyle.BODY, align: HelpAlign = HelpAlign.LEFT) {
        if (value.isNotBlank()) blocks.add(HelpBlock.Text(value, style, align))
    }

    /**
     * 添加带标题的分组，空分组不展示
     */
    fun section(title: String, block: HelpGroupBuilder.() -> Unit) {
        val children = HelpGroupBuilder().apply(block).snapshot()
        if (children.isNotEmpty()) blocks.add(HelpBlock.Section(title, children))
    }

    /**
     * 添加功能名称及使用说明
     */
    fun item(name: String, description: String) {
        blocks.add(HelpBlock.Item(name, description))
    }

    /**
     * 添加插件资源目录中的图片，宽度以像素为单位，按比例缩放
     */
    fun image(path: String, alt: String = "", width: Int? = null, align: HelpAlign = HelpAlign.LEFT) {
        checkImagePath(path)
        require(width == null || width > 0) { "帮助图片宽度必须大于0" }
        blocks.add(HelpBlock.Image(path, alt, width, align))
    }

    /**
     * 添加带颜色的提示
     */
    fun note(value: String, tone: HelpTone = HelpTone.PRIMARY) {
        blocks.add(HelpBlock.Note(value, tone))
    }

    /**
     * 添加代码或命令示例，保留缩进
     */
    fun code(value: String) {
        blocks.add(HelpBlock.Code(value))
    }

    /**
     * 添加一组自动换行的标签
     */
    fun badges(vararg labels: String, tone: HelpTone = HelpTone.PRIMARY) {
        val values = labels.filter { it.isNotBlank() }
        if (values.isNotEmpty()) blocks.add(HelpBlock.Badges(values, tone))
    }

    /**
     * 按声明顺序自动编号
     */
    fun steps(vararg steps: String) {
        val values = steps.filter { it.isNotBlank() }
        if (values.isNotEmpty()) blocks.add(HelpBlock.Steps(values))
    }

    /**
     * 添加表格，每行与表头的列数必须一致
     */
    fun table(vararg headers: String, block: HelpTableBuilder.() -> Unit) {
        require(headers.isNotEmpty()) { "表格需要表头" }
        val table = HelpTableBuilder(headers.size).apply(block)
        if (table.rows.isNotEmpty()) blocks.add(HelpBlock.Table(headers.toList(), table.rows.toList()))
    }

    /**
     * 添加分栏卡片，按行排列
     */
    fun grid(columns: Int = 2, block: HelpGridBuilder.() -> Unit) {
        require(columns in 1..3) { "帮助卡片支持1到3列" }
        val grid = HelpGridBuilder().apply(block)
        if (grid.cards.isNotEmpty()) blocks.add(HelpBlock.Grid(columns, grid.cards.toList()))
    }

    /**
     * 添加分隔线
     */
    fun divider() {
        blocks.add(HelpBlock.Divider)
    }

    /**
     * 添加插件提供的可信 HTML 片段
     */
    fun html(value: String) {
        if (value.isNotBlank()) blocks.add(HelpBlock.Html(value))
    }

    internal fun snapshot(): List<HelpBlock> = blocks.toList()
}

/**
 * 分栏卡片构建器
 */
@HelpDsl
class HelpGridBuilder internal constructor() {
    internal val cards = mutableListOf<HelpCard>()

    /**
     * 添加卡片，卡片内可继续排版
     */
    fun card(title: String, tone: HelpTone = HelpTone.PRIMARY, block: HelpGroupBuilder.() -> Unit) {
        val children = HelpGroupBuilder().apply(block).snapshot()
        cards.add(HelpCard(title, tone, children))
    }
}

/**
 * 表格构建器
 */
@HelpDsl
class HelpTableBuilder internal constructor(private val columns: Int) {
    internal val rows = mutableListOf<List<String>>()

    /**
     * 按表头顺序追加一行
     */
    fun row(vararg cells: String) {
        require(cells.size == columns) { "表格第${rows.size + 1}行需要${columns}列" }
        rows.add(cells.toList())
    }
}

private fun checkImagePath(path: String) {
    require(path.none { it in "\\:?#%" || it.isISOControl() } &&
            path.split('/').none { it.isBlank() || it == "." || it == ".." }) {
        "帮助图片必须使用插件资源目录内的相对路径"
    }
}

package io.github.asterker.waitinglist.data

import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

// Formatted text from a vatsim.uk report: mentors write notes in a rich-text editor with bold,
// italic, underline, strikethrough, super/subscript, links, three named colours, headings,
// alignment, quotes, code blocks, lists and tables. Kept free of UI types so it can be tested.
data class RichText(val blocks: List<RichBlock>) {
    // The text without formatting, with line breaks between blocks.
    val plain: String get() = blocks.joinToString("\n") { it.plain }.trim()
}

sealed interface RichBlock {
    val plain: String
}

enum class RichAlign { Start, Center, End }

// A paragraph or heading (level 2 or 3). An empty paragraph is a deliberate blank line.
data class RichParagraph(val spans: List<RichSpan>, val heading: Int = 0, val align: RichAlign = RichAlign.Start) : RichBlock {
    override val plain: String get() = spans.joinToString("") { it.text }
}

data class RichList(val ordered: Boolean, val items: List<List<RichBlock>>) : RichBlock {
    override val plain: String
        get() = items.mapIndexed { i, item ->
            (if (ordered) "${i + 1}. " else "• ") + item.joinToString("\n") { it.plain }
        }.joinToString("\n")
}

data class RichQuote(val blocks: List<RichBlock>) : RichBlock {
    override val plain: String get() = blocks.joinToString("\n") { it.plain }
}

data class RichCode(val text: String) : RichBlock {
    override val plain: String get() = text
}

data class RichTable(val rows: List<List<List<RichSpan>>>) : RichBlock {
    override val plain: String get() = rows.joinToString("\n") { row -> row.joinToString(" | ") { cell -> cell.joinToString("") { it.text } } }
}

// A colour with its light-mode and dark-mode shades, as ARGB.
data class RichColor(val light: Long, val dark: Long)

data class RichSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val superscript: Boolean = false,
    val subscript: Boolean = false,
    val code: Boolean = false,
    val color: RichColor? = null,
    val link: String? = null,
)

object RichTextParser {
    // vatsim.uk's named note colours, light and dark shades.
    val NamedColors = mapOf(
        "improvement" to RichColor(0xFF16A34A, 0xFF4ADE80),
        "regression" to RichColor(0xFFDC2626, 0xFFF87171),
        "homework" to RichColor(0xFF7C3AED, 0xFFA78BFA),
    )

    private val blockTags = setOf("p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "blockquote", "pre", "table", "hr")
    private val blockSelector = blockTags.joinToString(",")

    fun parse(root: Element): RichText? {
        val text = RichText(tidy(blocks(root)))
        return text.takeIf { it.plain.isNotBlank() }
    }

    private fun blocks(element: Element): List<RichBlock> {
        val out = mutableListOf<RichBlock>()
        val pending = mutableListOf<RichSpan>()
        fun flush() {
            if (pending.isNotEmpty()) {
                // Loose text, as in plain-text notes: each line becomes its own paragraph.
                splitLines(pending).forEach { out += RichParagraph(trim(it)) }
                pending.clear()
            }
        }

        for (node in element.childNodes()) {
            if (node is TextNode) {
                if (node.isBlank && pending.isEmpty()) continue
                pending += RichSpan(normalise(node.wholeText))
                continue
            }
            if (node !is Element) continue
            when (val tag = node.normalName()) {
                in blockTags -> {
                    flush()
                    when (tag) {
                        "p" -> out += RichParagraph(trim(inline(node, RichSpan(""))), align = align(node))
                        "h1", "h2" -> out += RichParagraph(trim(inline(node, RichSpan(""))), heading = 2, align = align(node))
                        "h3", "h4", "h5", "h6" -> out += RichParagraph(trim(inline(node, RichSpan(""))), heading = 3, align = align(node))
                        "ul", "ol" -> out += RichList(tag == "ol", node.children().filter { it.normalName() == "li" }.map { tidy(blocks(it)) })
                        "blockquote" -> out += RichQuote(tidy(blocks(node)))
                        "pre" -> out += RichCode(node.wholeText().trimEnd('\n'))
                        "table" -> out += RichTable(
                            node.select("tr").map { row ->
                                row.children().filter { it.normalName() in setOf("td", "th") }
                                    .map { cell -> trim(inline(cell, RichSpan("", bold = cell.normalName() == "th"))) }
                            },
                        )
                        "div" -> out += blocks(node)
                        else -> Unit
                    }
                }
                "br" -> pending += RichSpan("\n")
                // Wrappers such as Filament's text item can hold whole paragraphs and lists.
                else -> if (node.select(blockSelector).isNotEmpty()) {
                    flush()
                    out += blocks(node)
                } else {
                    pending += inline(node, RichSpan(""))
                }
            }
        }
        flush()
        return out
    }

    // Inline content of an element, carrying formatting down from its parents.
    private fun inline(element: Element, style: RichSpan): List<RichSpan> {
        val styled = applyTag(element, style)
        val out = mutableListOf<RichSpan>()
        for (node: Node in element.childNodes()) {
            when (node) {
                is TextNode -> out += styled.copy(text = normalise(node.wholeText))
                is Element -> when (node.normalName()) {
                    "br" -> out += styled.copy(text = "\n")
                    // Paragraphs inside list items or table cells run on as lines.
                    "p", "div" -> {
                        if (out.isNotEmpty()) out += styled.copy(text = "\n")
                        out += inline(node, styled)
                    }
                    else -> out += inline(node, styled)
                }
            }
        }
        return out
    }

    private fun applyTag(element: Element, style: RichSpan): RichSpan {
        var s = when (element.normalName()) {
            "strong", "b" -> style.copy(bold = true)
            "em", "i" -> style.copy(italic = true)
            "u" -> style.copy(underline = true)
            "s", "strike", "del" -> style.copy(strike = true)
            "sup" -> style.copy(superscript = true)
            "sub" -> style.copy(subscript = true)
            "code" -> style.copy(code = true)
            "a" -> style.copy(link = element.absUrl("href").ifEmpty { element.attr("href") }.ifEmpty { null })
            else -> style
        }
        color(element)?.let { s = s.copy(color = it) }
        return s
    }

    // Colours come as data-color="improvement" with "--color: #16a34a; --dark-color: #4ade80"
    // in the style, or occasionally a plain "color: ..." style.
    fun color(element: Element): RichColor? {
        NamedColors[element.attr("data-color").lowercase()]?.let { return it }
        val style = styleMap(element)
        val light = style["--color"]?.let(::parseColor) ?: style["color"]?.let(::parseColor) ?: return null
        val dark = style["--dark-color"]?.let(::parseColor) ?: light
        return RichColor(light, dark)
    }

    private fun align(element: Element): RichAlign = when (styleMap(element)["text-align"]) {
        "center" -> RichAlign.Center
        "right", "end" -> RichAlign.End
        else -> RichAlign.Start
    }

    private fun styleMap(element: Element): Map<String, String> =
        element.attr("style").split(';').mapNotNull { part ->
            val colon = part.indexOf(':')
            if (colon <= 0) null else part.substring(0, colon).trim().lowercase() to part.substring(colon + 1).trim().lowercase()
        }.toMap()

    // #rgb, #rrggbb or rgb(r, g, b).
    fun parseColor(value: String): Long? {
        val v = value.trim()
        Regex("""#([0-9a-f]{3})""").matchEntire(v)?.let { m ->
            val hex = m.groupValues[1].map { "$it$it" }.joinToString("")
            return 0xFF000000 or hex.toLong(16)
        }
        Regex("""#([0-9a-f]{6})""").matchEntire(v)?.let { return 0xFF000000 or it.groupValues[1].toLong(16) }
        Regex("""rgba?\((\d+)\s*,\s*(\d+)\s*,\s*(\d+).*\)""").matchEntire(v)?.let { m ->
            val (r, g, b) = m.destructured
            return 0xFF000000 or (r.toLong().coerceIn(0, 255) shl 16) or (g.toLong().coerceIn(0, 255) shl 8) or b.toLong().coerceIn(0, 255)
        }
        return null
    }

    // Collapses runs of spaces and tabs but keeps line breaks, which plain-text notes rely on.
    private fun normalise(text: String): String = text.replace(' ', ' ').replace(Regex("[ \t\r\u000C]+"), " ")

    private fun splitLines(spans: List<RichSpan>): List<List<RichSpan>> {
        val lines = mutableListOf(mutableListOf<RichSpan>())
        for (span in spans) {
            val parts = span.text.split('\n')
            parts.forEachIndexed { i, part ->
                if (i > 0) lines += mutableListOf<RichSpan>()
                if (part.isNotEmpty()) lines.last() += span.copy(text = part)
            }
        }
        return lines
    }

    // Trims whitespace at the edges of a run of spans and drops empty pieces.
    private fun trim(spans: List<RichSpan>): List<RichSpan> {
        val list = spans.filter { it.text.isNotEmpty() }.toMutableList()
        while (list.isNotEmpty() && list.first().text.isBlank()) list.removeAt(0)
        while (list.isNotEmpty() && list.last().text.isBlank()) list.removeAt(list.lastIndex)
        if (list.isEmpty()) return list
        list[0] = list[0].copy(text = list[0].text.trimStart())
        list[list.lastIndex] = list.last().copy(text = list.last().text.trimEnd())
        return list
    }

    // Removes blank lines at the start and end, and keeps at most one blank line in a row.
    private fun tidy(blocks: List<RichBlock>): List<RichBlock> {
        fun blank(b: RichBlock) = b is RichParagraph && b.plain.isBlank()
        val out = mutableListOf<RichBlock>()
        for (block in blocks) {
            if (blank(block) && (out.isEmpty() || blank(out.last()))) continue
            out += block
        }
        while (out.isNotEmpty() && blank(out.last())) out.removeAt(out.lastIndex)
        return out
    }
}

package io.github.asterker.waitinglist.data

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Notes HTML as vatsim.uk's rich editor stores it (TipTap output, Filament's text colour marks).
class RichTextTest {
    private fun parse(html: String): RichText =
        RichTextParser.parse(Jsoup.parse("<div id='root'>$html</div>", "https://www.vatsim.uk/").getElementById("root")!!)!!

    private fun spans(text: RichText, block: Int = 0) = (text.blocks[block] as RichParagraph).spans

    @Test
    fun readsNamedColours() {
        val text = parse(
            """<p>Good <span class="color" data-color="improvement" style="--color: #16a34a; --dark-color: #4ade80">readbacks</span>,
               <span class="color" data-color="regression" style="--color: #dc2626; --dark-color: #f87171">late handoffs</span>,
               <span class="color" data-color="homework" style="--color: #7c3aed; --dark-color: #a78bfa">read the MATS</span>.</p>""",
        )
        val coloured = spans(text).filter { it.color != null }
        assertEquals(listOf("readbacks", "late handoffs", "read the MATS"), coloured.map { it.text })
        assertEquals(RichColor(0xFF16A34A, 0xFF4ADE80), coloured[0].color)
        assertEquals(RichColor(0xFFDC2626, 0xFFF87171), coloured[1].color)
        assertEquals(RichColor(0xFF7C3AED, 0xFFA78BFA), coloured[2].color)
    }

    @Test
    fun readsColoursFromStyle() {
        val text = parse("""<p><span style="--color: #0ea5e9; --dark-color: #38bdf8">sky</span> <span style="color: rgb(255, 0, 0)">red</span></p>""")
        assertEquals(RichColor(0xFF0EA5E9, 0xFF38BDF8), spans(text).first { it.text == "sky" }.color)
        assertEquals(RichColor(0xFFFF0000, 0xFFFF0000), spans(text).first { it.text == "red" }.color)
    }

    @Test
    fun readsTextStyles() {
        val text = parse("<p><strong>bold</strong> <em>italic</em> <u>under</u> <s>gone</s> x<sup>2</sup> C<sub>n</sub> <code>QNH</code> <a href=\"/training\">link</a></p>")
        val s = spans(text).associateBy { it.text }
        assertTrue(s.getValue("bold").bold)
        assertTrue(s.getValue("italic").italic)
        assertTrue(s.getValue("under").underline)
        assertTrue(s.getValue("gone").strike)
        assertTrue(s.getValue("2").superscript)
        assertTrue(s.getValue("n").subscript)
        assertTrue(s.getValue("QNH").code)
        assertEquals("https://www.vatsim.uk/training", s.getValue("link").link)
    }

    @Test
    fun readsNestedStyles() {
        val text = parse("""<p><strong><span data-color="regression">Bold red</span></strong></p>""")
        val span = spans(text).single()
        assertTrue(span.bold)
        assertEquals(RichTextParser.NamedColors["regression"], span.color)
    }

    @Test
    fun readsBlocks() {
        val text = parse(
            """<h2>Summary</h2><p style="text-align: center">Centred</p>
               <ul><li><p>One</p></li><li><p>Two</p></li></ul>
               <ol><li><p>First</p></li></ol>
               <blockquote><p>Quoted</p></blockquote>
               <pre><code>EGLL_TWR
119.725</code></pre>
               <table><tbody><tr><th><p>Item</p></th><th><p>Grade</p></th></tr><tr><td><p>Taxi</p></td><td><p>Good</p></td></tr></tbody></table>""",
        )
        val (heading, centred, bullets, numbers, quote, code, table) = text.blocks
        assertEquals(2, (heading as RichParagraph).heading)
        assertEquals(RichAlign.Center, (centred as RichParagraph).align)
        assertEquals("• One\n• Two", bullets.plain)
        assertEquals(true, (numbers as RichList).ordered)
        assertEquals("Quoted", (quote as RichQuote).plain)
        assertEquals("EGLL_TWR\n119.725", (code as RichCode).text)
        assertEquals("Item | Grade\nTaxi | Good", (table as RichTable).plain)
        assertTrue(table.rows[0][0].single().bold)
    }

    @Test
    fun keepsLinesOfPlainNotes() {
        val text = parse("""<div class="cts-notes-content" style="white-space:pre-wrap">Line one
Line two

After a blank line</div>""")
        assertEquals("Line one\nLine two\n\nAfter a blank line", text.plain)
    }

    @Test
    fun collapsesBlankParagraphs() {
        val text = parse("<p><br></p><p>Text</p><p><br></p><p><br></p><p>More</p><p><br></p>")
        assertEquals("Text\n\nMore", text.plain)
    }

    @Test
    fun emptyIsNull() {
        assertNull(RichTextParser.parse(Jsoup.parse("<div id='r'><p><br></p></div>").getElementById("r")!!))
    }

    private operator fun <T> List<T>.component6() = this[5]
    private operator fun <T> List<T>.component7() = this[6]
}

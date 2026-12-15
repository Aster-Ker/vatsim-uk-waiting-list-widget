package io.github.asterker.waitinglist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.asterker.waitinglist.data.RichAlign
import io.github.asterker.waitinglist.data.RichBlock
import io.github.asterker.waitinglist.data.RichCode
import io.github.asterker.waitinglist.data.RichList
import io.github.asterker.waitinglist.data.RichParagraph
import io.github.asterker.waitinglist.data.RichQuote
import io.github.asterker.waitinglist.data.RichSpan
import io.github.asterker.waitinglist.data.RichTable
import io.github.asterker.waitinglist.data.RichText

// Shows a mentor's or examiner's formatted notes: styles, vatsim.uk's note colours (with their
// dark-mode shades), headings, lists, quotes, code blocks, tables and tappable links.
@Composable
fun RichTextView(text: RichText, color: Color, fontSize: TextUnit = 14.sp, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        RichBlocks(text.blocks, color, fontSize)
    }
}

@Composable
private fun RichBlocks(blocks: List<RichBlock>, color: Color, fontSize: TextUnit) {
    val c = LocalPanel.current
    for (block in blocks) {
        when (block) {
            is RichParagraph -> {
                if (block.spans.isEmpty()) {
                    Spacer(Modifier.height(4.dp))
                } else {
                    val size = when (block.heading) {
                        2 -> fontSize * 1.3f
                        3 -> fontSize * 1.15f
                        else -> fontSize
                    }
                    Text(
                        annotated(block.spans),
                        color = if (block.heading > 0) c.foreground else color,
                        fontSize = size,
                        fontWeight = if (block.heading > 0) FontWeight.SemiBold else null,
                        lineHeight = size * 1.4f,
                        textAlign = when (block.align) {
                            RichAlign.Center -> TextAlign.Center
                            RichAlign.End -> TextAlign.End
                            RichAlign.Start -> TextAlign.Start
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            is RichList -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                block.items.forEachIndexed { i, item ->
                    Row {
                        Text(if (block.ordered) "${i + 1}." else "•", color = color, fontSize = fontSize, modifier = Modifier.width(22.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            RichBlocks(item, color, fontSize)
                        }
                    }
                }
            }
            is RichQuote -> Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(c.border))
                Column(Modifier.padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RichBlocks(block.blocks, color, fontSize)
                }
            }
            is RichCode -> Text(
                block.text,
                color = c.foreground,
                fontSize = fontSize * 0.9f,
                fontFamily = FontFamily.Monospace,
                lineHeight = fontSize * 1.35f,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(c.secondary)
                    .border(1.dp, c.border, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
            is RichTable -> Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, c.border, RoundedCornerShape(8.dp)),
            ) {
                block.rows.forEachIndexed { r, row ->
                    if (r > 0) Divider()
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        row.forEachIndexed { i, cell ->
                            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(c.border))
                            Text(
                                annotated(cell),
                                color = color,
                                fontSize = fontSize * 0.95f,
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun annotated(spans: List<RichSpan>): AnnotatedString {
    val c = LocalPanel.current
    val linkStyle = TextLinkStyles(SpanStyle(color = c.info.foreground, textDecoration = TextDecoration.Underline))
    return buildAnnotatedString {
        for (span in spans) {
            val decorations = listOfNotNull(
                TextDecoration.Underline.takeIf { span.underline },
                TextDecoration.LineThrough.takeIf { span.strike },
            )
            val style = SpanStyle(
                color = span.color?.let { Color(if (c.isDark) it.dark else it.light) } ?: Color.Unspecified,
                fontWeight = if (span.bold) FontWeight.Bold else null,
                fontStyle = if (span.italic) FontStyle.Italic else null,
                textDecoration = if (decorations.isEmpty()) null else TextDecoration.combine(decorations),
                baselineShift = when {
                    span.superscript -> BaselineShift.Superscript
                    span.subscript -> BaselineShift.Subscript
                    else -> null
                },
                fontSize = if (span.superscript || span.subscript) 0.75.em else TextUnit.Unspecified,
                fontFamily = if (span.code) FontFamily.Monospace else null,
                background = if (span.code) c.secondary else Color.Unspecified,
            )
            val link = span.link
            if (link != null) {
                withLink(LinkAnnotation.Url(link, linkStyle)) { withStyle(style) { append(span.text) } }
            } else {
                withStyle(style) { append(span.text) }
            }
        }
    }
}

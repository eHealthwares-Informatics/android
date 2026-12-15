package com.ehealthwares.rxsoft.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Lightweight markdown renderer for AI chat replies.
 *
 * Supports headings, paragraphs, unordered/ordered (nested) lists, blockquotes,
 * fenced code blocks, horizontal rules, pipe tables and inline bold, italic,
 * strikethrough, code and links. Links are clickable through [LinkAnnotation].
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    linkColor: Color = color,
    codeBackground: Color = Color(0x1F7F7F7F),
) {
    val blocks = remember(text) { parseMarkdownBlocks(text) }
    val inlineStyles = remember(linkColor, codeBackground) {
        MdInlineStyles(
            link = SpanStyle(
                color = linkColor,
                textDecoration = TextDecoration.Underline,
            ),
            code = SpanStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 0.92.em,
                background = codeBackground,
            ),
            codeBackground = codeBackground,
        )
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        blocks.forEach { block ->
            MdBlockView(block, style, color, inlineStyles)
        }
    }
}

private sealed interface MdBlock
private data class MdHeading(val level: Int, val text: String) : MdBlock
private data class MdParagraph(val text: String) : MdBlock
private data class MdList(val items: List<MdListItem>) : MdBlock
private data class MdListItem(
    val ordered: Boolean,
    val marker: String,
    val text: String,
    val level: Int,
)
private data class MdQuote(val blocks: List<MdBlock>) : MdBlock
private data class MdCode(val language: String, val text: String) : MdBlock
private data object MdDivider : MdBlock
private data class MdTable(
    val header: List<String>,
    val rows: List<List<String>>,
    val alignments: List<String>,
) : MdBlock

private data class MdInlineStyles(
    val link: SpanStyle,
    val code: SpanStyle,
    val codeBackground: Color,
)

private val fenceRegex = Regex("^\\s*```(.*)$")
private val headingRegex = Regex("^\\s{0,3}(#{1,6})\\s+(.*)$")
private val quoteRegex = Regex("^\\s{0,3}>\\s?")
private val hrRegex = Regex("^\\s{0,3}([-*_])(?:\\s*\\1){2,}\\s*$")
private val bulletRegex = Regex("^\\s*[-*+•]\\s+(.*)$")
private val orderedRegex = Regex("^\\s*(\\d+)[.)]\\s+(.*)$")
private val tableSeparatorCellRegex = Regex("^:?-{2,}:?$")

private fun normalizeMarkdownText(text: String): List<String> =
    text.replace("\r\n", "\n").replace('\r', '\n').split('\n')

private fun indentLevel(raw: String): Int {
    val expanded = raw.replace("\t", "  ")
    val spaces = expanded.length - expanded.trimStart().length
    return (spaces / 2).coerceAtMost(3)
}

private fun isLegacyHeading(raw: String): Boolean {
    val line = raw.trim()
    return line.length in 3..40 &&
        line == line.uppercase() &&
        line.any { it in 'A'..'Z' } &&
        line.none { it in 'a'..'z' } &&
        !line.startsWith("|") &&
        !line.startsWith("-") &&
        !line.startsWith("*") &&
        !line.startsWith("+") &&
        !line.startsWith("#") &&
        !line.startsWith(">")
}

private fun parseListItem(raw: String): MdListItem? {
    val level = indentLevel(raw)
    bulletRegex.matchEntire(raw)?.let { match ->
        return MdListItem(ordered = false, marker = "•", text = match.groupValues[1], level = level)
    }
    orderedRegex.matchEntire(raw)?.let { match ->
        return MdListItem(
            ordered = true,
            marker = "${match.groupValues[1]}.",
            text = match.groupValues[2],
            level = level,
        )
    }
    return null
}

private fun isBlockStarter(raw: String): Boolean {
    val line = raw.trim()
    if (line.isEmpty()) return true
    if (fenceRegex.containsMatchIn(raw)) return true
    if (headingRegex.containsMatchIn(raw)) return true
    if (hrRegex.containsMatchIn(raw)) return true
    if (quoteRegex.containsMatchIn(raw)) return true
    if (bulletRegex.matches(raw)) return true
    if (orderedRegex.matches(raw)) return true
    if (line.startsWith("|") && line.length > 1) return true
    if (isLegacyHeading(raw)) return true
    return false
}

private fun splitTableRow(raw: String): List<String> {
    var line = raw.trim()
    if (line.startsWith("|")) line = line.drop(1)
    if (line.endsWith("|")) line = line.dropLast(1)
    return line.split("|").map { it.trim() }
}

private fun isTableStart(lines: List<String>, index: Int): Boolean {
    if (index + 1 >= lines.size) return false
    val header = lines[index].trim()
    val separator = lines[index + 1].trim()
    if (!header.startsWith("|") || header.indexOf('|', 1) == -1) return false
    if (!separator.contains('|') || !separator.contains('-')) return false
    val sepCells = splitTableRow(separator)
    return sepCells.isNotEmpty() && sepCells.all {
        tableSeparatorCellRegex.matches(it.replace(" ", ""))
    }
}

private fun tableAlignments(separator: String): List<String> =
    splitTableRow(separator).map { cell ->
        val value = cell.replace(" ", "")
        val left = value.startsWith(":")
        val right = value.endsWith(":")
        when {
            left && right -> "center"
            right -> "right"
            else -> "left"
        }
    }

private fun parseMarkdownBlocks(text: String): List<MdBlock> {
    val lines = normalizeMarkdownText(text)
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val raw = lines[i]
        val line = raw.trim()
        if (line.isEmpty()) {
            i += 1
            continue
        }

        val fence = fenceRegex.matchEntire(raw)
        if (fence != null) {
            val language = fence.groupValues[1].trim()
            val codeLines = mutableListOf<String>()
            i += 1
            while (i < lines.size && !fenceRegex.containsMatchIn(lines[i])) {
                codeLines.add(lines[i])
                i += 1
            }
            if (i < lines.size) i += 1
            blocks.add(MdCode(language, codeLines.joinToString("\n")))
            continue
        }

        if (isTableStart(lines, i)) {
            val header = splitTableRow(lines[i])
            val alignments = tableAlignments(lines[i + 1])
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().startsWith("|") && lines[i].trim().length > 1) {
                rows.add(splitTableRow(lines[i]))
                i += 1
            }
            blocks.add(MdTable(header, rows, alignments))
            continue
        }

        val heading = headingRegex.matchEntire(raw)
        if (heading != null) {
            val content = heading.groupValues[2]
                .replace(Regex("\\s+#+\\s*$"), "")
                .trim()
            blocks.add(MdHeading(heading.groupValues[1].length, content))
            i += 1
            continue
        }

        if (hrRegex.matches(raw)) {
            blocks.add(MdDivider)
            i += 1
            continue
        }

        if (quoteRegex.containsMatchIn(raw)) {
            val quoteLines = mutableListOf<String>()
            while (i < lines.size && quoteRegex.containsMatchIn(lines[i])) {
                quoteLines.add(lines[i].replace(quoteRegex, ""))
                i += 1
            }
            blocks.add(MdQuote(parseMarkdownBlocks(quoteLines.joinToString("\n"))))
            continue
        }

        val firstItem = parseListItem(raw)
        if (firstItem != null) {
            val items = mutableListOf(firstItem)
            i += 1
            while (i < lines.size) {
                val nextRaw = lines[i]
                if (nextRaw.trim().isEmpty()) break
                val nextItem = parseListItem(nextRaw)
                if (nextItem != null) {
                    items.add(nextItem)
                    i += 1
                    continue
                }
                if (nextRaw.firstOrNull()?.isWhitespace() == true && !isBlockStarter(nextRaw)) {
                    val previous = items.removeAt(items.size - 1)
                    items.add(previous.copy(text = previous.text + "\n" + nextRaw.trim()))
                    i += 1
                    continue
                }
                break
            }
            blocks.add(MdList(items))
            continue
        }

        if (isLegacyHeading(raw)) {
            blocks.add(MdHeading(3, line))
            i += 1
            continue
        }

        val paragraphLines = mutableListOf(line)
        i += 1
        while (i < lines.size && lines[i].trim().isNotEmpty() && !isBlockStarter(lines[i])) {
            paragraphLines.add(lines[i].trim())
            i += 1
        }
        blocks.add(MdParagraph(paragraphLines.joinToString("\n")))
    }
    return blocks
}

private fun isWordChar(ch: Char?): Boolean = ch != null && (ch.isLetterOrDigit() || ch == '_')

private fun findClosingToken(text: String, marker: String, from: Int): Int {
    var index = text.indexOf(marker, from)
    while (index != -1) {
        if (index > from) {
            if (marker == "*") {
                val prev = text.getOrNull(index - 1)
                val next = text.getOrNull(index + 1)
                if (prev != '*' && next != '*') return index
                index = text.indexOf(marker, index + 1)
                continue
            }
            if (marker == "_") {
                if (!isWordChar(text.getOrNull(index - 1)) && !isWordChar(text.getOrNull(index + 1))) {
                    return index
                }
                index = text.indexOf(marker, index + 1)
                continue
            }
            return index
        }
        index = text.indexOf(marker, index + 1)
    }
    return -1
}

private fun safeHref(raw: String): String {
    val value = raw.trim()
    return if (Regex("^(https?:|mailto:|/)", RegexOption.IGNORE_CASE).containsMatchIn(value)) value else "#"
}

private fun AnnotatedString.Builder.appendInlineMarkdown(text: String, styles: MdInlineStyles) {
    var index = 0
    while (index < text.length) {
        val ch = text[index]

        if (ch == '\\' && index + 1 < text.length) {
            append(text[index + 1])
            index += 2
            continue
        }

        if (ch == '`') {
            val end = text.indexOf('`', index + 1)
            if (end > index + 1) {
                withStyle(styles.code) { append(text.substring(index + 1, end)) }
                index = end + 1
                continue
            }
        }

        if (ch == '[') {
            val linkRegex = Regex("^\\[([^\\]]+)\\]\\(([^)\\s]+)\\)")
            val rest = text.substring(index)
            val match = linkRegex.find(rest)
            if (match != null) {
                val label = match.groupValues[1]
                val url = safeHref(match.groupValues[2])
                val link = LinkAnnotation.Url(
                    url = url,
                    styles = TextLinkStyles(style = styles.link),
                )
                withLink(link) {
                    appendInlineMarkdown(label, styles)
                }
                index += match.value.length
                continue
            }
        }

        if ((text.startsWith("http://", index) || text.startsWith("https://", index)) &&
            (index == 0 || text[index - 1].let { it.isWhitespace() || it in "([{\"'" })
        ) {
            var end = index
            while (end < text.length && !text[end].let { it.isWhitespace() || it in "<>\"'`" }) {
                end += 1
            }
            val rawUrl = text.substring(index, end)
            val url = rawUrl.trimEnd(')', '.', ',', ';', ':', '!', '?')
            val trailing = rawUrl.substring(url.length)
            val link = LinkAnnotation.Url(
                url = safeHref(url),
                styles = TextLinkStyles(style = styles.link),
            )
            withLink(link) { append(url) }
            if (trailing.isNotEmpty()) append(trailing)
            index = end
            continue
        }

        var matched = false
        for (marker in listOf("***", "___", "**", "__", "~~", "*", "_")) {
            if (!text.startsWith(marker, index)) continue
            if (marker.startsWith("_") && isWordChar(text.getOrNull(index - 1))) continue
            val end = findClosingToken(text, marker, index + marker.length)
            if (end <= index + marker.length) continue
            val inner = text.substring(index + marker.length, end)
            if (inner.isBlank()) continue
            when (marker) {
                "***", "___" -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        appendInlineMarkdown(inner, styles)
                    }
                }
                "**", "__" -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    appendInlineMarkdown(inner, styles)
                }
                "~~" -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    appendInlineMarkdown(inner, styles)
                }
                else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendInlineMarkdown(inner, styles)
                }
            }
            index = end + marker.length
            matched = true
            break
        }
        if (matched) continue

        append(ch)
        index += 1
    }
}

private fun buildMarkdownString(text: String, styles: MdInlineStyles): AnnotatedString =
    AnnotatedString.Builder().apply { appendInlineMarkdown(text, styles) }.toAnnotatedString()

@Composable
private fun MdBlockView(
    block: MdBlock,
    style: TextStyle,
    color: Color,
    styles: MdInlineStyles,
) {
    when (block) {
        is MdHeading -> {
            val size = when (block.level) {
                1 -> 18.sp
                2 -> 16.sp
                3 -> 15.sp
                else -> 14.sp
            }
            Text(
                text = remember(block.text, styles) { buildMarkdownString(block.text, styles) },
                style = style.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = size,
                    lineHeight = (size.value * 1.35f).sp,
                ),
                color = color,
            )
        }

        is MdParagraph -> {
            Text(
                text = remember(block.text, styles) { buildMarkdownString(block.text, styles) },
                style = style,
                color = color,
            )
        }

        is MdList -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                block.items.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (item.level * 14).dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = item.marker,
                            style = style,
                            color = color,
                            textAlign = if (item.ordered) TextAlign.End else TextAlign.Start,
                            modifier = Modifier.widthIn(min = if (item.ordered) 20.dp else 12.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = remember(item.text, styles) { buildMarkdownString(item.text, styles) },
                            style = style,
                            color = color,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        is MdQuote -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val stroke = 3.dp.toPx()
                        drawLine(
                            color = Color(0x807F7F7F),
                            start = Offset(stroke / 2f, 0f),
                            end = Offset(stroke / 2f, size.height),
                            strokeWidth = stroke,
                        )
                    }
                    .padding(start = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                block.blocks.forEach { child -> MdBlockView(child, style, color, styles) }
            }
        }

        is MdCode -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(styles.codeBackground)
                    .horizontalScroll(rememberScrollState())
                    .padding(10.dp),
            ) {
                Text(
                    text = block.text,
                    style = style.copy(fontFamily = FontFamily.Monospace),
                    color = color,
                    softWrap = false,
                )
            }
        }

        MdDivider -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0x557F7F7F)),
            )
        }

        is MdTable -> {
            val borderColor = Color(0x557F7F7F)
            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Column {
                    Row {
                        block.header.forEachIndexed { cellIndex, cell ->
                            val alignment = block.alignments.getOrNull(cellIndex) ?: "left"
                            Box(
                                modifier = Modifier
                                    .width(120.dp)
                                    .border(0.5.dp, borderColor)
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = remember(cell, styles) { buildMarkdownString(cell, styles) },
                                    style = style.copy(fontWeight = FontWeight.Bold),
                                    color = color,
                                    textAlign = alignment.toTextAlign(),
                                )
                            }
                        }
                    }
                    block.rows.forEach { row ->
                        Row {
                            row.forEachIndexed { cellIndex, cell ->
                                val alignment = block.alignments.getOrNull(cellIndex) ?: "left"
                                Box(
                                    modifier = Modifier
                                        .width(120.dp)
                                        .border(0.5.dp, borderColor)
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        text = remember(cell, styles) { buildMarkdownString(cell, styles) },
                                        style = style,
                                        color = color,
                                        textAlign = alignment.toTextAlign(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun String.toTextAlign(): TextAlign = when (this) {
    "center" -> TextAlign.Center
    "right" -> TextAlign.End
    else -> TextAlign.Start
}

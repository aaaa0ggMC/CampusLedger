package com.aaaa0ggmc.campusledger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aaaa0ggmc.campusledger.ui.theme.LT

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val marker: String, val text: String) : MdBlock
    data class TaskItem(val checked: Boolean, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class CodeBlock(val lang: String, val code: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
}

/**
 * 原生 Compose Markdown 渲染器（纯 Native UI，零 WebView）：
 * 支持 H1-H4 标题、无序/有序列表、任务清单、引用、代码块、分割线、GFM 表格，
 * 以及行内粗体、斜体、删除线、行内代码、链接。
 */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    color: Color = LT.c.ink,
    baseSize: Int = 15,
) {
    val c = LT.c
    val screenW = LocalConfiguration.current.screenWidthDp
    val scale = (screenW / 390f).coerceIn(0.94f, 1.14f)
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val sz = when (block.level) {
                        1 -> baseSize + 5
                        2 -> baseSize + 3
                        3 -> baseSize + 1
                        else -> baseSize
                    }
                    BasicText(
                        text = renderInline(block.text, c.vermilion, c.glassSurfaceSoft),
                        style = TextStyle(
                            color = color,
                            fontSize = (sz * scale).sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = ((sz + 6) * scale).sp,
                        ),
                    )
                }

                is MdBlock.Paragraph -> {
                    BasicText(
                        text = renderInline(block.text, c.vermilion, c.glassSurfaceSoft),
                        style = TextStyle(
                            color = color,
                            fontSize = (baseSize * scale).sp,
                            lineHeight = ((baseSize + 7) * scale).sp,
                        ),
                    )
                }

                is MdBlock.Bullet -> {
                    Row(Modifier.fillMaxWidth()) {
                        LText(
                            text = block.marker,
                            size = baseSize,
                            weight = FontWeight.SemiBold,
                            color = c.vermilion,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        BasicText(
                            text = renderInline(block.text, c.vermilion, c.glassSurfaceSoft),
                            style = TextStyle(
                                color = color,
                                fontSize = (baseSize * scale).sp,
                                lineHeight = ((baseSize + 7) * scale).sp,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MdBlock.TaskItem -> {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier
                                .padding(top = 3.dp, end = 8.dp)
                                .size(16.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (block.checked) c.incomeSoft else c.glassSurfaceSoft)
                                .border(
                                    1.dp,
                                    if (block.checked) c.income else c.inkSoft.copy(alpha = 0.4f),
                                    RoundedCornerShape(5.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (block.checked) {
                                VectorIcon(AppIcon.CHECK, tint = c.income, size = 11.dp)
                            }
                        }
                        BasicText(
                            text = renderInline(block.text, c.vermilion, c.glassSurfaceSoft),
                            style = TextStyle(
                                color = if (block.checked) c.inkSoft else color,
                                fontSize = (baseSize * scale).sp,
                                lineHeight = ((baseSize + 7) * scale).sp,
                                textDecoration = if (block.checked) TextDecoration.LineThrough else TextDecoration.None,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MdBlock.Quote -> {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.glassSurfaceSoft)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(18.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(c.vermilion.copy(alpha = 0.7f)),
                        )
                        Spacer(Modifier.width(8.dp))
                        BasicText(
                            text = renderInline(block.text, c.vermilion, c.glassSurfaceSoft),
                            style = TextStyle(
                                color = c.inkSoft,
                                fontSize = ((baseSize - 1) * scale).sp,
                                lineHeight = ((baseSize + 5) * scale).sp,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MdBlock.CodeBlock -> {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (c.dark) Color(0x66060C16) else Color(0x140E1B2B))
                            .padding(12.dp),
                    ) {
                        if (block.lang.isNotBlank()) {
                            LText(block.lang, 11, FontWeight.SemiBold, c.inkSoft, mono = true)
                            Gap(4.dp)
                        }
                        Box(Modifier.consumeHorizontalScroll().horizontalScroll(rememberScrollState())) {
                            BasicText(
                                text = block.code,
                                style = TextStyle(
                                    color = color,
                                    fontSize = (13 * scale).sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = (19 * scale).sp,
                                ),
                            )
                        }
                    }
                }

                is MdBlock.Table -> {
                    MarkdownTable(block = block, textColor = color, scale = scale)
                }

                MdBlock.Divider -> {
                    Rule(Modifier.padding(vertical = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun MarkdownTable(
    block: MdBlock.Table,
    textColor: Color,
    scale: Float,
) {
    val c = LT.c
    val shape = RoundedCornerShape(14.dp)
    val colCount = block.headers.size.coerceAtLeast(1)
    val colWidths = remember(block) {
        (0 until colCount).map { col ->
            val maxChars = maxOf(
                block.headers.getOrNull(col)?.length ?: 0,
                block.rows.maxOfOrNull { it.getOrNull(col)?.length ?: 0 } ?: 0,
            )
            (maxChars * 11 + 26).coerceIn(72, 168).dp
        }
    }
    val headerBg = if (c.dark) Color(0x33FFFFFF) else Color(0x140E1B2B)
    val altBg = if (c.dark) Color(0x14FFFFFF) else Color(0x080E1B2B)

    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, c.glassBorderTop.copy(alpha = 0.55f), shape)
            .consumeHorizontalScroll()
            .horizontalScroll(rememberScrollState()),
    ) {
        Column(Modifier.width(IntrinsicSize.Max)) {
            // 表头
            Row(Modifier.background(headerBg)) {
                block.headers.forEachIndexed { idx, cell ->
                    Box(
                        Modifier
                            .width(colWidths[idx])
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        BasicText(
                            text = renderInline(cell, c.vermilion, c.glassSurfaceSoft),
                            style = TextStyle(
                                color = textColor,
                                fontSize = (13 * scale).sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = (18 * scale).sp,
                            ),
                        )
                    }
                }
            }
            // 数据行
            block.rows.forEachIndexed { rowIdx, row ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(0.75.dp)
                        .background(c.glassBorderBottom.copy(alpha = 0.5f)),
                )
                Row(Modifier.background(if (rowIdx % 2 == 1) altBg else Color.Transparent)) {
                    for (col in 0 until colCount) {
                        val cell = row.getOrNull(col).orEmpty()
                        Box(
                            Modifier
                                .width(colWidths[col])
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            BasicText(
                                text = renderInline(cell, c.vermilion, c.glassSurfaceSoft),
                                style = TextStyle(
                                    color = textColor,
                                    fontSize = (13 * scale).sp,
                                    lineHeight = (18 * scale).sp,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun isTableSeparator(line: String): Boolean {
    val t = line.trim().trim('|').trim()
    if (t.isEmpty() || !t.contains('-')) return false
    return t.split('|').all { seg ->
        val s = seg.trim()
        s.isNotEmpty() && s.all { it == '-' || it == ':' }
    }
}

private fun splitTableRow(line: String): List<String> {
    val trimmed = line.trim().removePrefix("|").removeSuffix("|")
    return trimmed.split('|').map { it.trim() }
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").split("\n")
    val out = mutableListOf<MdBlock>()
    val para = StringBuilder()
    var i = 0

    fun flushPara() {
        val text = para.toString().trim()
        if (text.isNotEmpty()) out += MdBlock.Paragraph(text)
        para.clear()
    }

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        // Fenced code block
        if (trimmed.startsWith("```")) {
            flushPara()
            val lang = trimmed.removePrefix("```").trim()
            val code = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                if (code.isNotEmpty()) code.append('\n')
                code.append(lines[i])
                i++
            }
            out += MdBlock.CodeBlock(lang, code.toString())
            i++
            continue
        }

        if (trimmed.isEmpty()) {
            flushPara()
            i++
            continue
        }

        // GFM Table
        if (trimmed.contains('|') && i + 1 < lines.size && isTableSeparator(lines[i + 1])) {
            flushPara()
            val headers = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size) {
                val r = lines[i].trim()
                if (r.isEmpty() || !r.contains('|')) break
                rows += splitTableRow(r)
                i++
            }
            out += MdBlock.Table(headers, rows)
            continue
        }

        // Horizontal rule
        if (Regex("^([-*_]\\s*){3,}$").matches(trimmed)) {
            flushPara()
            out += MdBlock.Divider
            i++
            continue
        }

        // Heading H1-H4
        val headingMatch = Regex("^(#{1,4})\\s+(.+)$").matchEntire(trimmed)
        if (headingMatch != null) {
            flushPara()
            out += MdBlock.Heading(headingMatch.groupValues[1].length, headingMatch.groupValues[2])
            i++
            continue
        }

        // Task item (- [x] / - [ ])
        val taskMatch = Regex("^[-*]\\s+\\[([ xX])]\\s+(.+)$").matchEntire(trimmed)
        if (taskMatch != null) {
            flushPara()
            out += MdBlock.TaskItem(taskMatch.groupValues[1].equals("x", ignoreCase = true), taskMatch.groupValues[2])
            i++
            continue
        }

        // Bullet list
        val bulletMatch = Regex("^[-*•]\\s+(.+)$").matchEntire(trimmed)
        if (bulletMatch != null) {
            flushPara()
            out += MdBlock.Bullet("•", bulletMatch.groupValues[1])
            i++
            continue
        }

        // Numbered list
        val numMatch = Regex("^(\\d+\\.)\\s+(.+)$").matchEntire(trimmed)
        if (numMatch != null) {
            flushPara()
            out += MdBlock.Bullet(numMatch.groupValues[1], numMatch.groupValues[2])
            i++
            continue
        }

        // Quote
        if (trimmed.startsWith(">")) {
            flushPara()
            out += MdBlock.Quote(trimmed.removePrefix(">").trim())
            i++
            continue
        }

        if (para.isNotEmpty()) para.append('\n')
        para.append(line)
        i++
    }
    flushPara()
    return out
}

private fun renderInline(text: String, accent: Color, codeBg: Color): AnnotatedString = buildAnnotatedString {
    var idx = 0
    while (idx < text.length) {
        // Inline code: `...`
        if (text[idx] == '`') {
            val end = text.indexOf('`', idx + 1)
            if (end > idx + 1) {
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg, color = accent)) {
                    append(" ${text.substring(idx + 1, end)} ")
                }
                idx = end + 1
                continue
            }
        }
        // Bold: **...**
        if (idx + 1 < text.length && text[idx] == '*' && text[idx + 1] == '*') {
            val end = text.indexOf("**", idx + 2)
            if (end > idx + 2) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(text.substring(idx + 2, end))
                }
                idx = end + 2
                continue
            }
        }
        // Strikethrough: ~~...~~
        if (idx + 1 < text.length && text[idx] == '~' && text[idx + 1] == '~') {
            val end = text.indexOf("~~", idx + 2)
            if (end > idx + 2) {
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    append(text.substring(idx + 2, end))
                }
                idx = end + 2
                continue
            }
        }
        // Italic: *...*
        if (text[idx] == '*') {
            val end = text.indexOf('*', idx + 1)
            if (end > idx + 1) {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(text.substring(idx + 1, end))
                }
                idx = end + 1
                continue
            }
        }
        // Markdown link: [label](url)
        if (text[idx] == '[') {
            val closeBracket = text.indexOf(']', idx + 1)
            if (closeBracket > idx + 1 && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                val closeParen = text.indexOf(')', closeBracket + 2)
                if (closeParen > closeBracket + 2) {
                    withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Medium, textDecoration = TextDecoration.Underline)) {
                        append(text.substring(idx + 1, closeBracket))
                    }
                    idx = closeParen + 1
                    continue
                }
            }
        }
        append(text[idx])
        idx++
    }
}

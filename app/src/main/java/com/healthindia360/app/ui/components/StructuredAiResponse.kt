package com.healthindia360.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.healthindia360.app.ui.theme.HealthSpacing
import kotlin.math.max

enum class TableAlignment {
    START,
    CENTER,
    END
}

sealed interface CoachMarkdownBlock {
    data class Heading(val level: Int, val text: String) : CoachMarkdownBlock
    data class Paragraph(val text: String) : CoachMarkdownBlock
    data class BulletItem(val text: String, val indentLevel: Int = 0) : CoachMarkdownBlock
    data class NumberedItem(val number: String, val text: String) : CoachMarkdownBlock
    data class Callout(val text: String) : CoachMarkdownBlock
    data class Table(
        val headers: List<String>,
        val alignments: List<TableAlignment>,
        val rows: List<List<String>>
    ) : CoachMarkdownBlock
    data class CodeBlock(val language: String, val code: String) : CoachMarkdownBlock
    data object Divider : CoachMarkdownBlock
}

/**
 * Pure Kotlin Markdown parser tailored for structured health coaching replies:
 * headings, spaced paragraphs, inline bold/italic/code, bullet/numbered lists,
 * callout quotes (`>`), horizontal rules, code blocks, and Markdown tables (`| ... |`).
 */
object CoachMarkdownParser {

    private val NUMBERED_ITEM_REGEX = Regex("^(\\d+)[.)]\\s+(.+)$")
    private val DIVIDER_REGEX = Regex("^(?:---+|\\*\\*\\*+|___+)$")
    private val TABLE_SEPARATOR_CELL_REGEX = Regex("^:?-{2,}:?$")

    fun parse(rawMarkdown: String): List<CoachMarkdownBlock> {
        if (rawMarkdown.isBlank()) return emptyList()
        val lines = rawMarkdown.replace("\r\n", "\n").lines()
        val blocks = mutableListOf<CoachMarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val raw = lines[i]
            val trimmed = raw.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // Fenced code block
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim()
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines += lines[i]
                    i++
                }
                if (i < lines.size) i++
                blocks += CoachMarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n").trimEnd())
                continue
            }

            // Markdown table block
            if (isTableRowCandidate(trimmed)) {
                val tableLines = mutableListOf<String>()
                while (i < lines.size && isTableRowCandidate(lines[i].trim())) {
                    tableLines += lines[i].trim()
                    i++
                }
                val parsedTable = parseTableBlock(tableLines)
                if (parsedTable != null) {
                    blocks += parsedTable
                    continue
                } else {
                    tableLines.forEach { line ->
                        blocks += CoachMarkdownBlock.Paragraph(line)
                    }
                    continue
                }
            }

            // Divider
            if (DIVIDER_REGEX.matches(trimmed)) {
                blocks += CoachMarkdownBlock.Divider
                i++
                continue
            }

            // Heading
            when {
                trimmed.startsWith("### ") -> {
                    blocks += CoachMarkdownBlock.Heading(3, trimmed.removePrefix("### ").trim())
                    i++
                    continue
                }
                trimmed.startsWith("## ") -> {
                    blocks += CoachMarkdownBlock.Heading(2, trimmed.removePrefix("## ").trim())
                    i++
                    continue
                }
                trimmed.startsWith("# ") -> {
                    blocks += CoachMarkdownBlock.Heading(1, trimmed.removePrefix("# ").trim())
                    i++
                    continue
                }
            }

            // Callout / blockquote (merge consecutive `>` lines)
            if (trimmed.startsWith(">")) {
                val quoteParts = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    val content = lines[i].trim().removePrefix(">").trim()
                    if (content.isNotEmpty()) quoteParts += content
                    i++
                }
                if (quoteParts.isNotEmpty()) {
                    blocks += CoachMarkdownBlock.Callout(quoteParts.joinToString(" "))
                }
                continue
            }

            // Bullet list item (`- `, `* `, `• `)
            val leadingSpaces = raw.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ")) {
                val itemText = trimmed.drop(2).trim()
                val indent = if (leadingSpaces >= 2) 1 else 0
                blocks += CoachMarkdownBlock.BulletItem(itemText, indentLevel = indent)
                i++
                continue
            }

            // Numbered list item (`1. `, `2) `)
            val numMatch = NUMBERED_ITEM_REGEX.matchEntire(trimmed)
            if (numMatch != null) {
                blocks += CoachMarkdownBlock.NumberedItem(
                    number = numMatch.groupValues[1],
                    text = numMatch.groupValues[2].trim()
                )
                i++
                continue
            }

            // Regular paragraph (merge consecutive plain lines until blank or special block)
            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val nextRaw = lines[i]
                val nextTrimmed = nextRaw.trim()
                if (nextTrimmed.isEmpty() ||
                    nextTrimmed.startsWith("#") ||
                    nextTrimmed.startsWith(">") ||
                    nextTrimmed.startsWith("```") ||
                    nextTrimmed.startsWith("- ") ||
                    nextTrimmed.startsWith("* ") ||
                    nextTrimmed.startsWith("• ") ||
                    NUMBERED_ITEM_REGEX.matches(nextTrimmed) ||
                    DIVIDER_REGEX.matches(nextTrimmed) ||
                    isTableRowCandidate(nextTrimmed)
                ) {
                    break
                }
                paraLines += nextTrimmed
                i++
            }
            if (paraLines.isNotEmpty()) {
                blocks += CoachMarkdownBlock.Paragraph(paraLines.joinToString(" "))
            } else {
                i++
            }
        }

        return blocks
    }

    private fun isTableRowCandidate(trimmed: String): Boolean {
        if (!trimmed.startsWith("|")) return false
        val pipeCount = trimmed.count { it == '|' }
        return pipeCount >= 2
    }

    private fun splitTableCells(line: String): List<String> {
        var core = line.trim()
        if (core.startsWith("|")) core = core.substring(1)
        if (core.endsWith("|")) core = core.substring(0, core.length - 1)
        return core.split("|").map { it.trim() }
    }

    private fun isSeparatorRow(cells: List<String>): Boolean =
        cells.isNotEmpty() && cells.all { cell ->
            val cleaned = cell.replace(" ", "")
            cleaned.isNotEmpty() && TABLE_SEPARATOR_CELL_REGEX.matches(cleaned)
        }

    private fun parseAlignments(cells: List<String>): List<TableAlignment> =
        cells.map { raw ->
            val c = raw.replace(" ", "")
            when {
                c.startsWith(":") && c.endsWith(":") -> TableAlignment.CENTER
                c.endsWith(":") -> TableAlignment.END
                else -> TableAlignment.START
            }
        }

    private fun parseTableBlock(tableLines: List<String>): CoachMarkdownBlock.Table? {
        if (tableLines.isEmpty()) return null
        val splitRows = tableLines.map { splitTableCells(it) }
        val rawHeader = splitRows.first()
        if (rawHeader.isEmpty() || rawHeader.all { it.isBlank() }) return null

        var bodyStartIndex = 1
        val alignments: List<TableAlignment> = if (splitRows.size >= 2 && isSeparatorRow(splitRows[1])) {
            bodyStartIndex = 2
            parseAlignments(splitRows[1])
        } else {
            List(rawHeader.size) { TableAlignment.START }
        }

        val colCount = max(rawHeader.size, alignments.size)
        val normalizedHeaders = List(colCount) { idx -> rawHeader.getOrElse(idx) { "" } }
        val normalizedAlignments = List(colCount) { idx -> alignments.getOrElse(idx) { TableAlignment.START } }

        val normalizedRows = mutableListOf<List<String>>()
        for (idx in bodyStartIndex until splitRows.size) {
            val row = splitRows[idx]
            if (isSeparatorRow(row)) continue
            normalizedRows += List(colCount) { colIdx -> row.getOrElse(colIdx) { "" } }
        }

        // If no separator row AND only 1 row exists, avoid mis-parsing casual pipe prose unless it has >= 2 rows
        if (bodyStartIndex == 1 && normalizedRows.isEmpty()) return null

        return CoachMarkdownBlock.Table(
            headers = normalizedHeaders,
            alignments = normalizedAlignments,
            rows = normalizedRows
        )
    }
}

fun buildCoachInlineAnnotatedString(
    text: String,
    codeBgColor: Color,
    codeTextColor: Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    val len = text.length
    while (i < len) {
        when {
            text.startsWith("**", startIndex = i) -> {
                val close = text.indexOf("**", startIndex = i + 2)
                if (close != -1) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(text.substring(i + 2, close))
                    pop()
                    i = close + 2
                } else {
                    append("**")
                    i += 2
                }
            }
            text.startsWith("__", startIndex = i) -> {
                val close = text.indexOf("__", startIndex = i + 2)
                if (close != -1) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(text.substring(i + 2, close))
                    pop()
                    i = close + 2
                } else {
                    append("__")
                    i += 2
                }
            }
            text[i] == '`' -> {
                val close = text.indexOf('`', startIndex = i + 1)
                if (close != -1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                            background = codeBgColor,
                            color = codeTextColor
                        )
                    )
                    append(" ${text.substring(i + 1, close)} ")
                    pop()
                    i = close + 1
                } else {
                    append('`')
                    i++
                }
            }
            text[i] == '*' && (i + 1 < len && text[i + 1] != ' ') -> {
                val close = text.indexOf('*', startIndex = i + 1)
                if (close != -1 && close > i + 1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(text.substring(i + 1, close))
                    pop()
                    i = close + 1
                } else {
                    append('*')
                    i++
                }
            }
            else -> {
                append(text[i])
                i++
            }
        }
    }
}

/**
 * Clean, spacious Material 3 renderer for structured Gemini AI Coach messages,
 * supporting rich typography, bullet/numbered lists, callouts, and styled data tables.
 */
@Composable
fun StructuredAiResponse(
    markdown: String,
    isUser: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val blocks = remember(markdown) { CoachMarkdownParser.parse(markdown) }
    val textColor = if (isUser) colors.onPrimaryContainer else colors.onSurface
    val mutedColor = if (isUser) colors.onPrimaryContainer.copy(alpha = 0.78f) else colors.onSurfaceVariant
    val codeBg = if (isUser) colors.primary.copy(alpha = 0.16f) else colors.surfaceContainerHighest
    val codeFg = if (isUser) colors.onPrimaryContainer else colors.primary

    if (blocks.isEmpty()) {
        Text(
            text = markdown,
            style = MaterialTheme.typography.bodyMedium,
            lineHeight = 22.sp,
            color = textColor,
            modifier = modifier
        )
        return
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        blocks.forEachIndexed { index, block ->
            val prevBlock = blocks.getOrNull(index - 1)
            val needsExtraTopBreathing = index > 0 && when (block) {
                is CoachMarkdownBlock.Heading -> true
                is CoachMarkdownBlock.Table -> true
                is CoachMarkdownBlock.Callout -> true
                is CoachMarkdownBlock.Paragraph -> prevBlock !is CoachMarkdownBlock.Heading
                else -> false
            }
            if (needsExtraTopBreathing) {
                Spacer(modifier = Modifier.height(4.dp))
            }

            when (block) {
                is CoachMarkdownBlock.Heading -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = buildCoachInlineAnnotatedString(block.text, codeBg, codeFg),
                            style = when (block.level) {
                                1 -> MaterialTheme.typography.titleMedium
                                2 -> MaterialTheme.typography.titleSmall
                                else -> MaterialTheme.typography.labelLarge
                            },
                            fontWeight = FontWeight.Bold,
                            color = if (isUser) colors.onPrimaryContainer else colors.primary
                        )
                        if (block.level <= 2 && !isUser) {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = colors.outlineVariant.copy(alpha = 0.55f)
                            )
                        }
                    }
                }

                is CoachMarkdownBlock.Paragraph -> {
                    Text(
                        text = buildCoachInlineAnnotatedString(block.text, codeBg, codeFg),
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 22.sp,
                        color = textColor
                    )
                }

                is CoachMarkdownBlock.BulletItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = if (block.indentLevel > 0) 16.dp else 4.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .size(if (block.indentLevel > 0) 5.dp else 6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isUser) colors.onPrimaryContainer
                                    else if (block.indentLevel > 0) colors.secondary
                                    else colors.primary
                                )
                        )
                        Text(
                            text = buildCoachInlineAnnotatedString(block.text, codeBg, codeFg),
                            style = MaterialTheme.typography.bodyMedium,
                            lineHeight = 22.sp,
                            color = textColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is CoachMarkdownBlock.NumberedItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 2.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isUser) colors.primary.copy(alpha = 0.18f) else colors.primaryContainer,
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            Text(
                                text = block.number,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isUser) colors.onPrimaryContainer else colors.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = buildCoachInlineAnnotatedString(block.text, codeBg, codeFg),
                            style = MaterialTheme.typography.bodyMedium,
                            lineHeight = 22.sp,
                            color = textColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is CoachMarkdownBlock.Callout -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isUser) colors.primary.copy(alpha = 0.12f)
                                else colors.tertiaryContainer.copy(alpha = 0.36f)
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .fillMaxHeight()
                                .background(if (isUser) colors.onPrimaryContainer else colors.tertiary)
                        )
                        Text(
                            text = buildCoachInlineAnnotatedString(block.text, codeBg, codeFg),
                            style = MaterialTheme.typography.bodyMedium,
                            lineHeight = 21.sp,
                            color = textColor,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = HealthSpacing.Md, vertical = 10.dp)
                        )
                    }
                }

                is CoachMarkdownBlock.Table -> {
                    StructuredMarkdownTable(
                        table = block,
                        isUser = isUser,
                        codeBg = codeBg,
                        codeFg = codeFg
                    )
                }

                is CoachMarkdownBlock.CodeBlock -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = block.code,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = colors.onSurface,
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(HealthSpacing.Md)
                        )
                    }
                }

                CoachMarkdownBlock.Divider -> {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        thickness = 1.dp,
                        color = mutedColor.copy(alpha = 0.25f)
                    )
                }
            }
        }
    }
}

@Composable
private fun StructuredMarkdownTable(
    table: CoachMarkdownBlock.Table,
    isUser: Boolean,
    codeBg: Color,
    codeFg: Color
) {
    val colors = MaterialTheme.colorScheme
    val colCount = table.headers.size.coerceAtLeast(1)
    val useBalancedFullWidth = colCount <= 2
    val borderColor = colors.outlineVariant.copy(alpha = 0.72f)
    val headerBg = if (isUser) {
        colors.primary.copy(alpha = 0.16f)
    } else {
        colors.secondaryContainer.copy(alpha = 0.65f)
    }
    val containerBg = if (isUser) {
        colors.primaryContainer
    } else {
        colors.surfaceContainerLowest
    }
    val stripeBg = if (isUser) {
        colors.primary.copy(alpha = 0.05f)
    } else {
        colors.surfaceContainerLow.copy(alpha = 0.75f)
    }

    val colWidths = remember(table) {
        List(colCount) { colIdx ->
            val maxChars = maxOf(
                table.headers.getOrNull(colIdx)?.length ?: 0,
                table.rows.maxOfOrNull { it.getOrNull(colIdx)?.length ?: 0 } ?: 0
            )
            when {
                maxChars <= 10 -> 96.dp
                maxChars <= 22 -> 132.dp
                else -> 172.dp
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(containerBg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .testTag("coach_markdown_table")
    ) {
        val tableBody: @Composable () -> Unit = {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(headerBg)
                        .padding(vertical = 10.dp, horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    table.headers.forEachIndexed { colIdx, headerText ->
                        val cellModifier = if (useBalancedFullWidth) {
                            Modifier.weight(1f)
                        } else {
                            Modifier.width(colWidths[colIdx])
                        }
                        Text(
                            text = buildCoachInlineAnnotatedString(headerText, codeBg, codeFg),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isUser) colors.onPrimaryContainer else colors.onSecondaryContainer,
                            textAlign = table.alignments.getOrElse(colIdx) { TableAlignment.START }.toTextAlign(),
                            modifier = cellModifier.padding(horizontal = 6.dp)
                        )
                    }
                }

                // Body rows
                table.rows.forEachIndexed { rowIdx, row ->
                    HorizontalDivider(thickness = 0.75.dp, color = borderColor)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (rowIdx % 2 == 1) stripeBg else Color.Transparent)
                            .padding(vertical = 10.dp, horizontal = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        row.forEachIndexed { colIdx, cellText ->
                            val cellModifier = if (useBalancedFullWidth) {
                                Modifier.weight(1f)
                            } else {
                                Modifier.width(colWidths[colIdx])
                            }
                            Text(
                                text = buildCoachInlineAnnotatedString(cellText, codeBg, codeFg),
                                style = MaterialTheme.typography.bodySmall,
                                lineHeight = 18.sp,
                                fontWeight = if (colIdx == 0) FontWeight.Medium else FontWeight.Normal,
                                color = if (isUser) colors.onPrimaryContainer else colors.onSurface,
                                textAlign = table.alignments.getOrElse(colIdx) { TableAlignment.START }.toTextAlign(),
                                modifier = cellModifier.padding(horizontal = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        if (useBalancedFullWidth) {
            tableBody()
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                Box(modifier = Modifier.widthIn(min = 320.dp)) {
                    tableBody()
                }
            }
            if (colCount >= 3) {
                HorizontalDivider(thickness = 0.5.dp, color = borderColor.copy(alpha = 0.5f))
                Text(
                    text = "Swipe table horizontally to view all columns",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

private fun TableAlignment.toTextAlign(): TextAlign = when (this) {
    TableAlignment.START -> TextAlign.Start
    TableAlignment.CENTER -> TextAlign.Center
    TableAlignment.END -> TextAlign.End
}

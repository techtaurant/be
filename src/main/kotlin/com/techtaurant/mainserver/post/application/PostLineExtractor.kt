package com.techtaurant.mainserver.post.application

import org.springframework.stereotype.Component
import java.security.MessageDigest
import java.util.HexFormat

@Component
class PostLineExtractor {
    fun extract(content: String): List<PostLine> = extract(content.lines())

    internal fun extract(lines: List<String>): List<PostLine> {
        val postLines = mutableListOf<PostLine>()
        val countByHash = mutableMapOf<String, Int>()
        var openFence: CodeFence? = null
        val openItems = OpenListItems()

        for ((index, line) in lines.withIndex()) {
            val fence = openFence
            val code = fence?.findCodeIn(line)
            val hasId =
                when {
                    code == null -> {
                        openFence = openItems.findFenceOpenedBy(line)
                        openFence == null && isCommentableText(line)
                    }
                    fence.isClosedBy(line, code) -> {
                        openFence = null
                        false
                    }
                    else -> code.isNotBlank() && !fence.isMermaid
                }
            if (!hasId) continue

            val lineContent = line.trimEnd()
            val hash = hashLine(lineContent)
            val sequence = countByHash.merge(hash, 1, Int::plus)
            postLines += PostLine(id = "$hash-$sequence", lineNumber = index + 1, content = lineContent, isCode = code != null)
        }

        return postLines
    }

    private fun isCommentableText(line: String): Boolean {
        val text = line.trimStart { it == QUOTE_MARK || it.isWhitespace() }
        val isHeading = HEADING_START.matchesAt(text, 0)
        val isTableRow = text.startsWith('|')

        return text.isNotEmpty() && !isHeading && !isTableRow && !IMAGES_ONLY.matches(text)
    }

    private fun hashLine(lineContent: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(lineContent.toByteArray())

        return HexFormat.of().formatHex(digest, 0, HASH_BYTE_COUNT)
    }

    /** 인용 표시, 목록 표시, 글 가운데 하나가 놓인 자리다. indent는 가장 가까운 인용 안에서 센 칸 수다. */
    private class LineBlock(val quoteDepth: Int, val indent: Int, val listMarkerWidth: Int = 0) {
        val isListMarker = listMarkerWidth > 0

        fun isCodeIn(item: LineBlock?): Boolean = indent - baseIndentIn(item) > MAX_BLOCK_INDENT

        fun baseIndentIn(item: LineBlock?): Int = item?.takeIf { it.quoteDepth == quoteDepth }?.indent ?: 0

        /** 목록 표시 뒤가 다섯 칸 이상 비면 한 칸만 표시에 속하고 나머지는 들여 쓴 코드다. */
        fun startItemBefore(next: LineBlock): LineBlock {
            val firstIndent = indent + listMarkerWidth + 1

            return LineBlock(quoteDepth, if (next.indent - firstIndent > MAX_BLOCK_INDENT) firstIndent else next.indent)
        }
    }

    /** 앞줄까지 열려 있는 목록 항목과, 다음 줄이 거기에 이어지는지를 정하는 앞줄의 모양을 기억한다. */
    private class OpenListItems {
        private var items = emptyList<LineBlock>()
        private var isAfterParagraph = false
        private var isAfterEmptyItem = false

        /** 울타리 밖의 줄을 차례로 받아, 끝난 항목을 빼고 시작한 항목을 더한 뒤 그 줄이 여는 울타리를 찾는다. */
        fun findFenceOpenedBy(line: String): CodeFence? {
            val container = CONTAINER_START.matchAt(line, 0)?.value.orEmpty()
            val isBlank = container.length == line.length
            val isParagraphText = !isBlank && !PARAGRAPH_BREAK.matchesAt(line, container.length)
            val blocks = readBlocks(container, isBlank)
            val firstMarker = blocks.indexOfFirst { it.isListMarker }
            if (isAfterEmptyItem && isBlank && firstMarker == -1) items = items.dropLast(1)

            val endedItem = findItemEndedBy(if (firstMarker == -1) blocks else blocks.take(firstMarker + 1))
            val canContinueParagraph = isAfterParagraph && isParagraphText && firstMarker == -1
            if (canContinueParagraph && endedItem != null && endedItem.quoteDepth >= blocks.last().quoteDepth) return null

            // 글이 없는 목록 표시는 앞 문단을 끊지 못한다.
            val isEmptyMarker = isBlank && firstMarker == blocks.size - 2
            val canStartItem = firstMarker != -1 && !(isEmptyMarker && isAfterParagraph && endedItem == null)
            val openItems = items.takeWhile { it !== endedItem }.toMutableList()
            val newBlocks = if (canStartItem) blocks.drop(firstMarker) else blocks.takeLast(1)
            val continuedCount = openItems.size
            val isIndentedCode = openItems.startItemsIn(newBlocks)
            val hasNewItem = openItems.size > continuedCount
            isAfterParagraph = isParagraphText && (!isIndentedCode || isAfterParagraph && !hasNewItem)
            isAfterEmptyItem = isBlank && hasNewItem
            items = openItems.take(MAX_OPEN_ITEMS)

            return if (isIndentedCode) null else CodeFence.findOpenedBy(line, container.length, blocks.last(), openItems.lastOrNull())
        }

        private fun findItemEndedBy(blocks: List<LineBlock>): LineBlock? =
            items.firstOrNull { item -> item.indent > (blocks.getOrNull(item.quoteDepth)?.indent ?: -1) }

        /** 목록 표시마다 항목을 더한다. 들여 쓴 코드를 만나면 그 뒤는 읽지 않고 true를 돌려준다. */
        private fun MutableList<LineBlock>.startItemsIn(blocks: List<LineBlock>): Boolean {
            for ((index, block) in blocks.withIndex()) {
                if (block.isCodeIn(lastOrNull())) return true
                if (block.isListMarker) add(block.startItemBefore(blocks[index + 1]))
            }

            return false
        }
    }

    private class CodeFence(
        private val marker: String,
        private val baseIndent: Int,
        private val quoteDepth: Int,
        val isMermaid: Boolean,
    ) {
        /** 인용이 끝나 이 울타리의 코드가 아닌 줄이면 null이다. */
        fun findCodeIn(line: String): String? {
            var codeStart = 0
            repeat(quoteDepth) {
                while (codeStart < line.length && line[codeStart].isWhitespace()) codeStart++
                if (line.getOrNull(codeStart) != QUOTE_MARK) return null
                codeStart++
            }

            return line.substring(codeStart)
        }

        fun isClosedBy(
            line: String,
            code: String,
        ): Boolean {
            val closingMarker = code.trim()
            val isClosingMarker = closingMarker.length >= marker.length && closingMarker.all { it == marker.first() }

            return isClosingMarker && readBlocks(line.substringBefore(marker.first())).last().indent - baseIndent <= MAX_BLOCK_INDENT
        }

        companion object {
            fun findOpenedBy(
                line: String,
                textStart: Int,
                text: LineBlock,
                item: LineBlock?,
            ): CodeFence? {
                val marker = FENCE_START.matchAt(line, textStart)?.value ?: return null
                val language = line.substring(textStart + marker.length).trim()

                return CodeFence(
                    marker = marker,
                    baseIndent = text.baseIndentIn(item),
                    quoteDepth = text.quoteDepth,
                    isMermaid = language.takeWhile { !it.isWhitespace() } == "mermaid",
                )
            }
        }
    }

    companion object {
        private const val QUOTE_MARK = '>'
        private const val HASH_BYTE_COUNT = 4
        private const val MAX_BLOCK_INDENT = 3
        private const val TAB_WIDTH = 4

        // 화면의 markdown-it은 목록과 인용을 합쳐 100겹까지만 읽는다.
        private const val MAX_OPEN_ITEMS = 100
        private const val THEMATIC_BREAK = "([-*_])(?:\\s*+\\1){2,}+\\s*+$"
        private const val FENCE = "(?:`{3,}+(?=[^`]*+$)|~{3,}+)"

        private val HEADING_START = Regex("#{1,6}\\s")

        // 본문은 길이 제한이 없어, 되돌아가며 다시 찾거나 스택을 쌓지 않도록 반복을 소유 수량자(*+, ++)로 쓴다.
        private val CONTAINER_START =
            Regex("(?:\\s*+>)*+(?:(?!\\s*+$THEMATIC_BREAK)(?:\\s*+(?:>|(?:[-+*]|\\d{1,9}[.)])(?=\\s|$)))*+)?+\\s*+")
        private val CONTAINER_MARKER = Regex(">|[-+*]|\\d{1,9}[.)]")
        private val FENCE_START = Regex(FENCE)
        private val PARAGRAPH_BREAK = Regex("$THEMATIC_BREAK|#{1,6}(?:\\s|$)|$FENCE")
        private val IMAGES_ONLY = Regex("(?:!\\[[^]]*+]\\([^)]*+\\)\\s*+)++")

        /** 줄 앞의 인용 표시와 목록 표시, 그 뒤의 글을 차례로 읽는다. 글이 없는 줄은 어느 항목도 끝내지 않도록 끝없이 들여 쓴 것으로 본다. */
        private fun readBlocks(
            container: String,
            isBlank: Boolean = false,
        ): List<LineBlock> {
            val columns = expandTabs(container)
            val blocks = mutableListOf<LineBlock>()
            var quoteDepth = 0
            var quoteEnd = 0
            for (marker in CONTAINER_MARKER.findAll(columns)) {
                val isQuote = marker.value.first() == QUOTE_MARK
                blocks += LineBlock(quoteDepth, marker.range.first - quoteEnd, listMarkerWidth = if (isQuote) 0 else marker.value.length)
                if (isQuote) {
                    quoteDepth++
                    // CommonMark는 인용 표시 바로 뒤의 한 칸을 들여쓰기가 아니라 인용 표시로 센다.
                    quoteEnd = marker.range.last + if (columns.getOrNull(marker.range.last + 1)?.isWhitespace() == true) 2 else 1
                }
            }

            return blocks + LineBlock(quoteDepth, if (isBlank) Int.MAX_VALUE else columns.length - quoteEnd)
        }

        private fun expandTabs(text: String): String =
            buildString {
                for (character in text) {
                    if (character == '\t') append(" ".repeat(TAB_WIDTH - length % TAB_WIDTH)) else append(character)
                }
            }
    }
}

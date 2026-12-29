package com.techtaurant.mainserver.post.application

import org.springframework.stereotype.Component
import java.security.MessageDigest
import java.util.HexFormat

@Component
class PostLineExtractor {
    fun extract(content: String): List<PostLine> {
        val postLines = mutableListOf<PostLine>()
        val countByHash = mutableMapOf<String, Int>()
        var openFence: CodeFence? = null
        val openItems = mutableListOf<LineBlock>()
        var isAfterBlankLine = false

        for ((index, line) in content.lines().withIndex()) {
            val container = CONTAINER_START.matchAt(line, 0)?.value.orEmpty()
            val fence = openFence
            val code = fence?.findCodeIn(line)
            val hasId =
                when {
                    code == null -> {
                        openFence = trackOpenItemsAndFindFence(line, container, openItems, isAfterBlankLine)
                        openFence == null && isCommentableText(line)
                    }
                    fence.isClosedBy(code, readBlocks(container).last().indent) -> {
                        openFence = null
                        false
                    }
                    else -> code.isNotBlank() && !fence.isMermaid
                }
            isAfterBlankLine = container.length == line.length
            if (!hasId) continue

            val lineContent = line.trimEnd()
            val hash = hashLine(lineContent)
            val sequence = countByHash.merge(hash, 1, Int::plus)
            postLines += PostLine(id = "$hash-$sequence", lineNumber = index + 1, content = lineContent, isCode = code != null)
        }

        return postLines
    }

    /** 이 줄에서 끝난 목록 항목을 openItems에서 빼고 새로 시작한 항목을 더하며, 이 줄이 여는 울타리를 돌려준다. */
    private fun trackOpenItemsAndFindFence(
        line: String,
        container: String,
        openItems: MutableList<LineBlock>,
        isAfterBlankLine: Boolean,
    ): CodeFence? {
        val blocks = readBlocks(container)
        val text = blocks.last()
        val newMarker = blocks.firstOrNull { it.isListMarker }
        val blocksOfOpenItems = if (newMarker == null) blocks else blocks.takeWhile { !it.isListMarker } + newMarker
        val firstEndedItem = openItems.indexOfFirst { item -> (blocksOfOpenItems.getOrNull(item.quoteDepth)?.indent ?: -1) < item.indent }
        val continuedCount = if (firstEndedItem == -1) openItems.size else firstEndedItem
        val continuedItem = openItems.getOrNull(continuedCount - 1)
        val isMarkerInCode = newMarker != null && newMarker.indent - newMarker.baseIndentIn(continuedItem) > MAX_BLOCK_INDENT
        if (isMarkerInCode) return null

        val newItems = blocks.zipWithNext().filter { (marker, _) -> marker.isListMarker }.map { (_, itemContent) -> itemContent }
        val fence = CodeFence.findOpenedBy(line, text, text.baseIndentIn(newItems.lastOrNull() ?: continuedItem))
        val isTextAfterBlankLine = isAfterBlankLine && container.length < line.length
        // 빈 줄 없이 이어진 글은 덜 들여 써도 같은 항목의 글이다.
        if (newItems.isNotEmpty() || fence != null || isTextAfterBlankLine) {
            openItems.subList(continuedCount, openItems.size).clear()
            openItems += newItems
        }
        return fence
    }

    /** 줄 앞의 인용 표시, 목록 표시와 그 뒤의 글이 각각 몇 겹의 인용 안에서 몇 칸 들여 쓰였는지 차례로 읽는다. */
    private fun readBlocks(container: String): List<LineBlock> {
        val blocks = mutableListOf<LineBlock>()
        var quoteDepth = 0
        var quoteEnd = 0
        var column = 0
        for ((index, character) in container.withIndex()) {
            val isMarkerStart = index == 0 || container[index - 1] == QUOTE_MARK || container[index - 1].isWhitespace()
            if (!character.isWhitespace() && isMarkerStart) {
                blocks += LineBlock(quoteDepth, column - quoteEnd, isListMarker = character != QUOTE_MARK)
            }
            column += if (character == '\t') TAB_WIDTH - column % TAB_WIDTH else 1
            if (character == QUOTE_MARK) {
                quoteDepth++
                // CommonMark는 인용 표시 바로 뒤의 한 칸을 들여쓰기가 아니라 인용 표시로 센다.
                quoteEnd = if (container.getOrNull(index + 1)?.isWhitespace() == true) column + 1 else column
            }
        }

        return blocks + LineBlock(quoteDepth, column - quoteEnd, isListMarker = false)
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

    private class LineBlock(val quoteDepth: Int, val indent: Int, val isListMarker: Boolean) {
        fun baseIndentIn(item: LineBlock?): Int = item?.takeIf { it.quoteDepth == quoteDepth }?.indent ?: 0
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
            code: String,
            indent: Int,
        ): Boolean {
            val closingMarker = code.trim()
            val isClosingMarker = closingMarker.length >= marker.length && closingMarker.all { it == marker.first() }

            return isClosingMarker && indent - baseIndent <= MAX_BLOCK_INDENT
        }

        companion object {
            fun findOpenedBy(
                line: String,
                text: LineBlock,
                baseIndent: Int,
            ): CodeFence? {
                val opening = FENCE_START.matchAt(line, 0) ?: return null
                val marker = opening.groupValues[1]
                val language = line.substring(opening.range.last + 1).trim()
                if (marker.startsWith('`') && '`' in language) return null
                if (text.indent - baseIndent > MAX_BLOCK_INDENT) return null

                return CodeFence(
                    marker = marker,
                    baseIndent = baseIndent,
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
        private const val CONTAINER = "(?:\\s*+(?:>|[-+*]\\s|\\d{1,9}[.)]\\s))*+\\s*+"

        private val HEADING_START = Regex("#{1,6}\\s")

        // 본문은 길이 제한이 없어, 되돌아가며 다시 찾거나 스택을 쌓지 않도록 반복을 소유 수량자(*+, ++)로 쓴다.
        private val CONTAINER_START = Regex(CONTAINER)
        private val FENCE_START = Regex("$CONTAINER(`{3,}|~{3,})")
        private val IMAGES_ONLY = Regex("(?:!\\[[^]]*+]\\([^)]*+\\)\\s*+)++")
    }
}

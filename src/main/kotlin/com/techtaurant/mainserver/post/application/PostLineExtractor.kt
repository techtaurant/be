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
        var listContentIndent = 0
        var listQuoteDepth = 0
        var isAfterBlankLine = false

        for ((index, line) in content.lines().withIndex()) {
            val container = CONTAINER_START.matchAt(line, 0)?.value.orEmpty()
            val fence = openFence
            val code = fence?.findCodeIn(line)
            val hasId =
                when {
                    code == null -> {
                        val indent = CodeFence.countIndent(container)
                        val quoteDepth = container.count { it == QUOTE_MARK }
                        if (hasListMarker(container)) {
                            listContentIndent = indent
                            listQuoteDepth = quoteDepth
                        } else if (isAfterBlankLine && container.length < line.length) {
                            val textIndent =
                                when {
                                    quoteDepth == listQuoteDepth -> indent
                                    line.first().isWhitespace() -> listContentIndent
                                    else -> 0
                                }
                            listContentIndent = if (textIndent < MIN_LIST_CONTENT_INDENT) 0 else minOf(listContentIndent, textIndent)
                        }
                        openFence = CodeFence.findOpenedBy(line, if (quoteDepth == listQuoteDepth) listContentIndent else 0)
                        openFence == null && isCommentableText(line)
                    }
                    fence.isClosedBy(line, code) -> {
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

            return isClosingMarker && countIndent(line.substringBefore(marker.first())) - baseIndent <= MAX_FENCE_INDENT
        }

        companion object {
            fun findOpenedBy(
                line: String,
                listContentIndent: Int,
            ): CodeFence? {
                val opening = FENCE_START.matchAt(line, 0) ?: return null
                val (container, marker) = opening.destructured
                val language = line.substring(opening.range.last + 1).trim()
                val indent = countIndent(container)
                if (marker.startsWith('`') && '`' in language) return null
                if (indent - listContentIndent > MAX_FENCE_INDENT) return null

                return CodeFence(
                    marker = marker,
                    baseIndent = minOf(indent, listContentIndent),
                    quoteDepth = container.count { it == QUOTE_MARK },
                    isMermaid = language.takeWhile { !it.isWhitespace() } == "mermaid",
                )
            }

            /** CommonMark는 인용 표시 바로 뒤의 한 칸을 들여쓰기가 아니라 인용 표시로 센다. */
            fun countIndent(container: String): Int {
                val quoteEnd = container.lastIndexOf(QUOTE_MARK) + 1
                val hasSpaceAfterQuote = quoteEnd > 0 && container.getOrNull(quoteEnd)?.isWhitespace() == true
                val quoteWidth = countColumns(container.take(quoteEnd)) + if (hasSpaceAfterQuote) 1 else 0

                return countColumns(container) - quoteWidth
            }

            private fun countColumns(text: String): Int =
                text.fold(0) { column, character ->
                    if (character == '\t') column + TAB_WIDTH - column % TAB_WIDTH else column + 1
                }
        }
    }

    companion object {
        private const val QUOTE_MARK = '>'
        private const val HASH_BYTE_COUNT = 4
        private const val MAX_FENCE_INDENT = 3
        private const val MIN_LIST_CONTENT_INDENT = 2
        private const val TAB_WIDTH = 4
        private const val CONTAINER = "(?:\\s*+(?:>|[-+*]\\s|\\d{1,9}[.)]\\s))*+\\s*+"

        private val HEADING_START = Regex("#{1,6}\\s")

        // 본문은 길이 제한이 없어, 되돌아가며 다시 찾거나 스택을 쌓지 않도록 반복을 소유 수량자(*+, ++)로 쓴다.
        private val CONTAINER_START = Regex(CONTAINER)
        private val FENCE_START = Regex("($CONTAINER)(`{3,}|~{3,})")
        private val IMAGES_ONLY = Regex("(?:!\\[[^]]*+]\\([^)]*+\\)\\s*+)++")

        private fun hasListMarker(container: String): Boolean = container.any { it != QUOTE_MARK && !it.isWhitespace() }
    }
}

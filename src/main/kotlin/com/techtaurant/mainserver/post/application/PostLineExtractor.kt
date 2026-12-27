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

        for ((index, line) in content.lines().withIndex()) {
            val fence = openFence
            val code = fence?.findCodeIn(line)
            val hasId =
                when {
                    code == null -> {
                        openFence = CodeFence.findOpenedBy(line)
                        openFence == null && isCommentableText(line)
                    }
                    fence.isClosedBy(code) -> {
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

    private class CodeFence(
        private val marker: String,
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

        fun isClosedBy(code: String): Boolean {
            val closingMarker = code.trim()

            return closingMarker.length >= marker.length && closingMarker.all { it == marker.first() }
        }

        companion object {
            fun findOpenedBy(line: String): CodeFence? {
                val opening = FENCE_START.matchAt(line, 0) ?: return null
                val (container, marker) = opening.destructured
                val language = line.substring(opening.range.last + 1).trim()
                if (marker.startsWith('`') && '`' in language) return null

                return CodeFence(
                    marker = marker,
                    quoteDepth = container.count { it == QUOTE_MARK },
                    isMermaid = language.takeWhile { !it.isWhitespace() } == "mermaid",
                )
            }
        }
    }

    companion object {
        private const val QUOTE_MARK = '>'
        private const val HASH_BYTE_COUNT = 4

        private val HEADING_START = Regex("#{1,6}\\s")

        // 본문은 길이 제한이 없어, 되돌아가며 다시 찾거나 스택을 쌓지 않도록 반복을 소유 수량자(*+, ++)로 쓴다.
        private val FENCE_START = Regex("((?:\\s*+(?:>|[-+*]\\s|\\d{1,9}[.)]\\s))*+\\s*+)(`{3,}|~{3,})")
        private val IMAGES_ONLY = Regex("(?:!\\[[^]]*+]\\([^)]*+\\)\\s*+)++")
    }
}

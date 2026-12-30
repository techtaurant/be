package com.techtaurant.mainserver.search.application

import com.techtaurant.mainserver.search.dto.SearchExcerptResponse
import com.techtaurant.mainserver.search.dto.SearchKeyword
import org.springframework.stereotype.Component

@Component
class SearchExcerptExtractor {
    fun extract(
        content: String,
        keyword: SearchKeyword,
        title: String = "",
        subtitle: String? = null,
    ): SearchExcerptResponse? {
        if (subtitle != null) {
            extractAroundMatch(subtitle, keyword)?.let { return it }
            if (title.contains(keyword.value, ignoreCase = true)) return cut(subtitle, 0, subtitle.length)
        }

        val plainText = toPlainText(content)
        extractAroundMatch(plainText, keyword)?.let { return it }
        if (subtitle != null) return cut(subtitle, 0, subtitle.length)
        if (plainText.isEmpty()) return null

        val end = findEndAfter(plainText, start = 0, characterCount = LEADING_CHARACTER_COUNT)
        return cut(plainText, start = 0, end = end)
    }

    fun extractAroundMatch(
        plainText: String,
        keyword: SearchKeyword,
    ): SearchExcerptResponse? {
        if (keyword.value.isEmpty()) return null
        val matchStart = plainText.indexOf(keyword.value, ignoreCase = true)
        if (matchStart < 0) return null

        val isCutBeforeMatch = plainText.codePointCount(0, matchStart) > CHARACTER_COUNT_BEFORE_MATCH
        val start = if (isCutBeforeMatch) plainText.offsetByCodePoints(matchStart, -CHARACTER_COUNT_BEFORE_MATCH) else 0
        val end = findEndAfter(plainText, start = matchStart + keyword.value.length, characterCount = CHARACTER_COUNT_AFTER_MATCH)

        return cut(plainText, start, end)
    }

    private fun findEndAfter(
        plainText: String,
        start: Int,
        characterCount: Int,
    ): Int {
        val isLonger = plainText.codePointCount(start, plainText.length) > characterCount
        return if (isLonger) plainText.offsetByCodePoints(start, characterCount) else plainText.length
    }

    private fun cut(
        plainText: String,
        start: Int,
        end: Int,
    ): SearchExcerptResponse =
        SearchExcerptResponse(
            text = plainText.substring(start, end),
            isCutAtStart = start > 0,
            isCutAtEnd = end < plainText.length,
        )

    private fun toPlainText(markdown: String): String {
        val plainLines =
            markdown.split('\n')
                .map { line -> line.replace(SPACES, " ").trimStart() }
                .filterNot { line -> isCodeFence(line) || TABLE_DIVIDER_START.matchesAt(line, 0) }
                .map { line -> removeMarks(line) }

        return plainLines.joinToString(" ").replace(SPACES, " ").trim()
    }

    private fun isCodeFence(line: String): Boolean = line.startsWith("```") || line.startsWith("~~~")

    private fun removeMarks(line: String): String {
        val textStart = BLOCK_MARK.matchAt(line, 0)?.value?.length ?: 0
        return replaceLinksWithLabels(line.substring(textStart))
            .replace(INLINE_MARK, "")
            .replace('|', ' ')
    }

    // 정규식으로 찾으면 닫히지 않은 `[`가 많은 본문에서 `[`마다 끝까지 다시 읽는다.
    private fun replaceLinksWithLabels(line: String): String {
        val replaced = StringBuilder()
        var copiedEnd = 0
        var labelStart = line.indexOf('[')

        while (labelStart >= 0) {
            val labelEnd = line.indexOf(']', labelStart)
            if (labelEnd < 0) break

            var searchStart = labelEnd + 1
            if (line.getOrNull(searchStart) == '(') {
                val urlEnd = line.indexOf(')', searchStart)
                if (urlEnd < 0) break

                val isImage = labelStart > copiedEnd && line[labelStart - 1] == '!'
                replaced.append(line, copiedEnd, if (isImage) labelStart - 1 else labelStart)
                replaced.append(line, labelStart + 1, labelEnd)
                copiedEnd = urlEnd + 1
                searchStart = copiedEnd
            }
            labelStart = line.indexOf('[', searchStart)
        }

        return replaced.append(line, copiedEnd, line.length).toString()
    }

    companion object {
        private const val CHARACTER_COUNT_BEFORE_MATCH = 40
        private const val CHARACTER_COUNT_AFTER_MATCH = 90
        private const val LEADING_CHARACTER_COUNT = 130

        // Kotlin의 `\s`에는 줄바꿈 없는 공백, 전각 공백, BOM이 들어 있지 않다.
        private val SPACES = Regex("[\\s\\p{Z}\\uFEFF]+")
        private val TABLE_DIVIDER_START = Regex("\\|? ?:?-{3}")
        private val BLOCK_MARK = Regex("(?:#{1,6}|>|[-*+]|\\d+\\.) ")
        private val INLINE_MARK = Regex("\\*\\*|__|`")
    }
}

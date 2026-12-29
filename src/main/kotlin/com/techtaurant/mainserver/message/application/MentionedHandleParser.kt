package com.techtaurant.mainserver.message.application

import org.springframework.stereotype.Component

@Component
class MentionedHandleParser {
    fun parse(text: String): List<String> = findMentionedHandles(text).map { it.value.lowercase() }.distinct()

    fun replaceMentions(
        text: String,
        mentionedHandles: Set<String>,
        replacement: String,
    ): String {
        val mentionsToReplace = findMentionedHandles(text).filter { it.value.lowercase() in mentionedHandles }
        val replacedText = StringBuilder(text)
        // 앞에서부터 바꾸면 뒤의 자리가 밀린다.
        for (mentionedHandle in mentionsToReplace.asReversed()) {
            val atSignIndex = mentionedHandle.range.first - 1
            val mentionEnd = mentionedHandle.range.last + 1
            replacedText.replace(atSignIndex, mentionEnd, replacement)
        }
        return replacedText.toString()
    }

    // 화면이 본문에서 주소와 아이디를 찾는 규칙과 같아야 한다. 주소를 건너뛰어야 주소 안의 @를 아이디로 보지 않는다.
    private fun findMentionedHandles(text: String): List<MatchGroup> {
        val mentionedHandles = mutableListOf<MatchGroup>()
        var match = URL_SCHEME_OR_MENTION.find(text)
        while (match != null) {
            val matchEnd = match.range.last + 1
            val mentionedHandle = match.groups[HANDLE_GROUP]
            if (mentionedHandle != null) {
                mentionedHandles += mentionedHandle
                match = URL_SCHEME_OR_MENTION.find(text, matchEnd)
            } else {
                val closingQuote = text.getOrNull(match.range.first - 1)?.let { CLOSING_QUOTES[it] }
                match = URL_SCHEME_OR_MENTION.find(text, findUrlEnd(text, matchEnd, closingQuote))
            }
        }
        return mentionedHandles
    }

    // 도메인을 먼저 읽고 거기서 끝나면 뒤를 읽지 않는다. 늘 공백까지 읽으면 쉼표로 이은 주소에서 시간이 길이의 제곱으로 늘어난다.
    private fun findUrlEnd(
        text: String,
        domainStart: Int,
        closingQuote: Char?,
    ): Int {
        val urlTerminators = "<>\"" + (closingQuote ?: "")
        val domainPart = text.substring(domainStart, findTerminator(text, domainStart, urlTerminators + "/?#"))
        val domain = readDomain(domainPart)
        // 브라우저는 https://example.com@hana에서 example.com이 아니라 hana를 연다. 그래서 @가 있으면 도메인에서 자르지 않는다.
        val hasUserInfo = '@' in domainPart
        val urlBody =
            if (hasUserInfo || domain == domainPart) {
                text.substring(domainStart, findTerminator(text, domainStart, urlTerminators))
            } else {
                domain
            }
        return domainStart + urlBody.trimEnd(*TRAILING_PUNCTUATION).length
    }

    private fun findTerminator(
        text: String,
        from: Int,
        terminators: String,
    ): Int {
        var openParentheses = 0
        var openBrackets = 0
        for (index in from until text.length) {
            val character = text[index]
            when (character) {
                '(' -> openParentheses++
                '[' -> openBrackets++
                ')' -> openParentheses--
                ']' -> openBrackets--
            }
            val isUnpairedClosing = openParentheses < 0 || openBrackets < 0
            if (isUnpairedClosing || character in terminators || isSpace(character)) {
                return index
            }
        }
        return text.length
    }

    private fun readDomain(domainPart: String): String {
        val domain = DOMAIN_CHARACTERS.find(domainPart)?.value.orEmpty()
        val lastName = ASCII_LAST_NAME_BEFORE_OTHER_LETTER.find(domain.trimEnd('.', ':'))?.groups?.get(LAST_NAME_GROUP)
        return if (lastName == null) domain else domain.substring(0, lastName.range.last + 1)
    }

    // 자바스크립트의 \s와 같은 집합이다. Char.isWhitespace()는 U+FEFF를 빠뜨리고 U+001C~U+001F를 더한다.
    private fun isSpace(character: Char): Boolean = character in "\t\n\u000B\u000C\r\uFEFF" || Character.isSpaceChar(character)

    private companion object {
        const val HANDLE_GROUP = 1
        const val LAST_NAME_GROUP = 1

        // RegexOption.IGNORE_CASE는 U+212A(켈빈 기호)를 k로, U+017F(긴 s)를 s로 보아 영문만 같게 보는 (?i)를 쓴다.
        val URL_SCHEME_OR_MENTION = Regex("""(?i)https?://|@([a-z0-9._-]*[a-z0-9_-])""")

        // U+201C는 U+201D와, U+2018은 U+2019와 짝이다.
        val CLOSING_QUOTES = mapOf('\u201C' to '\u201D', '\u2018' to '\u2019')
        val TRAILING_PUNCTUATION = charArrayOf('.', ',', '!', '?', ':', ';', '\'')
        val DOMAIN_CHARACTERS = Regex("""^[\p{L}\p{M}\p{N}._~%:\[\]-]*""")
        val ASCII_LAST_NAME_BEFORE_OTHER_LETTER = Regex("""(?:^|[.:])([A-Za-z0-9-]+)[^\x00-\x7F][^.:]*\z""")
    }
}

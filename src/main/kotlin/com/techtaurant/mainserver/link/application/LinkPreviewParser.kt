package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.link.entity.Link
import org.jsoup.Jsoup

data class LinkPreview(val title: String?, val summary: String)

object LinkPreviewParser {
    private val whitespace = Regex("[\\s\\p{Z}]+")

    fun parse(page: PublicWebPageFetchResult.Success): LinkPreview {
        fun readHtml(charset: String?) = page.html.inputStream().use { Jsoup.parse(it, charset, page.finalUrl) }

        val charset = if (page.charset.equals("EUC-KR", ignoreCase = true)) "MS949" else page.charset
        val parsed = readHtml(charset)
        val document = if (parsed.charset().name() == "EUC-KR") readHtml("MS949") else parsed

        fun meta(name: String): String? =
            document.selectFirst(
                "meta[property=$name], meta[name=$name]",
            )?.attr("content")?.replace("\u0000", "")?.takeIf { it.isNotBlank() }

        val title = meta("og:title") ?: meta("twitter:title") ?: document.title().replace("\u0000", "")
        val normalizedTitle = title.replace(whitespace, " ").trim().ifEmpty { null }
        val summary = meta("og:description") ?: meta("description").orEmpty()
        return LinkPreview(normalizedTitle?.limit(Link.TITLE_MAX_LENGTH), summary.trim().limit(500))
    }

    private fun String.limit(length: Int): String = take(length).dropLastWhile { it.isHighSurrogate() }
}

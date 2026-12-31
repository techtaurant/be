package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.link.entity.Link
import org.jsoup.Jsoup

data class LinkPreview(val title: String?, val summary: String)

object LinkPreviewParser {
    private val whitespace = Regex("[\\s\\p{Z}]+")

    fun parse(page: PublicWebPageFetchResult.Success): LinkPreview {
        val document = page.html.inputStream().use { Jsoup.parse(it, page.charset, page.finalUrl) }

        fun meta(name: String): String? =
            document.selectFirst("meta[property=$name], meta[name=$name]")?.attr("content")?.takeIf { it.isNotBlank() }

        val title = meta("og:title") ?: meta("twitter:title") ?: document.title()
        val normalizedTitle = title.replace(whitespace, " ").trim().ifEmpty { null }
        val summary = meta("og:description") ?: meta("description").orEmpty()
        return LinkPreview(normalizedTitle?.limit(Link.TITLE_MAX_LENGTH), summary.trim().limit(500))
    }

    private fun String.limit(length: Int): String = take(length).dropLastWhile { it.isHighSurrogate() }
}

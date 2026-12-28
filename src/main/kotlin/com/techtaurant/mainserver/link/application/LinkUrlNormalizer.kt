package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.link.entity.Link
import org.springframework.web.util.InvalidUrlException
import org.springframework.web.util.UriComponents
import org.springframework.web.util.UriComponentsBuilder
import org.springframework.web.util.UriComponentsBuilder.ParserType
import org.springframework.web.util.UriUtils

object LinkUrlNormalizer {
    private const val NO_PORT = -1
    private val DEFAULT_PORTS = setOf(NO_PORT, 80, 443)
    private val TRACKING_PARAMETER_NAMES = setOf("ref", "fbclid", "gclid")
    private val UNRESERVED_CHARACTERS = ('a'..'z') + ('A'..'Z') + ('0'..'9') + "-._~".toList()
    private val PATH_TOKEN = Regex("%[0-9a-fA-F]{2}|[^%]+|%")

    // example.com:8443/a처럼 스킴 없이 포트를 적은 주소가 있어 점이 든 앞부분은 스킴으로 보지 않는다.
    private val URL_PARTS =
        Regex(
            """(?:([a-z][a-z0-9+-]*):)?[/\\]*(?:(?<!mailto:)[^/\\?#]*@)?([^/\\?#]*)([^?#]*)(\?[^#]*)?(#.*)?""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )

    fun normalize(rawUrl: String): NormalizedLinkUrl? {
        val (rawScheme, authority, path, rawQuery, fragment) = splitUrl(rawUrl)
        val scheme = rawScheme.lowercase().ifEmpty { "https" }
        if (scheme !in setOf("http", "https") || '\\' in rawUrl) {
            return null
        }

        val origin = parseOrigin(scheme, authority) ?: return null
        val host = origin.host.orEmpty().lowercase()
        val canonicalHost = toCanonicalHost(host)
        if ('.' !in canonicalHost) {
            return null
        }

        val port = if (origin.port == NO_PORT) "" else ":${origin.port}"
        val canonicalPort = if (origin.port in DEFAULT_PORTS) "" else port
        val query = removeTrackingParameters(rawQuery)
        val canonicalUrl = "https://$canonicalHost$canonicalPort${toCanonicalPath(path)}$query"
        if (canonicalUrl.length > Link.URL_MAX_LENGTH) {
            return null
        }
        return NormalizedLinkUrl(canonicalUrl = canonicalUrl, url = "$scheme://$host$port$path$query$fragment")
    }

    fun toCanonicalUrl(collectedUrl: String): String {
        val (_, authority, path, query, fragment) = splitUrl(collectedUrl)
        return normalize(collectedUrl)?.canonicalUrl ?: "https://$authority$path$query$fragment"
    }

    private fun splitUrl(rawUrl: String): MatchResult.Destructured {
        val url = rawUrl.trim().replace(Regex("[\t\n\r]"), "")
        return requireNotNull(URL_PARTS.matchEntire(url)).destructured
    }

    private fun parseOrigin(
        scheme: String,
        authority: String,
    ): UriComponents? {
        // Spring은 중괄호를 잘못된 글자가 아니라 URI 변수로 읽는다.
        if ('{' in authority) {
            return null
        }
        return try {
            UriComponentsBuilder.fromUriString("$scheme://$authority", ParserType.WHAT_WG).build()
        } catch (exception: InvalidUrlException) {
            null
        }
    }

    private fun toCanonicalHost(host: String): String {
        var canonicalHost = host.trimEnd('.')
        while (canonicalHost.startsWith("www.") && '.' in canonicalHost.removePrefix("www.")) {
            canonicalHost = canonicalHost.removePrefix("www.")
        }
        return canonicalHost
    }

    private fun toCanonicalPath(path: String): String {
        val encodedPath = PATH_TOKEN.replace(path) { token -> encodePathToken(token.value) }
        val segments = mutableListOf<String>()
        encodedPath.split('/').drop(1).forEach { segment ->
            when (segment) {
                "." -> Unit
                ".." -> segments.removeLastOrNull()
                else -> segments += segment
            }
        }
        return segments.joinToString("") { "/$it" }.trimEnd('/')
    }

    private fun encodePathToken(token: String): String {
        if (!token.startsWith('%') || token.length == 1) {
            return UriUtils.encodePath(token, Charsets.UTF_8)
        }
        val character = token.drop(1).toInt(radix = 16).toChar()
        return if (character in UNRESERVED_CHARACTERS) character.toString() else token.uppercase()
    }

    private fun removeTrackingParameters(query: String): String {
        val parameters = query.drop(1).split('&').filter { it.isNotEmpty() && !isTrackingParameter(it) }
        return if (parameters.isEmpty()) "" else parameters.joinToString("&", prefix = "?")
    }

    private fun isTrackingParameter(parameter: String): Boolean {
        val name = parameter.substringBefore('=').lowercase()
        return name.startsWith("utm_") || name in TRACKING_PARAMETER_NAMES
    }
}

data class NormalizedLinkUrl(
    val canonicalUrl: String,
    val url: String,
)

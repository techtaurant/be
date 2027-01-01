package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.link.enums.LinkStatus

object RegistrableLinkUrlValidator {
    private val IP_ADDRESS_HOST = Regex("""\[.*|[\d.]+""")
    private val INTERNAL_HOST_SUFFIXES = listOf(".local", ".internal", ".localhost", ".home.arpa")

    fun validate(rawUrl: String): NormalizedLinkUrl {
        val normalizedUrl = LinkUrlNormalizer.normalize(rawUrl) ?: throw ApiException(LinkStatus.INVALID_LINK_URL)
        val host = normalizedUrl.canonicalUrl.removePrefix("https://").takeWhile { it !in "/?:" }
        // 정규화는 추적 파라미터와 사용자 정보를 버리므로 거기에 든 제어 문자는 받은 주소에서만 보인다.
        val hasControlCharacter = rawUrl.any { it.isISOControl() && it !in "\t\r\n" }
        if (hasControlCharacter || IP_ADDRESS_HOST.matches(host) || INTERNAL_HOST_SUFFIXES.any(".$host"::endsWith)) {
            throw ApiException(LinkStatus.INVALID_LINK_URL)
        }
        return normalizedUrl
    }
}

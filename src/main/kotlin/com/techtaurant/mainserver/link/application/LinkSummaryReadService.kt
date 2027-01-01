package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.link.dto.LinkSummaryResponse
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class LinkSummaryReadService(
    private val linkRepository: LinkRepository,
) {
    fun getLinkSummaries(linkIds: Collection<UUID>): Map<UUID, LinkSummaryResponse> =
        linkRepository.findLinkSummariesByIds(linkIds.distinct()).associate { link ->
            val canonicalUrl = link.canonicalUrl ?: LinkUrlNormalizer.toCanonicalUrl(link.url)
            link.id to LinkSummaryResponse(link.id, link.title, canonicalUrl)
        }
}

package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.link.dto.LinkSummaryResponse
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.application.MessageLinkConversationReadService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class LinkSummaryReadService(
    private val linkRepository: LinkRepository,
    private val messageLinkConversationReadService: MessageLinkConversationReadService,
) {
    fun getLinkSummaries(linkIds: Collection<UUID>): Map<UUID, LinkSummaryResponse> {
        val links = linkRepository.findLinkSummariesByIds(linkIds.distinct())
        val counts = messageLinkConversationReadService.countConversations(links.map { it.id })
        return links.associate { link ->
            val canonicalUrl = link.canonicalUrl ?: LinkUrlNormalizer.toCanonicalUrl(link.url)
            link.id to LinkSummaryResponse(link.id, link.title, canonicalUrl, counts.getValue(link.id))
        }
    }
}

package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.link.dto.LinkSummaryResponse
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID

@DisplayName("링크 요약 조회 통합 테스트")
class LinkSummaryReadServiceIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var linkSummaryReadService: LinkSummaryReadService

    @Autowired
    private lateinit var linkRepository: LinkRepository

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Test
    @DisplayName("있는 링크 2개와 없는 링크 1개를 함께 조회하면 요약과 대화 수를 한 번씩 읽어 있는 2개만 받는다")
    fun getLinkSummaries_missingLinkIncluded_returnsExistingLinks() {
        // Given
        val firstLinkId = saveLink(title = "첫 링크", url = "https://www.example.com/a/", canonicalUrl = "https://example.com/a")
        val secondLinkId = saveLink(title = "둘째 링크", url = "https://www.example.com/b/", canonicalUrl = "https://example.com/b")

        val linkIds = listOf(firstLinkId, secondLinkId, UUID.randomUUID())

        // When
        lateinit var linkSummaries: Map<UUID, LinkSummaryResponse>
        val statementCount = sqlStatementCounter.countStatements { linkSummaries = linkSummaryReadService.getLinkSummaries(linkIds) }

        // Then
        assertThat(linkSummaries).isEqualTo(
            mapOf(
                firstLinkId to LinkSummaryResponse(firstLinkId, "첫 링크", "https://example.com/a", conversationCount = 0),
                secondLinkId to LinkSummaryResponse(secondLinkId, "둘째 링크", "https://example.com/b", conversationCount = 0),
            ),
        )
        assertThat(statementCount).isEqualTo(2)
    }

    @Test
    @DisplayName("정규 주소가 비어 있는 옛 링크도 원래 주소를 정규화한 주소를 받는다")
    fun getLinkSummaries_linkWithoutCanonicalUrl_returnsNormalizedUrl() {
        // Given
        val linkId = saveLink(title = "옛 링크", url = "http://www.example.com/old/?utm_source=x", canonicalUrl = null)

        // When
        val linkSummaries = linkSummaryReadService.getLinkSummaries(listOf(linkId))

        // Then
        assertThat(linkSummaries[linkId]?.canonicalUrl).isEqualTo("https://example.com/old")
    }

    private fun saveLink(
        title: String,
        url: String,
        canonicalUrl: String?,
    ): UUID = requireNotNull(linkRepository.save(Link(title = title, url = url, summary = "요약", canonicalUrl = canonicalUrl)).id)
}

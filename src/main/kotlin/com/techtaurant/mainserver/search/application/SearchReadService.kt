package com.techtaurant.mainserver.search.application

import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationFollowRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.post.application.PostOrganizationResolver
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.search.dto.SearchCursor
import com.techtaurant.mainserver.search.dto.SearchExcerptResponse
import com.techtaurant.mainserver.search.dto.SearchKeyword
import com.techtaurant.mainserver.search.dto.SearchOrganizationResponse
import com.techtaurant.mainserver.search.dto.SearchPostResponse
import com.techtaurant.mainserver.search.infrastructure.out.SearchMatchRepository
import com.techtaurant.mainserver.search.infrastructure.out.SearchTarget
import com.techtaurant.mainserver.search.infrastructure.out.SearchTargets
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true, timeout = 3)
class SearchReadService(
    private val searchMatchRepository: SearchMatchRepository,
    private val postRepository: PostRepository,
    private val organizationRepository: OrganizationRepository,
    private val organizationMemberRepository: OrganizationMemberRepository,
    private val organizationFollowRepository: OrganizationFollowRepository,
    private val postOrganizationResolver: PostOrganizationResolver,
    private val searchExcerptExtractor: SearchExcerptExtractor,
) {
    fun getSearchPosts(
        keyword: String,
        cursor: String?,
        size: Int,
        viewerId: UUID?,
    ): CursorPageResponse<SearchPostResponse> = getSearchPage(SearchTargets.post(viewerId), keyword, cursor, size, ::getPostResponses)

    fun getSearchOrganizations(
        keyword: String,
        cursor: String?,
        size: Int,
    ): CursorPageResponse<SearchOrganizationResponse> =
        getSearchPage(SearchTargets.organization(), keyword, cursor, size, ::getOrganizationResponses)

    private fun <T> getSearchPage(
        target: SearchTarget,
        keyword: String,
        cursor: String?,
        size: Int,
        getResponses: (List<UUID>, SearchKeyword) -> List<T>,
    ): CursorPageResponse<T> {
        val searchCursor = cursor?.let { SearchCursor.decode(it) }
        if (cursor != null && searchCursor == null) {
            return CursorPageResponse(content = emptyList(), nextCursor = null, hasNext = false, size = 0)
        }

        val searchKeyword = SearchKeyword(keyword)
        val matches = searchMatchRepository.findMatches(target, searchKeyword, searchCursor, limit = size + 1).matches
        val hasNext = matches.size > size
        val pageMatches = matches.take(size)
        val content = getResponses(pageMatches.map { it.id }, searchKeyword)
        val nextCursor =
            pageMatches.lastOrNull()
                ?.takeIf { hasNext }
                ?.let { SearchCursor(nameMatchScore = it.nameMatchScore, createdAt = it.createdAt, id = it.id).encode() }

        return CursorPageResponse(content = content, nextCursor = nextCursor, hasNext = hasNext, size = content.size)
    }

    private fun getPostResponses(
        postIds: List<UUID>,
        keyword: SearchKeyword,
    ): List<SearchPostResponse> {
        val postById = postRepository.findPublishedPostsByIdIn(postIds).associateBy { it.id!! }
        val organizationIds = postById.values.mapNotNull { it.organizationId }.toSet()
        val organizationNameById = organizationRepository.findAllByIdIn(organizationIds).associate { it.id!! to it.name }

        return postIds.mapNotNull { postById[it] }.map { post ->
            SearchPostResponse(
                id = post.id!!,
                title = post.title,
                excerpt = searchExcerptExtractor.extract(post.content, keyword),
                authorName = post.author.name,
                organizationName = post.organizationId?.let { organizationNameById[it] },
                readingMinutes = post.readingMinutes,
            )
        }
    }

    private fun getOrganizationResponses(
        organizationIds: List<UUID>,
        keyword: SearchKeyword,
    ): List<SearchOrganizationResponse> {
        val organizationById = organizationRepository.findAllByIdIn(organizationIds).associateBy { it.id!! }
        val organizationSummaryById = postOrganizationResolver.resolveByOrganizationIds(organizationIds)
        val memberCountById = organizationMemberRepository.countByOrganizationIds(organizationIds)
        val followerCountById = organizationFollowRepository.countByOrganizationIds(organizationIds)

        return organizationIds.mapNotNull { organizationById[it] }.map { organization ->
            val organizationId = organization.id!!
            SearchOrganizationResponse(
                id = organizationId,
                name = organization.name,
                excerpt = getIntroductionExcerpt(organization.description, keyword),
                logoUrl = organizationSummaryById[organizationId]?.logoUrl,
                memberCount = memberCountById[organizationId] ?: 0,
                followerCount = followerCountById[organizationId] ?: 0,
            )
        }
    }

    private fun getIntroductionExcerpt(
        introduction: String?,
        keyword: SearchKeyword,
    ): SearchExcerptResponse? =
        introduction?.let {
            searchExcerptExtractor.extractAroundMatch(it, keyword)
                ?: SearchExcerptResponse(text = it, isCutAtStart = false, isCutAtEnd = false)
        }
}

package com.techtaurant.mainserver.search.application

import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.link.application.LinkUrlNormalizer
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.application.MessageResponseAssembler
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationFollowRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.post.application.PostOrganizationResolver
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.realtime.application.RoomOnlineCounter
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.infrastructure.out.RoomRepository
import com.techtaurant.mainserver.search.dto.SearchCursor
import com.techtaurant.mainserver.search.dto.SearchExcerptResponse
import com.techtaurant.mainserver.search.dto.SearchKeyword
import com.techtaurant.mainserver.search.dto.SearchLinkResponse
import com.techtaurant.mainserver.search.dto.SearchOrganizationResponse
import com.techtaurant.mainserver.search.dto.SearchPostResponse
import com.techtaurant.mainserver.search.dto.SearchResultGroupResponse
import com.techtaurant.mainserver.search.dto.SearchRoomResponse
import com.techtaurant.mainserver.search.dto.SearchSummaryResponse
import com.techtaurant.mainserver.search.dto.SearchUserResponse
import com.techtaurant.mainserver.search.enums.SearchResultType
import com.techtaurant.mainserver.search.infrastructure.out.SearchMatchRepository
import com.techtaurant.mainserver.search.infrastructure.out.SearchMatches
import com.techtaurant.mainserver.search.infrastructure.out.SearchTarget
import com.techtaurant.mainserver.search.infrastructure.out.SearchTargets
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
@Transactional(readOnly = true, timeout = 3)
class SearchReadService(
    private val searchMatchRepository: SearchMatchRepository,
    private val postRepository: PostRepository,
    private val messageRepository: MessageRepository,
    private val messageResponseAssembler: MessageResponseAssembler,
    private val linkRepository: LinkRepository,
    private val roomRepository: RoomRepository,
    private val roomMemberRepository: RoomMemberRepository,
    private val roomOnlineCounter: RoomOnlineCounter,
    private val organizationRepository: OrganizationRepository,
    private val organizationMemberRepository: OrganizationMemberRepository,
    private val organizationFollowRepository: OrganizationFollowRepository,
    private val postOrganizationResolver: PostOrganizationResolver,
    private val userRepository: UserRepository,
    private val userFollowRepository: UserFollowRepository,
    private val userSummaryReadService: UserSummaryReadService,
    private val searchExcerptExtractor: SearchExcerptExtractor,
) {
    companion object {
        private const val SUMMARY_GROUP_SIZE = 3
    }

    fun getSearchSummary(
        keyword: String,
        viewerId: UUID?,
    ): SearchSummaryResponse {
        val searchKeyword = SearchKeyword(keyword)
        val postMatches = findSummaryMatches(SearchTargets.post(viewerId), searchKeyword)
        val messageMatches = findSummaryMatches(SearchTargets.message(viewerId), searchKeyword)
        val linkMatches = findSummaryMatches(SearchTargets.link(), searchKeyword)
        val roomMatches = findSummaryMatches(SearchTargets.room(), searchKeyword)
        val organizationMatches = findSummaryMatches(SearchTargets.organization(), searchKeyword)
        val userMatches = findSummaryMatches(SearchTargets.user(viewerId), searchKeyword)
        val bestMatchType =
            getBestMatchType(
                mapOf(
                    SearchResultType.POST to postMatches,
                    SearchResultType.MESSAGE to messageMatches,
                    SearchResultType.LINK to linkMatches,
                    SearchResultType.ROOM to roomMatches,
                    SearchResultType.ORGANIZATION to organizationMatches,
                    SearchResultType.USER to userMatches,
                ),
            )

        return SearchSummaryResponse(
            bestMatchType = bestMatchType,
            posts = getResultGroup(postMatches, searchKeyword, ::getPostResponses),
            messages = getResultGroup(messageMatches, searchKeyword) { ids, _ -> getMessageResponses(ids, viewerId) },
            links = getResultGroup(linkMatches, searchKeyword, ::getLinkResponses),
            rooms = getResultGroup(roomMatches, searchKeyword, ::getRoomResponses),
            organizations = getResultGroup(organizationMatches, searchKeyword, ::getOrganizationResponses),
            users = getResultGroup(userMatches, searchKeyword, ::getUserResponses),
        )
    }

    fun getSearchPosts(
        keyword: String,
        cursor: String?,
        size: Int,
        viewerId: UUID?,
    ): CursorPageResponse<SearchPostResponse> = getSearchPage(SearchTargets.post(viewerId), keyword, cursor, size, ::getPostResponses)

    fun getSearchMessages(
        keyword: String,
        cursor: String?,
        size: Int,
        viewerId: UUID?,
    ): CursorPageResponse<MessageResponse> =
        getSearchPage(SearchTargets.message(viewerId), keyword, cursor, size) { ids, _ -> getMessageResponses(ids, viewerId) }

    fun getSearchLinks(
        keyword: String,
        cursor: String?,
        size: Int,
    ): CursorPageResponse<SearchLinkResponse> = getSearchPage(SearchTargets.link(), keyword, cursor, size, ::getLinkResponses)

    fun getSearchRooms(
        keyword: String,
        cursor: String?,
        size: Int,
    ): CursorPageResponse<SearchRoomResponse> = getSearchPage(SearchTargets.room(), keyword, cursor, size, ::getRoomResponses)

    fun getSearchOrganizations(
        keyword: String,
        cursor: String?,
        size: Int,
    ): CursorPageResponse<SearchOrganizationResponse> =
        getSearchPage(SearchTargets.organization(), keyword, cursor, size, ::getOrganizationResponses)

    fun getSearchUsers(
        keyword: String,
        cursor: String?,
        size: Int,
        viewerId: UUID?,
    ): CursorPageResponse<SearchUserResponse> = getSearchPage(SearchTargets.user(viewerId), keyword, cursor, size, ::getUserResponses)

    private fun findSummaryMatches(
        target: SearchTarget,
        keyword: SearchKeyword,
    ): SearchMatches = searchMatchRepository.findMatches(target, keyword, cursor = null, limit = SUMMARY_GROUP_SIZE)

    private fun getBestMatchType(matchesByType: Map<SearchResultType, SearchMatches>): SearchResultType? {
        val matchedTypes = SearchResultType.entries.filter { matchesByType.getValue(it).matches.isNotEmpty() }
        return matchedTypes.maxByOrNull { matchesByType.getValue(it).matches.first().nameMatchScore }
    }

    private fun <T> getResultGroup(
        searchMatches: SearchMatches,
        keyword: SearchKeyword,
        getResponses: (List<UUID>, SearchKeyword) -> List<T>,
    ): SearchResultGroupResponse<T> =
        SearchResultGroupResponse(
            totalCount = searchMatches.totalCount,
            content = getResponses(searchMatches.matches.map { it.id }, keyword),
        )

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
                excerpt = searchExcerptExtractor.extract(post.content, keyword, post.title, post.subtitle),
                authorName = post.author.name,
                organizationName = post.organizationId?.let { organizationNameById[it] },
                readingMinutes = post.readingMinutes,
            )
        }
    }

    private fun getMessageResponses(
        messageIds: List<UUID>,
        viewerId: UUID?,
    ): List<MessageResponse> {
        val messageById = messageRepository.findByIds(messageIds).associateBy { it.id!! }
        return messageResponseAssembler.assemble(messageIds.mapNotNull { messageById[it] }, viewerId)
    }

    private fun getLinkResponses(
        linkIds: List<UUID>,
        keyword: SearchKeyword,
    ): List<SearchLinkResponse> {
        val linkById = linkRepository.findLinkSummariesByIds(linkIds).associateBy { it.id }
        return linkIds.mapNotNull { linkById[it] }.map { link ->
            SearchLinkResponse(
                id = link.id,
                title = link.title,
                excerpt = getIntroductionExcerpt(link.summary.takeIf { it.isNotBlank() }, keyword),
                canonicalUrl = link.canonicalUrl ?: LinkUrlNormalizer.toCanonicalUrl(link.url),
            )
        }
    }

    private fun getRoomResponses(
        roomIds: List<UUID>,
        keyword: SearchKeyword,
    ): List<SearchRoomResponse> {
        if (roomIds.isEmpty()) return emptyList()

        val roomById = roomRepository.findVisibleRoomsByIds(roomIds).associateBy { it.id }
        val memberCountByRoomId = roomMemberRepository.countMembersByRoomIds(roomIds)
        val onlineCountByRoomId = roomOnlineCounter.countOnlineUsersByRoomIds(roomIds, Instant.now())

        return roomIds.mapNotNull { roomById[it] }.map { room ->
            SearchRoomResponse(
                id = room.id,
                name = room.name,
                excerpt = getIntroductionExcerpt(room.description, keyword),
                memberCount = memberCountByRoomId.getValue(room.id),
                onlineCount = onlineCountByRoomId.getValue(room.id),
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

    private fun getUserResponses(
        userIds: List<UUID>,
        keyword: SearchKeyword,
    ): List<SearchUserResponse> {
        val userSummaryById = userSummaryReadService.getUserSummaries(userIds)
        val bioById = userRepository.findAllById(userIds).associate { it.id!! to it.bio }
        val followerCountById = userFollowRepository.countByFollowingIds(userIds)

        return userIds.mapNotNull { userSummaryById[it] }.map { user ->
            SearchUserResponse(
                user = user,
                excerpt = getIntroductionExcerpt(bioById[user.id], keyword),
                followerCount = followerCountById[user.id] ?: 0,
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

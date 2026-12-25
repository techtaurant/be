package com.techtaurant.mainserver.series.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.attachment.entity.Attachment
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.application.getOrganization
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.post.application.PostDetailReadService
import com.techtaurant.mainserver.post.application.PostListReadService
import com.techtaurant.mainserver.post.application.PostOrganizationResolver
import com.techtaurant.mainserver.post.application.PostThumbnailResolver
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.series.dto.SeriesDetailResponse
import com.techtaurant.mainserver.series.dto.SeriesListItemResponse
import com.techtaurant.mainserver.series.dto.SeriesNavigationPostResponse
import com.techtaurant.mainserver.series.dto.SeriesNavigationResponse
import com.techtaurant.mainserver.series.dto.SeriesPostRankResponse
import com.techtaurant.mainserver.series.entity.Series
import com.techtaurant.mainserver.series.enums.SeriesStatus
import com.techtaurant.mainserver.series.infrastructure.out.SeriesPostRepository
import com.techtaurant.mainserver.series.infrastructure.out.SeriesRepository
import com.techtaurant.mainserver.series.infrastructure.out.VisibleSeriesPostProjection
import com.techtaurant.mainserver.user.application.UserProfileImageResolver
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

/**
 * 사용자·조직의 시리즈 목록과 시리즈 상세를 조회한다.
 * 시리즈에 담긴 글은 담긴 뒤 비공개로 바뀌거나 작성자가 차단됐을 수 있으므로, 보는 사람에게 보이는 글만 세고 보여 준다.
 * 보이는 글이 없는 시리즈는 글을 담을 수 있는 사람(개인 시리즈의 주인, 조직 시리즈의 그 조직 멤버)에게만 보인다.
 */
@Service
@Transactional(readOnly = true)
class SeriesReadService(
    private val seriesRepository: SeriesRepository,
    private val seriesPostRepository: SeriesPostRepository,
    private val seriesPermissionPolicy: SeriesPermissionPolicy,
    private val userRepository: UserRepository,
    private val userProfileImageResolver: UserProfileImageResolver,
    private val organizationRepository: OrganizationRepository,
    private val postRepository: PostRepository,
    private val postDetailReadService: PostDetailReadService,
    private val postListReadService: PostListReadService,
    private val postOrganizationResolver: PostOrganizationResolver,
    private val postThumbnailResolver: PostThumbnailResolver,
    private val attachmentService: AttachmentService,
) {
    fun getUserSeries(
        userId: UUID,
        viewerId: UUID?,
    ): List<SeriesListItemResponse> {
        if (!userRepository.existsById(userId)) {
            throw ApiException(UserStatus.USER_NOT_FOUND)
        }
        return toSeriesListItems(seriesRepository.findPersonalByCreatorId(userId), viewerId)
    }

    fun getOrganizationSeries(
        organizationId: UUID,
        viewerId: UUID?,
    ): List<SeriesListItemResponse> {
        organizationRepository.getOrganization(organizationId)
        return toSeriesListItems(seriesRepository.findAllByOrganizationId(organizationId), viewerId)
    }

    fun getSeriesDetail(
        seriesId: UUID,
        viewerId: UUID?,
    ): SeriesDetailResponse {
        val series = seriesRepository.findById(seriesId) ?: throw ApiException(SeriesStatus.SERIES_NOT_FOUND)
        val permission = seriesPermissionPolicy.getSeriesPermission(series, viewerId)
        val visiblePosts = seriesPostRepository.findVisiblePostsBySeriesIds(listOf(seriesId), viewerId)
        // 보이는 글이 없는 시리즈는 목록에서처럼 상세에서도 글을 담을 수 있는 사람 말고는 없는 시리즈로 다룬다.
        if (visiblePosts.isEmpty() && !permission.canEditPosts) {
            throw ApiException(SeriesStatus.SERIES_NOT_FOUND)
        }

        val postById = postRepository.findAllById(visiblePosts.map { it.postId }).associateBy { it.id!! }
        val orderedVisiblePosts = visiblePosts.filter { it.postId in postById }
        val orderedPosts = orderedVisiblePosts.map { postById.getValue(it.postId) }
        val creator = userRepository.findById(series.creator.id!!).orElseThrow { ApiException(UserStatus.USER_NOT_FOUND) }
        val organization =
            series.organizationId?.let { organizationId ->
                postOrganizationResolver.resolveByOrganizationIds(listOf(organizationId))[organizationId]
            }

        return SeriesDetailResponse(
            id = seriesId,
            title = series.title,
            description = series.description,
            organization = organization,
            creatorId = creator.id!!,
            creatorName = creator.name,
            creatorProfileImageUrl = userProfileImageResolver.resolve(creator),
            canEdit = permission.canEdit,
            canDelete = permission.canDelete,
            canEditPosts = permission.canEditPosts,
            updatedAt = getLastUpdatedAt(series, visiblePosts),
            posts = postListReadService.getPostListItems(orderedPosts, viewerId),
            postRanks = orderedVisiblePosts.map { SeriesPostRankResponse(postId = it.postId, rank = it.rank) },
        )
    }

    // 글이 담긴 시리즈마다 보이는 글 중 지금 글의 위치와 앞뒤 글을 돌려준다. 글 상세를 볼 수 없는 사람에게는 글 상세와 같은 404를 준다.
    fun getPostSeriesNavigations(
        postId: UUID,
        viewerId: UUID?,
    ): List<SeriesNavigationResponse> {
        postDetailReadService.getAccessiblePostDetailById(postId, viewerId)
        val seriesList = seriesRepository.findAllByPostId(postId)
        val visiblePostIdsBySeriesId =
            seriesPostRepository.findVisiblePostsBySeriesIds(seriesList.map { it.id!! }, viewerId)
                .groupBy({ it.seriesId }, { it.postId })
        // 차단한 작성자의 글처럼 지금 글이 보이는 글에서 빠진 시리즈는 위치를 정할 수 없으므로 내비게이션에서 뺀다.
        val navigableSeriesList = seriesList.filter { visiblePostIdsBySeriesId[it.id].orEmpty().contains(postId) }

        val neighborPostIds =
            navigableSeriesList.flatMap { series ->
                val seriesPostIds = visiblePostIdsBySeriesId.getValue(series.id!!)
                val currentIndex = seriesPostIds.indexOf(postId)
                (getPreviousIndices(currentIndex) + getNextIndices(currentIndex, seriesPostIds.size)).map { seriesPostIds[it] }
            }.distinct()
        val postById = postRepository.findAllById(neighborPostIds).associateBy { it.id!! }
        val creatorById = userRepository.findAllById(navigableSeriesList.map { it.creator.id!! }.distinct()).associateBy { it.id!! }
        val creatorProfileImageUrlByUserId = userProfileImageResolver.resolve(creatorById.values.toList())
        val organizationById =
            postOrganizationResolver.resolveByOrganizationIds(navigableSeriesList.mapNotNull { it.organizationId }.distinct())

        return navigableSeriesList.map { series ->
            val seriesPostIds = visiblePostIdsBySeriesId.getValue(series.id!!)
            val currentIndex = seriesPostIds.indexOf(postId)
            val creator = creatorById.getValue(series.creator.id!!)
            SeriesNavigationResponse(
                id = series.id!!,
                title = series.title,
                organization = series.organizationId?.let { organizationById[it] },
                creatorId = creator.id!!,
                creatorName = creator.name,
                creatorProfileImageUrl = creatorProfileImageUrlByUserId.getValue(creator.id!!),
                position = currentIndex + 1,
                total = seriesPostIds.size,
                previous = toNavigationPosts(seriesPostIds, getPreviousIndices(currentIndex), postById),
                next = toNavigationPosts(seriesPostIds, getNextIndices(currentIndex, seriesPostIds.size), postById),
            )
        }
    }

    private fun getPreviousIndices(currentIndex: Int): IntRange =
        (currentIndex - NAVIGATION_NEIGHBOR_COUNT).coerceAtLeast(0) until currentIndex

    private fun getNextIndices(
        currentIndex: Int,
        postCount: Int,
    ): IntRange = (currentIndex + 1)..(currentIndex + NAVIGATION_NEIGHBOR_COUNT).coerceAtMost(postCount - 1)

    private fun toNavigationPosts(
        seriesPostIds: List<UUID>,
        indices: IntRange,
        postById: Map<UUID, Post>,
    ): List<SeriesNavigationPostResponse> =
        indices.map { index ->
            val post = postById.getValue(seriesPostIds[index])
            SeriesNavigationPostResponse(postId = post.id!!, title = post.title, position = index + 1, createdAt = post.createdAt)
        }

    private fun toSeriesListItems(
        seriesList: List<Series>,
        viewerId: UUID?,
    ): List<SeriesListItemResponse> {
        val permissionBySeriesId = seriesPermissionPolicy.getSeriesPermissions(seriesList, viewerId)
        val visiblePostsBySeriesId =
            seriesPostRepository.findVisiblePostsBySeriesIds(seriesList.map { it.id!! }, viewerId).groupBy { it.seriesId }
        val shownSeriesList =
            seriesList.filter { series ->
                visiblePostsBySeriesId.containsKey(series.id) || permissionBySeriesId.getValue(series.id!!).canEditPosts
            }

        val creatorById = userRepository.findAllById(shownSeriesList.map { it.creator.id!! }.distinct()).associateBy { it.id!! }
        val creatorProfileImageUrlByUserId = userProfileImageResolver.resolve(creatorById.values.toList())
        val coverImageUrlsBySeriesId = getCoverImageUrlsBySeriesId(visiblePostsBySeriesId)

        return shownSeriesList
            .map { series ->
                val seriesId = series.id!!
                val creator = creatorById.getValue(series.creator.id!!)
                val permission = permissionBySeriesId.getValue(seriesId)
                val visiblePosts = visiblePostsBySeriesId[seriesId].orEmpty()
                SeriesListItemResponse(
                    id = seriesId,
                    title = series.title,
                    description = series.description,
                    postCount = visiblePosts.size,
                    coverImageUrls = coverImageUrlsBySeriesId[seriesId].orEmpty(),
                    creatorId = creator.id!!,
                    creatorName = creator.name,
                    creatorProfileImageUrl = creatorProfileImageUrlByUserId.getValue(creator.id!!),
                    canEdit = permission.canEdit,
                    canDelete = permission.canDelete,
                    updatedAt = getLastUpdatedAt(series, visiblePosts),
                )
            }.sortedWith(compareByDescending<SeriesListItemResponse> { it.updatedAt }.thenByDescending { it.id })
    }

    // 표지는 보이는 글을 순서대로 훑어 썸네일을 직접 고르거나 본문에 이미지를 넣은 글에서 최대 3개를 고른다.
    private fun getCoverImageUrlsBySeriesId(visiblePostsBySeriesId: Map<UUID, List<VisibleSeriesPostProjection>>): Map<UUID, List<String>> {
        val postIds = visiblePostsBySeriesId.values.flatten().map { it.postId }.distinct()
        if (postIds.isEmpty()) {
            return emptyMap()
        }

        val postById = postRepository.findAllById(postIds).associateBy { it.id!! }
        val attachmentsByPostId = attachmentService.getConfirmedAttachmentsByReferenceIds(postIds, AttachmentReferenceType.POST)
        val coverAttachmentsBySeriesId: Map<UUID, List<Attachment>> =
            visiblePostsBySeriesId.mapValues { (_, visiblePosts) ->
                visiblePosts
                    .mapNotNull { visiblePost ->
                        postById[visiblePost.postId]?.let { post ->
                            postThumbnailResolver.resolve(post, attachmentsByPostId[visiblePost.postId].orEmpty())
                        }
                    }.take(MAX_COVER_IMAGE_COUNT)
            }
        val coverAttachments = coverAttachmentsBySeriesId.values.flatten().distinctBy { it.id }
        val presignedUrlByAttachmentId = attachmentService.generatePresignedDownloadUrlMapByAttachments(coverAttachments)
        return coverAttachmentsBySeriesId.mapValues { (_, attachments) -> attachments.mapNotNull { presignedUrlByAttachmentId[it.id] } }
    }

    // 글을 담거나 빼도 시리즈 수정 시각은 바뀌지 않으므로, 보이는 글의 작성 시각까지 함께 비교해 최근 업데이트로 삼는다.
    private fun getLastUpdatedAt(
        series: Series,
        visiblePosts: List<VisibleSeriesPostProjection>,
    ): Instant {
        val latestPostCreatedAt = visiblePosts.maxOfOrNull { it.postCreatedAt } ?: return series.updatedAt
        return maxOf(series.updatedAt, latestPostCreatedAt)
    }

    companion object {
        private const val MAX_COVER_IMAGE_COUNT = 3

        // 글 하단 캐러셀은 지금 글 앞뒤로 이만큼씩 보여 준다.
        private const val NAVIGATION_NEIGHBOR_COUNT = 2
    }
}

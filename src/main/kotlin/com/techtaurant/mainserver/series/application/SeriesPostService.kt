package com.techtaurant.mainserver.series.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.series.dto.CreateSeriesRequest
import com.techtaurant.mainserver.series.dto.SeriesCandidatePostResponse
import com.techtaurant.mainserver.series.dto.SeriesPostRankRequest
import com.techtaurant.mainserver.series.entity.Series
import com.techtaurant.mainserver.series.enums.SeriesStatus
import com.techtaurant.mainserver.series.infrastructure.out.SeriesPostRepository
import com.techtaurant.mainserver.series.infrastructure.out.SeriesRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * 시리즈에 글을 담고, 빼고, 순서를 바꾼다.
 * 조직 시리즈는 그 조직 멤버 누구나, 개인 시리즈는 주인만 다룬다.
 * 담을 수 있는 글은 발행한 글 중 조직 시리즈면 그 조직 글, 개인 시리즈면 주인이 개인으로 쓰거나 공동 저자로 참여한 글이다.
 * 같은 시리즈에 동시에 글을 담아 rank가 겹치지 않도록 바꾸는 작업은 모두 시리즈 행을 잠근 뒤 처리한다.
 */
@Service
class SeriesPostService(
    private val seriesRepository: SeriesRepository,
    private val seriesPostRepository: SeriesPostRepository,
    private val postRepository: PostRepository,
    private val seriesPermissionPolicy: SeriesPermissionPolicy,
    private val postCoauthorRepository: PostCoauthorRepository,
    private val seriesWriteService: SeriesWriteService,
) {
    @Transactional
    fun addPosts(
        userId: UUID,
        seriesId: UUID,
        postIds: List<UUID>,
    ) {
        val series = getPostEditableSeriesForUpdate(seriesId, userId)
        val alreadyInSeriesPostIds = seriesPostRepository.findPostIdsBySeriesId(seriesId).toSet()
        val newPostIds = postIds.distinct().filterNot { it in alreadyInSeriesPostIds }

        // 하나라도 담을 수 없는 글이 있으면 아무것도 담지 않도록 먼저 모두 확인한다.
        val postById = postRepository.findAllById(newPostIds).associateBy { it.id!! }
        val ownerCoauthoredPostIds = findOwnerCoauthoredPostIds(series, newPostIds)
        newPostIds.forEach { postId ->
            val post = postById[postId] ?: throw ApiException(PostStatus.POST_NOT_FOUND)
            if (!canContain(series, post, postId in ownerCoauthoredPostIds)) {
                throw ApiException(SeriesStatus.SERIES_POST_NOT_ALLOWED)
            }
        }
        newPostIds.forEach { postId -> seriesPostRepository.appendPost(seriesId, postId) }
    }

    /**
     * 글쓰기·글 수정에서 고른 시리즈 목록에 맞춰 글을 담거나 뺀다. 새로 고른 시리즈에는 맨 뒤에 담고, 담기 규칙은 글 추가 API와 같다.
     * 목록에서 빠진 시리즈 중 요청한 사람이 글을 담고 뺄 수 없는 시리즈(공동 저자의 개인 시리즈 등)는 글쓰기 화면에 나오지 않으므로 그대로 둔다.
     * 목록이 없으면 담긴 시리즈를 그대로 두고, 새 시리즈 이름이 있으면 시리즈를 만들어 함께 담는다.
     */
    @Transactional
    fun replacePostSeries(
        userId: UUID,
        post: Post,
        requestedSeriesIds: List<UUID>?,
        newSeriesTitle: String?,
    ) {
        requestedSeriesIds?.let { seriesIds -> replaceWithRequestedSeries(userId, post, seriesIds) }
        newSeriesTitle?.let { title ->
            val createdSeries =
                seriesWriteService.createSeries(
                    userId,
                    CreateSeriesRequest(organizationId = post.organizationId, title = title),
                )
            appendPostToSeries(userId, createdSeries.id, post)
        }
    }

    @Transactional
    fun removePost(
        userId: UUID,
        seriesId: UUID,
        postId: UUID,
    ) {
        getPostEditableSeriesForUpdate(seriesId, userId)
        if (seriesPostRepository.deletePost(seriesId, postId) == 0) {
            throw ApiException(SeriesStatus.SERIES_POST_NOT_FOUND)
        }
    }

    // 글의 조직이 바뀌면 담을 수 있는 시리즈도 모두 바뀌므로, 요청한 사람이 다룰 수 없는 시리즈에서도 뺀다.
    @Transactional
    fun removePostFromAllSeries(postId: UUID) {
        seriesPostRepository.deleteByPostId(postId)
    }

    /**
     * 순서를 바꾼 글의 rank만 받아 고친다. 받지 않은 글은 rank가 그대로라, 보는 사람에게 보이지 않는 글도 제자리를 지킨다.
     * 화면을 불러온 뒤 다른 사람이 뺀 글이 섞여 있으면 아무것도 바꾸지 않는다.
     */
    @Transactional
    fun updatePostRanks(
        userId: UUID,
        seriesId: UUID,
        postRanks: List<SeriesPostRankRequest>,
    ) {
        getPostEditableSeriesForUpdate(seriesId, userId)
        val rankByPostId = postRanks.associate { it.postId to it.rank }
        if (rankByPostId.size != postRanks.size) {
            throw ApiException(SeriesStatus.SERIES_POST_RANK_DUPLICATED)
        }
        val currentPostIds = seriesPostRepository.findPostIdsBySeriesId(seriesId).toSet()
        if (!currentPostIds.containsAll(rankByPostId.keys)) {
            throw ApiException(SeriesStatus.SERIES_POST_NOT_FOUND)
        }
        seriesPostRepository.updateRanks(seriesId, rankByPostId)
    }

    @Transactional(readOnly = true)
    fun getCandidatePosts(
        userId: UUID,
        seriesId: UUID,
        titleKeyword: String?,
    ): List<SeriesCandidatePostResponse> {
        val series = seriesRepository.findById(seriesId) ?: throw ApiException(SeriesStatus.SERIES_NOT_FOUND)
        validatePostEditor(series, userId)
        return seriesPostRepository.findCandidatePosts(series, titleKeyword?.takeIf { it.isNotBlank() })
    }

    private fun replaceWithRequestedSeries(
        userId: UUID,
        post: Post,
        requestedSeriesIds: List<UUID>,
    ) {
        val postId = post.id!!
        val currentSeriesIds = seriesPostRepository.findSeriesIdsByPostId(postId).toSet()
        val addedSeriesIds = requestedSeriesIds.toSet() - currentSeriesIds
        val removedSeriesIds = currentSeriesIds - requestedSeriesIds.toSet()

        // 여러 시리즈 행을 잠그므로 같은 시리즈들을 함께 바꾸는 요청끼리 서로 기다리며 멈추지 않도록 ID 순으로 잠근다.
        (addedSeriesIds + removedSeriesIds).sorted().forEach { seriesId ->
            if (seriesId in addedSeriesIds) {
                appendPostToSeries(userId, seriesId, post)
            } else {
                removePostFromEditableSeries(userId, seriesId, postId)
            }
        }
    }

    private fun appendPostToSeries(
        userId: UUID,
        seriesId: UUID,
        post: Post,
    ) {
        val series = getPostEditableSeriesForUpdate(seriesId, userId)
        val isOwnerCoauthor = post.id!! in findOwnerCoauthoredPostIds(series, listOf(post.id!!))
        if (!canContain(series, post, isOwnerCoauthor)) {
            throw ApiException(SeriesStatus.SERIES_POST_NOT_ALLOWED)
        }
        seriesPostRepository.appendPost(seriesId, post.id!!)
    }

    private fun removePostFromEditableSeries(
        userId: UUID,
        seriesId: UUID,
        postId: UUID,
    ) {
        // 그사이 시리즈가 지워졌다면 연결도 함께 지워졌으므로 할 일이 없다.
        val series = seriesRepository.findByIdForUpdate(seriesId) ?: return
        if (seriesPermissionPolicy.getSeriesPermission(series, userId).canEditPosts) {
            seriesPostRepository.deletePost(seriesId, postId)
        }
    }

    // 개인 시리즈는 주인이 공동 저자로 참여한 글도 담을 수 있으므로, 주어진 글 중 그런 글을 한 번에 찾는다.
    private fun findOwnerCoauthoredPostIds(
        series: Series,
        postIds: List<UUID>,
    ): Set<UUID> {
        if (series.organizationId != null) {
            return emptySet()
        }
        val creatorId = requireNotNull(series.creator.id)
        return postCoauthorRepository.findPostIdsByCoauthorIdAndPostIdIn(creatorId, postIds).toSet()
    }

    private fun getPostEditableSeriesForUpdate(
        seriesId: UUID,
        userId: UUID,
    ): Series {
        val series = seriesRepository.findByIdForUpdate(seriesId) ?: throw ApiException(SeriesStatus.SERIES_NOT_FOUND)
        validatePostEditor(series, userId)
        return series
    }

    private fun validatePostEditor(
        series: Series,
        userId: UUID,
    ) {
        if (seriesPermissionPolicy.getSeriesPermission(series, userId).canEditPosts) {
            return
        }
        if (series.organizationId != null) {
            throw ApiException(OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED)
        }
        throw ApiException(SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES)
    }

    // 비공개·임시 글은 조직의 다른 멤버에게 제목이 드러나지 않도록 발행한 글만 담는다.
    private fun canContain(
        series: Series,
        post: Post,
        isOwnerCoauthor: Boolean,
    ): Boolean {
        if (post.status != PostStatusEnum.PUBLISHED) {
            return false
        }
        val organizationId = series.organizationId
        if (organizationId != null) {
            return post.organizationId == organizationId
        }
        val isOwnerWriter = post.author.id == series.creator.id || isOwnerCoauthor
        return post.organizationId == null && isOwnerWriter
    }
}

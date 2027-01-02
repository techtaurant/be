package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.lock.DistributedLock
import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.notification.application.NotificationWriteService
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.organization.application.getOrganization
import com.techtaurant.mainserver.organization.application.validateMember
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationFollowRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.post.dto.CreatePostRequest
import com.techtaurant.mainserver.post.dto.PostResponse
import com.techtaurant.mainserver.post.dto.UpdatePostRequest
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository
import com.techtaurant.mainserver.post.infrastructure.out.DeletedPostRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostDraftSettingsRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.series.application.SeriesPostService
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class PostWriteService(
    private val postRepository: PostRepository,
    private val categoryRepository: CategoryRepository,
    private val tagWriteService: TagWriteService,
    private val userRepository: UserRepository,
    private val userFollowRepository: UserFollowRepository,
    private val distributedLock: DistributedLock,
    private val attachmentService: AttachmentService,
    private val notificationWriteService: NotificationWriteService,
    private val organizationRepository: OrganizationRepository,
    private val organizationMemberRepository: OrganizationMemberRepository,
    private val organizationFollowRepository: OrganizationFollowRepository,
    private val postPermissionPolicy: PostPermissionPolicy,
    private val postCoauthorRepository: PostCoauthorRepository,
    private val deletedPostRepository: DeletedPostRepository,
    private val postDraftSettingsRepository: PostDraftSettingsRepository,
    private val seriesPostService: SeriesPostService,
) {
    /**
     * 게시물을 생성합니다.
     * 카테고리 생성 시 락과 트랜잭션이 함께 관리되며, 게시물 저장은 별도 트랜잭션에서 수행됩니다.
     * DRAFT 상태일 경우 빈 제목/본문에 기본값을 설정하고, PUBLISHED/PRIVATE 상태일 경우 제목/본문이 필수입니다.
     * 썸네일은 상태와 무관하게 저장하며, DRAFT는 첨부를 확정하지 않으므로 tmp 경로의 미확정 첨부를 그대로 가리킵니다.
     * 발행 대상 조직을 지정하면 그 조직 멤버만 작성할 수 있고, 카테고리는 조직 카테고리에서 찾거나 만듭니다.
     * 공동 저자는 작성자와 서로 팔로우하는 사용자만, 조직 글이면 그 조직 멤버만 지정할 수 있습니다.
     * 고른 시리즈마다 맨 뒤에 글을 담으며, 시리즈 글 추가 API와 같은 규칙이라 발행한 글만 담을 수 있습니다.
     * 새 시리즈 이름을 보내면 시리즈를 만들어 첫 회차로 담고, 담을 수 없으면 글과 시리즈를 모두 남기지 않습니다.
     *
     * @param userId 작성자 ID
     * @param request 게시물 생성 요청
     * @return 생성된 게시물 응답
     * @throws ApiException 카테고리 depth 초과 시 CATEGORY_DEPTH_EXCEEDED, 필수 필드 누락 시 TITLE_REQUIRED/CONTENT_REQUIRED,
     * 없는 조직이면 ORGANIZATION_NOT_FOUND, 조직 멤버가 아니면 ORGANIZATION_MEMBER_REQUIRED,
     * 공동 저자가 작성자 본인이면 CANNOT_ADD_SELF_AS_COAUTHOR, 맞팔로우가 아니면 COAUTHOR_NOT_MUTUAL_FOLLOW, 조직 비멤버면 COAUTHOR_NOT_ORGANIZATION_MEMBER,
     * 시리즈를 다룰 수 없거나 담을 수 없는 글이면 SERIES_NOT_FOUND/ORGANIZATION_MEMBER_REQUIRED/CANNOT_MODIFY_OTHERS_SERIES/SERIES_POST_NOT_ALLOWED
     */
    @Transactional
    fun createPost(
        userId: UUID,
        request: CreatePostRequest,
    ): PostResponse {
        val author = findUserById(userId)
        request.organizationId?.let { organizationId -> validateOrganizationWriter(organizationId, userId) }
        val coauthorIds = request.coauthorIds.orEmpty().distinct()
        validateNewCoauthors(userId, request.organizationId, coauthorIds)
        val status = request.status ?: PostStatusEnum.PUBLISHED

        if (status != PostStatusEnum.DRAFT) {
            PostPublishValidator.validateTitleAndContent(request.title, request.content)
        }
        val title = request.title.orEmpty().ifBlank { "새 게시물" }
        val content = request.content.orEmpty().ifBlank { "Empty" }

        val category = resolveCategory(request.categoryPath, author, request.organizationId)
        val tags = tagWriteService.resolveTags(request.tags.orEmpty(), publisherIdOf(status, userId))

        val post =
            Post(
                title = title,
                content = content,
                author = author,
                category = category,
                status = status,
                organizationId = request.organizationId,
                subtitle = normalizeSubtitle(request.subtitle),
            ).apply { replaceTags(tags) }

        request.createdAt?.let { post.createdAt = it }

        val isDraft = status == PostStatusEnum.DRAFT
        val attachmentIds =
            mergeAttachmentIds(
                filterAttachmentIdsIncludedInContent(post.referencedAttachmentIds(), request.attachmentIds),
                request.thumbnailAttachmentId,
            )
        val savedPost = postRepository.save(post)
        postCoauthorRepository.saveCoauthors(savedPost.id!!, coauthorIds)
        if (request.seriesIds != null || request.newSeriesTitle != null) {
            seriesPostService.replacePostSeries(userId, savedPost, request.seriesIds, request.newSeriesTitle)
        }

        // thumbnail_image는 attachments를 참조하는 FK라, 존재하지 않는 첨부 ID가 오면
        // 존재 검증보다 먼저 쓰일 경우 NOT_FOUND 대신 FK 위반으로 실패한다.
        // 따라서 첨부 존재가 확인된 뒤에 썸네일을 저장한다.
        if (isDraft) {
            // DRAFT는 확정하지 않고 소유만 기록해 첨부를 tmp 경로에 남긴다.
            // 확정하면 objectKey가 tmp/에서 벗어나 재진입 시 TMP 미리보기 URL 발급이 거절된다.
            attachmentService.claimTmpAttachments(
                requesterUserId = userId,
                referenceId = savedPost.id!!,
                referenceType = AttachmentReferenceType.POST,
                attachmentIds = attachmentIds,
            )
        } else {
            attachmentService.confirmAttachmentsByIds(
                requesterUserId = userId,
                referenceId = savedPost.id!!,
                referenceType = AttachmentReferenceType.POST,
                attachmentIds = attachmentIds,
            )
        }

        savedPost.thumbnailImage = request.thumbnailAttachmentId
        savedPost.updatedAt = postRepository.updateThumbnailImage(savedPost.id!!, savedPost.thumbnailImage)

        completePublication(savedPost, previousStatus = null)

        return PostResponse.from(savedPost)
    }

    /**
     * 게시물을 수정합니다.
     * 요청에 포함된 필드만 업데이트하며, 작성자 또는 공동 저자인지 검증합니다. 조직 글은 그 조직 멤버인 작성자와 공동 저자만 고칠 수 있습니다.
     * 공동 저자 목록은 작성자만 바꿀 수 있고, 새로 더하는 사용자만 맞팔로우와 조직 멤버 여부를 확인합니다.
     * 시리즈 목록을 보내면 새로 고른 시리즈 맨 뒤에 담고 빠진 시리즈에서 빼며, 요청한 사람이 다룰 수 없는 시리즈는 그대로 둡니다.
     * 새 시리즈 이름을 보내면 시리즈를 만들어 첫 회차로 담습니다.
     * 발행한 글(PUBLISHED/PRIVATE)은 제목과 본문이 필수이고 DRAFT로 되돌릴 수 없습니다.
     * DRAFT를 발행하면 작성 시각을 지금으로 바꾸고 발행 설정을 지우며, PUBLISHED면 팔로워에게 알립니다.
     * 임시 저장 글의 발행 조직이 바뀌면 카테고리와 시리즈를 새 조직에 맞춥니다.
     * DRAFT 상태에서는 생성 경로와 동일하게 첨부 확정과 orphan 정리 없이 첨부 소유와 썸네일만 기록합니다.
     * 임시 저장 글을 발행하거나 본문, 첨부 목록, 썸네일 중 하나라도 전달하면 본문 참조와 현재 썸네일을 기준으로 첨부를 정리합니다.
     *
     * @param postId 게시물 ID
     * @param request 게시물 수정 요청
     * @param userId 요청 사용자 ID
     * @return 수정된 게시물 응답
     * @throws ApiException 게시물 없음(POST_NOT_FOUND), 권한 없음(CANNOT_MODIFY_OTHERS_POST), 조직을 떠난 작성자(ORGANIZATION_MEMBER_REQUIRED),
     * 발행할 조직 없음(ORGANIZATION_NOT_FOUND), 발행한 글의 조직 변경(CANNOT_CHANGE_ORGANIZATION),
     * 필수 필드 누락(TITLE_REQUIRED/CONTENT_REQUIRED), 발행한 글을 DRAFT로 변경(CANNOT_REVERT_TO_DRAFT), 공동 저자 목록을 바꾸려는 공동 저자(CANNOT_MODIFY_COAUTHORS),
     * 공동 저자 검증 실패(CANNOT_ADD_SELF_AS_COAUTHOR/COAUTHOR_NOT_MUTUAL_FOLLOW/COAUTHOR_NOT_ORGANIZATION_MEMBER),
     * 시리즈 담기 실패(SERIES_NOT_FOUND/CANNOT_MODIFY_OTHERS_SERIES/SERIES_POST_NOT_ALLOWED)
     */
    @Transactional
    fun updatePost(
        postId: UUID,
        request: UpdatePostRequest,
        userId: UUID,
    ): PostResponse {
        val post =
            postRepository.findPostByIdWithAuthorForNoKeyUpdate(postId)
                ?: throw ApiException(PostStatus.POST_NOT_FOUND)

        if (!postPermissionPolicy.getPostPermission(post, userId).canEdit) {
            throw ApiException(resolvePermissionDeniedStatus(post, userId))
        }

        val previousStatus = post.status
        val newStatus = request.status ?: previousStatus
        if (previousStatus != PostStatusEnum.DRAFT && newStatus == PostStatusEnum.DRAFT) {
            throw ApiException(PostStatus.CANNOT_REVERT_TO_DRAFT)
        }

        val isPublishingDraft = previousStatus == PostStatusEnum.DRAFT && newStatus != PostStatusEnum.DRAFT
        val newOrganizationId = resolveNewOrganizationId(post, request.organizationId, isPublishingDraft, userId)
        newOrganizationId?.let { post.organizationId = it }
        request.coauthorIds?.let { coauthorIds -> replaceCoauthors(post, coauthorIds.distinct(), userId) }
        if (newOrganizationId != null) {
            validateOrganizationCoauthors(newOrganizationId, postCoauthorRepository.findCoauthorIdsByPostId(postId))
        }
        request.title?.let { post.title = it }
        request.subtitle?.let { post.subtitle = normalizeSubtitle(it) }
        request.content?.let { post.content = it }
        if (newStatus != PostStatusEnum.DRAFT) {
            PostPublishValidator.validateTitleAndContent(post.title, post.content)
        }
        val categoryPath = request.categoryPath ?: post.category?.path?.takeIf { newOrganizationId != null }
        categoryPath?.let { post.category = resolveCategory(it, post.author, post.organizationId) }

        val publisherId = publisherIdOf(newStatus, userId)
        request.tags?.let { post.replaceTags(tagWriteService.resolveTags(it, publisherId)) }

        // 발행 전에 저장할 때는 아무도 참여시키지 않았으므로 발행하는 이때 참여를 정한다.
        if (request.tags == null && newStatus == PostStatusEnum.PUBLISHED && previousStatus != PostStatusEnum.PUBLISHED) {
            post.replaceTags(tagWriteService.resolveTags(post.tags.map { it.name }, publisherId))
        }
        post.status = newStatus

        // 담기 규칙이 글 상태와 공동 저자를 보므로 둘을 반영한 뒤에 시리즈를 맞춘다.
        // 첨부 확정이 일으킨 S3 복사는 롤백되지 않으므로 담기를 거절할 요청은 첨부를 처리하기 전에 끝낸다.
        if (newOrganizationId != null) {
            seriesPostService.removePostFromAllSeries(postId)
        }
        if (request.seriesIds != null || request.newSeriesTitle != null) {
            seriesPostService.replacePostSeries(userId, post, request.seriesIds, request.newSeriesTitle)
        }

        if (newStatus != PostStatusEnum.DRAFT) {
            // 썸네일 교체도 이전 썸네일의 참조를 끊으므로 본문·첨부 목록 변경과 같은 정리 대상으로 본다.
            // 그렇지 않으면 본문에 없던 이전 썸네일이 확정 상태로 남아 상세 조회의 첨부 URL 목록에 계속 노출된다.
            val shouldProcessAttachments =
                isPublishingDraft || request.content != null || request.attachmentIds != null || request.thumbnailAttachmentId != null

            if (shouldProcessAttachments) {
                val attachmentIdsReferencedInContent = post.referencedAttachmentIds()
                val attachmentIds = request.attachmentIds ?: if (isPublishingDraft) findDraftAttachmentIds(postId) else null
                val thumbnailAttachmentId = request.thumbnailAttachmentId ?: post.thumbnailImage.takeIf { isPublishingDraft }

                // 확정은 S3 복사를 일으키므로 썸네일과 본문 첨부를 한 번에 넘긴다.
                // 나눠 호출하면 앞선 호출이 S3를 바꾼 뒤 뒤 호출의 검증이 실패할 수 있고,
                // 그때 롤백된 DB와 이미 변경된 S3가 어긋난다.
                if (attachmentIds != null || thumbnailAttachmentId != null) {
                    attachmentService.confirmAttachmentsByIds(
                        requesterUserId = userId,
                        referenceId = postId,
                        referenceType = AttachmentReferenceType.POST,
                        attachmentIds =
                            mergeAttachmentIds(
                                filterAttachmentIdsIncludedInContent(
                                    attachmentIdsReferencedInContent,
                                    attachmentIds,
                                ),
                                thumbnailAttachmentId,
                            ),
                    )
                }

                request.thumbnailAttachmentId?.let { post.thumbnailImage = it }

                attachmentService.deleteOrphanedAttachmentsByIds(
                    referenceId = postId,
                    referenceType = AttachmentReferenceType.POST,
                    keepAttachmentIds = mergeAttachmentIds(attachmentIdsReferencedInContent, post.thumbnailImage),
                )
            }
        } else {
            // DRAFT는 확정하지 않고 소유만 기록한다. 확정하면 objectKey가 tmp/에서 벗어나
            // 재진입 시 TMP 미리보기 URL 발급이 거절된다.
            // 본문에서 참조가 끊긴 첨부는 여기서 지우지 않는다. 편집 중 되돌리기를 막게 되고,
            // 발행 시 orphan 정리와 보관 기간 배치가 그 역할을 이미 맡고 있다.
            attachmentService.claimTmpAttachments(
                requesterUserId = userId,
                referenceId = postId,
                referenceType = AttachmentReferenceType.POST,
                attachmentIds =
                    mergeAttachmentIds(
                        filterAttachmentIdsIncludedInContent(post.referencedAttachmentIds(), request.attachmentIds),
                        request.thumbnailAttachmentId,
                    ),
            )

            request.thumbnailAttachmentId?.let { post.thumbnailImage = it }
            // 남겨 두면 새 글쓰기 화면에서 다시 열 때 옛 설정이 되살아난다.
            postDraftSettingsRepository.deleteByPostId(postId)
        }

        if (isPublishingDraft) {
            post.createdAt = Instant.now()
        }
        val savedPost = postRepository.save(post)
        completePublication(savedPost, previousStatus)
        return PostResponse.from(savedPost)
    }

    /**
     * 게시물을 삭제합니다.
     * 연관된 S3 첨부파일과 DB 레코드를 함께 삭제합니다.
     * 공개 글이면 지운 글과 없는 글을 구분해 응답하도록 ID와 지운 시각을 남깁니다.
     * 조직 관리자는 다른 멤버의 조직 글도 지울 수 있고, 그때는 작성자에게 관리자 삭제 알림을 보냅니다.
     *
     * @param postId 게시물 ID
     * @param userId 요청 사용자 ID
     * @throws ApiException 게시물 없음(POST_NOT_FOUND), 권한 없음(CANNOT_MODIFY_OTHERS_POST), 조직을 떠난 작성자(ORGANIZATION_MEMBER_REQUIRED)
     */
    @Transactional
    fun deletePost(
        postId: UUID,
        userId: UUID,
    ) {
        val post =
            postRepository.findPostByIdWithAuthorForUpdate(postId)
                ?: throw ApiException(PostStatus.POST_NOT_FOUND)

        if (!postPermissionPolicy.getPostPermission(post, userId).canDelete) {
            throw ApiException(resolvePermissionDeniedStatus(post, userId))
        }

        post.thumbnailImage = null
        attachmentService.deleteAttachmentsByReference(postId, AttachmentReferenceType.POST)
        if (post.status == PostStatusEnum.PUBLISHED) {
            deletedPostRepository.save(postId, Instant.now())
        }
        postRepository.delete(post)
        notificationWriteService.deleteNotificationsByTargets(NotificationTargetType.POST, listOf(postId))

        val authorId = post.author.id!!
        val organizationId = post.organizationId
        if (organizationId != null && authorId != userId) {
            notificationWriteService.createPostDeletedByAdminNotification(
                actorUserId = userId,
                recipientUserId = authorId,
                organizationId = organizationId,
                postId = postId,
            )
        }
    }

    private fun completePublication(
        post: Post,
        previousStatus: PostStatusEnum?,
    ) {
        val wasPublishedBefore = previousStatus != null && previousStatus != PostStatusEnum.DRAFT
        if (post.status == PostStatusEnum.DRAFT || wasPublishedBefore) {
            return
        }

        if (previousStatus == PostStatusEnum.DRAFT) {
            postDraftSettingsRepository.deleteByPostId(post.id!!)
        }
        if (post.status == PostStatusEnum.PUBLISHED) {
            createFollowerPostNotification(post)
        }
    }

    private fun normalizeSubtitle(rawSubtitle: String?): String? = rawSubtitle?.trim()?.takeIf { it.isNotEmpty() }

    // 자기 글인데 거절됐다면 조직을 떠난 작성자이므로 남의 글 수정과 구분해 알려 준다.
    private fun resolvePermissionDeniedStatus(
        post: Post,
        userId: UUID,
    ): StatusIfs = if (post.author.id == userId) OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED else PostStatus.CANNOT_MODIFY_OTHERS_POST

    private fun resolveNewOrganizationId(
        post: Post,
        requestedId: UUID?,
        isPublishingDraft: Boolean,
        publisherId: UUID,
    ): UUID? {
        val authorId = post.author.id!!
        if (isPublishingDraft) {
            post.organizationId?.let { organizationMemberRepository.validateMember(it, authorId) }
        }
        if (requestedId == null || requestedId == post.organizationId) return null
        if (post.status != PostStatusEnum.DRAFT) {
            throw ApiException(PostStatus.CANNOT_CHANGE_ORGANIZATION)
        }
        if (!isPublishingDraft) return null

        validateOrganizationWriter(requestedId, publisherId)
        if (authorId != publisherId) {
            organizationMemberRepository.validateMember(requestedId, authorId)
        }
        return requestedId
    }

    // 공동 저자는 작성자가 맞팔로우하는 사람 중에서 고르므로 목록은 작성자만 바꾼다.
    // 이미 지정된 공동 저자는 그 뒤 팔로우를 끊거나 조직을 떠나도 목록을 다시 보낼 때 막지 않도록 새로 더하는 사용자만 검증한다.
    private fun replaceCoauthors(
        post: Post,
        requestedCoauthorIds: List<UUID>,
        editorId: UUID,
    ) {
        val postId = post.id!!
        val currentCoauthorIds = postCoauthorRepository.findCoauthorIdsByPostId(postId).toSet()
        if (requestedCoauthorIds.toSet() == currentCoauthorIds) {
            return
        }
        if (post.author.id != editorId) {
            throw ApiException(PostStatus.CANNOT_MODIFY_COAUTHORS)
        }

        val addedCoauthorIds = requestedCoauthorIds.filterNot { it in currentCoauthorIds }
        validateNewCoauthors(editorId, post.organizationId, addedCoauthorIds)
        postCoauthorRepository.deleteCoauthorsExcept(postId, requestedCoauthorIds)
        postCoauthorRepository.saveCoauthors(postId, addedCoauthorIds)
    }

    private fun validateNewCoauthors(
        authorId: UUID,
        organizationId: UUID?,
        coauthorIds: List<UUID>,
    ) {
        if (coauthorIds.isEmpty()) {
            return
        }
        if (authorId in coauthorIds) {
            throw ApiException(PostStatus.CANNOT_ADD_SELF_AS_COAUTHOR)
        }

        val mutualFollowUserIds = userFollowRepository.findMutualFollowUserIds(authorId).toSet()
        if (!mutualFollowUserIds.containsAll(coauthorIds)) {
            throw ApiException(PostStatus.COAUTHOR_NOT_MUTUAL_FOLLOW)
        }

        organizationId?.let { validateOrganizationCoauthors(it, coauthorIds) }
    }

    private fun validateOrganizationCoauthors(
        organizationId: UUID,
        coauthorIds: List<UUID>,
    ) {
        if (coauthorIds.any { organizationMemberRepository.findByOrganizationIdAndUserId(organizationId, it) == null }) {
            throw ApiException(PostStatus.COAUTHOR_NOT_ORGANIZATION_MEMBER)
        }
    }

    private fun findUserById(userId: UUID): User {
        return userRepository.findById(userId).orElseThrow {
            ApiException(UserStatus.ID_NOT_FOUND)
        }
    }

    private fun validateOrganizationWriter(
        organizationId: UUID,
        userId: UUID,
    ) {
        organizationRepository.getOrganization(organizationId)
        organizationMemberRepository.validateMember(organizationId, userId)
    }

    // 조직 글은 작성자 팔로워와 조직 팔로워 모두에게 알린다. 두 목록에 다 있는 사람은 한 번만 받고,
    // 조직을 팔로우한 작성자 본인은 받는 사람에서 뺀다.
    private fun createFollowerPostNotification(post: Post) {
        val authorId = post.author.id ?: return
        val authorFollowerIds = userFollowRepository.findFollowerIdsByFollowingId(authorId)
        val organizationId = post.organizationId
        val followerIds =
            if (organizationId == null) {
                authorFollowerIds
            } else {
                val organizationFollowerIds = organizationFollowRepository.findFollowerIdsByOrganizationId(organizationId)
                (authorFollowerIds + organizationFollowerIds).distinct() - authorId
            }
        if (followerIds.isEmpty()) {
            return
        }

        notificationWriteService.createFollowerPostNotification(
            actorUserId = authorId,
            recipientUserIds = followerIds,
            postId = post.id!!,
        )
    }

    // 옛 방식으로 임시 저장한 글은 설정이 없어 무엇을 뺐는지 알 수 없으므로 이 글에 묶인 첨부를 모두 고른다.
    private fun findDraftAttachmentIds(postId: UUID): List<UUID> {
        val lastSavedIds = postDraftSettingsRepository.findByPostId(postId)?.attachmentIds?.toSet()
        if (lastSavedIds?.isEmpty() == true) return emptyList()
        val claimedIds = attachmentService.getAttachmentIdsByReference(postId, AttachmentReferenceType.POST)
        return if (lastSavedIds == null) claimedIds else claimedIds.filter { it in lastSavedIds }
    }

    private fun filterAttachmentIdsIncludedInContent(
        attachmentIdsReferencedInContent: List<UUID>,
        requestedAttachmentIds: List<UUID>?,
    ): List<UUID> =
        requestedAttachmentIds
            .orEmpty()
            .distinct()
            .filter { attachmentId ->
                attachmentId in attachmentIdsReferencedInContent
            }

    private fun mergeAttachmentIds(
        attachmentIds: List<UUID>,
        thumbnailAttachmentId: UUID?,
    ): List<UUID> = (attachmentIds + listOfNotNull(thumbnailAttachmentId)).distinct()

    /**
     * 카테고리 경로를 파싱하여 해당 카테고리를 반환합니다.
     * 존재하지 않는 카테고리는 자동으로 생성되며, 동시성 제어를 위해 락을 사용합니다.
     *
     * @param categoryPath 카테고리 경로 (예: "java/spring")
     * @param author 글 작성자 (개인 글이면 카테고리 소유자)
     * @param organizationId 발행 대상 조직 ID (조직 글이면 카테고리 소유자, 개인 글이면 null)
     * @return 카테고리 엔티티 (경로가 없으면 null)
     */
    private fun resolveCategory(
        categoryPath: String?,
        author: User,
        organizationId: UUID?,
    ): Category? {
        if (categoryPath.isNullOrBlank()) {
            return null
        }

        val pathSegments = PostPublishValidator.validateCategoryDepth(categoryPath)

        if (pathSegments.isEmpty()) {
            return null
        }

        var totalPath = ""
        var parentCategory: Category? = null

        for ((index, curPathSegment) in pathSegments.withIndex()) {
            totalPath = if (totalPath.isEmpty()) curPathSegment else "$totalPath/$curPathSegment"

            // 카테고리 소유자가 사용자 또는 조직이므로 락 키에 소유자 유형을 넣어 category:{소유자 유형}:{소유자 ID}:{경로} 형식으로 맞춘다.
            val lockKey =
                if (organizationId == null) "category:USER:${author.id}:$totalPath" else "category:ORGANIZATION:$organizationId:$totalPath"
            parentCategory =
                distributedLock.withLockAndTransaction(lockKey) {
                    findCategory(totalPath, author, organizationId)
                        ?: categoryRepository.save(
                            Category(
                                user = author.takeIf { organizationId == null },
                                name = curPathSegment,
                                path = totalPath,
                                depth = index + 1,
                                parent = parentCategory,
                                organizationId = organizationId,
                            ),
                        )
                }
        }

        return parentCategory
    }

    private fun findCategory(
        path: String,
        author: User,
        organizationId: UUID?,
    ): Category? =
        if (organizationId == null) {
            categoryRepository.findByUserAndPath(author, path)
        } else {
            categoryRepository.findByOrganizationIdAndPath(organizationId, path)
        }

    private fun publisherIdOf(
        status: PostStatusEnum,
        userId: UUID,
    ): UUID? = userId.takeIf { status == PostStatusEnum.PUBLISHED }
}

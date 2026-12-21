package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.lock.DistributedLock
import com.techtaurant.mainserver.common.policy.TemporaryContentRetention
import com.techtaurant.mainserver.notification.application.NotificationWriteService
import com.techtaurant.mainserver.post.dto.CreatePostRequest
import com.techtaurant.mainserver.post.dto.PostListItemResponse
import com.techtaurant.mainserver.post.dto.PostResponse
import com.techtaurant.mainserver.post.dto.UpdatePostRequest
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.PostPeriod
import com.techtaurant.mainserver.post.entity.PostSortType
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostLikeLogRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostReadLogRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.user.application.UserBanService
import com.techtaurant.mainserver.user.application.UserProfileImageResolver
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.
// 생성자 shim에 타입 파라미터를 둔 것은 위치 인자 호출이 Java 생성자로 가게 하려는 것이다. 제네릭이 아닌 후보가 우선하므로 이름 붙인 인자 호출만 이 함수로 온다.

fun PostWithSortValue(
    post: Post,
    sortValue: Long,
): PostWithSortValue = PostWithSortValue.builder().post(post).sortValue(sortValue).build()

fun <T : CategoryRepository> CategoryReadService(categoryRepository: T): CategoryReadService = CategoryReadService(categoryRepository)

fun <T : PostRepository> PostDetailReadService(
    postRepository: T,
    postLikeLogRepository: PostLikeLogRepository,
    postReadLogRepository: PostReadLogRepository,
    attachmentService: AttachmentService,
    userProfileImageResolver: UserProfileImageResolver,
): PostDetailReadService =
    PostDetailReadService(
        postRepository,
        postLikeLogRepository,
        postReadLogRepository,
        attachmentService,
        userProfileImageResolver,
    )

fun <T : PostRepository> PostListReadService(
    postRepository: T,
    postMetadataReadService: PostMetadataReadService,
    postViewerStateReadService: PostViewerStateReadService,
    userProfileImageResolver: UserProfileImageResolver,
    expiredDraftCleanupService: ExpiredDraftCleanupService,
): PostListReadService =
    PostListReadService(
        postRepository,
        postMetadataReadService,
        postViewerStateReadService,
        userProfileImageResolver,
        expiredDraftCleanupService,
    )

fun <T : AttachmentService> PostMetadataReadService(
    attachmentService: T,
    postThumbnailResolver: PostThumbnailResolver,
    defaultThumbnailUrl: String,
    baseUrl: String,
): PostMetadataReadService = PostMetadataReadService(attachmentService, postThumbnailResolver, defaultThumbnailUrl, baseUrl)

fun <T : PostRepository> PostViewerStateReadService(
    postRepository: T,
    postReadLogRepository: PostReadLogRepository,
    postLikeLogRepository: PostLikeLogRepository,
    userBanService: UserBanService,
): PostViewerStateReadService = PostViewerStateReadService(postRepository, postReadLogRepository, postLikeLogRepository, userBanService)

fun <T : PostRepository> PostWriteService(
    postRepository: T,
    categoryRepository: CategoryRepository,
    tagWriteService: TagWriteService,
    userRepository: UserRepository,
    userFollowRepository: UserFollowRepository,
    distributedLock: DistributedLock,
    attachmentService: AttachmentService,
    notificationWriteService: NotificationWriteService,
): PostWriteService =
    PostWriteService(
        postRepository,
        categoryRepository,
        tagWriteService,
        userRepository,
        userFollowRepository,
        distributedLock,
        attachmentService,
        notificationWriteService,
    )

fun <T : ExpiredDraftCleanupService> TemporaryContentCleanupScheduler(
    expiredDraftCleanupService: T,
    attachmentService: AttachmentService,
    temporaryContentRetention: TemporaryContentRetention,
): TemporaryContentCleanupScheduler =
    TemporaryContentCleanupScheduler(expiredDraftCleanupService, attachmentService, temporaryContentRetention)

fun ExpiredDraftCleanupService.deleteExpiredDrafts(
    limit: Int,
    authorId: UUID?,
): Int = this.deleteExpiredDrafts(limit, authorId)

// Kotlin 선언에 있던 기본값이다. main은 인자를 모두 주거나 tagIds·keyword만 생략해 부르므로 Java에는 그 두 모양만 있고, 나머지 생략 모양은 테스트만 쓴다.
fun PostListReadService.getPosts(
    cursor: String?,
    size: Int,
    period: PostPeriod = PostPeriod.ALL,
    sortType: PostSortType = PostSortType.LATEST,
    currentUserId: UUID? = null,
    authorId: UUID? = null,
    categoryId: UUID? = null,
    tagIds: List<UUID>? = null,
    keyword: String? = null,
): CursorPageResponse<PostListItemResponse> =
    this.getPosts(cursor, size, period, sortType, currentUserId, authorId, categoryId, tagIds, keyword)

fun PostWriteService.createPost(
    userId: UUID,
    request: CreatePostRequest,
): PostResponse = this.createPost(userId, request)

fun PostWriteService.updatePost(
    postId: UUID,
    request: UpdatePostRequest,
    userId: UUID,
): PostResponse = this.updatePost(postId, request, userId)

fun PostWriteService.deletePost(
    postId: UUID,
    userId: UUID,
) = this.deletePost(postId, userId)

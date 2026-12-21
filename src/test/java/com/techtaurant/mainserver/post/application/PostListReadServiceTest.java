package com.techtaurant.mainserver.post.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.post.dto.PostCursor;
import com.techtaurant.mainserver.post.dto.PostListItemResponse;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostPeriod;
import com.techtaurant.mainserver.post.entity.PostReadLog;
import com.techtaurant.mainserver.post.entity.PostSortType;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.PostLikeLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostReadLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.application.UserBanService;
import com.techtaurant.mainserver.user.application.UserProfileImageResolver;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class PostListReadServiceTest {
    private final PostRepository postRepository = strictMock(PostRepository.class);
    private final PostReadLogRepository postReadLogRepository = strictMock(PostReadLogRepository.class);
    private final PostLikeLogRepository postLikeLogRepository = strictMock(PostLikeLogRepository.class);
    private final AttachmentService attachmentService = strictMock(AttachmentService.class);
    private final UserBanService userBanService = strictMock(UserBanService.class);
    private final ExpiredDraftCleanupService expiredDraftCleanupService = strictMock(ExpiredDraftCleanupService.class);
    private final String defaultThumbnailUrl = "/static/images/post-thumbnail.png";
    private final String baseUrl = "http://localhost:8080";
    private final UserProfileImageResolver userProfileImageResolver = new UserProfileImageResolver(
            attachmentService, "/static/images/user-thumbnail.png", "http://localhost:8080");
    private final PostMetadataReadService postMetadataReadService =
            new PostMetadataReadService(attachmentService, new PostThumbnailResolver(), defaultThumbnailUrl, baseUrl);
    private final PostViewerStateReadService postViewerStateReadService = new PostViewerStateReadService(
            postRepository, postReadLogRepository, postLikeLogRepository, userBanService);

    private final PostListReadService postListReadService = createPostListReadService();

    private PostListReadService createPostListReadService() {
        return new PostListReadService(
                postRepository,
                postMetadataReadService,
                postViewerStateReadService,
                userProfileImageResolver,
                expiredDraftCleanupService);
    }

    private User testUser;
    private User otherUser;

    @BeforeEach
    void setUp() {
        testUser = User.builder()
                .name("테스트 사용자")
                .email("test@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("test-id")
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.jpg")
                .build();
        testUser.setId(UUID.randomUUID());

        otherUser = User.builder()
                .name("다른 사용자")
                .email("other@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("other-id")
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/other-profile.jpg")
                .build();
        otherUser.setId(UUID.randomUUID());
    }

    private Post createPost(User author) {
        return createPost(author, PostStatusEnum.PUBLISHED, null, null);
    }

    private Post createPost(User author, PostStatusEnum status, UUID thumbnailImage, Category category) {
        Post post = Post.builder()
                .title("테스트 게시물")
                .content("테스트 내용")
                .author(author)
                .thumbnailImage(thumbnailImage)
                .category(category)
                .status(status)
                .build();
        post.setId(UUID.randomUUID());
        return post;
    }

    private List<PostWithSortValue> withSortValues(List<Post> posts) {
        return withSortValues(posts, post -> post.getUpdatedAt().toEpochMilli());
    }

    private List<PostWithSortValue> withSortValues(List<Post> posts, Function<Post, Long> sortValueResolver) {
        return posts.stream()
                .map(post -> PostWithSortValue.builder()
                        .post(post)
                        .sortValue(sortValueResolver.apply(post))
                        .build())
                .toList();
    }

    private Attachment createAttachment(UUID postId, String objectKey, Instant createdAt) {
        Attachment attachment = Attachment.builder()
                .referenceId(postId)
                .referenceType(AttachmentReferenceType.POST)
                .objectKey(objectKey)
                .status(AttachmentStatus.CONFIRMED)
                .originalFileName("thumbnail.jpg")
                .contentType("image/jpeg")
                .fileSize(1024L)
                .build();
        attachment.setId(UUID.randomUUID());
        attachment.setCreatedAt(createdAt);
        return attachment;
    }

    private Attachment createUserProfileAttachment(UUID userId, UUID attachmentId) {
        Attachment attachment = Attachment.builder()
                .referenceId(userId)
                .referenceType(AttachmentReferenceType.USER)
                .objectKey("users/" + userId + "/" + attachmentId + "/profile.png")
                .status(AttachmentStatus.CONFIRMED)
                .originalFileName("profile.png")
                .contentType("image/png")
                .fileSize(1024L)
                .build();
        attachment.setId(attachmentId);
        return attachment;
    }

    private Category createCategory(User user, String name, String path, int depth, Category parent) {
        Category category = Category.builder()
                .user(user)
                .name(name)
                .path(path)
                .depth(depth)
                .parent(parent)
                .build();
        category.setId(UUID.randomUUID());
        return category;
    }

    // Kotlin의 single()처럼 원소가 정확히 하나일 때만 그 원소를 돌려주고, 아니면 같은 종류의 예외를 던진다.
    private static <T> T singleElement(List<T> elements) {
        if (elements.isEmpty()) {
            throw new NoSuchElementException("List is empty.");
        }
        if (elements.size() > 1) {
            throw new IllegalArgumentException("List has more than one element.");
        }
        return elements.get(0);
    }

    @Nested
    @DisplayName("getPosts")
    class GetPosts {
        @BeforeEach
        void setUp() {
            doReturn(Collections.emptyMap())
                    .when(attachmentService)
                    .getConfirmedAttachmentsByReferenceIds(any(), eq(AttachmentReferenceType.POST));
            doReturn(Collections.emptyMap())
                    .when(attachmentService)
                    .getConfirmedAttachmentsByReferenceIds(any(), eq(AttachmentReferenceType.USER));
            doReturn(Collections.emptyMap())
                    .when(attachmentService)
                    .generatePresignedDownloadUrlMapByAttachments(Collections.emptyList());
            doReturn(Collections.emptyList()).when(postReadLogRepository).findByUserIdAndPostIdIn(any(), any());
            doReturn(Collections.emptyList()).when(postLikeLogRepository).findByUserIdAndPostIdIn(any(), any());
            doReturn(Collections.emptySet()).when(userBanService).getBannedUserIds(any());
        }

        @Test
        @DisplayName("로그인 사용자 조회 시 visibleToUserId에 현재 사용자 ID를 전달한다")
        void getPosts_loggedInUser_passesVisibleToUserId() {
            // given
            List<Post> posts = List.of(createPost(testUser));
            doReturn(withSortValues(posts))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            null,
                            null,
                            null,
                            Objects.requireNonNull(testUser.getId()),
                            null,
                            Objects.requireNonNull(testUser.getId()),
                            null);
            doReturn(Collections.emptyList())
                    .when(postReadLogRepository)
                    .findByUserIdAndPostIdIn(eq(Objects.requireNonNull(testUser.getId())), any());

            // when
            postListReadService.getPosts(
                    null,
                    20,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    Objects.requireNonNull(testUser.getId()),
                    null,
                    null);

            // then
            verify(postRepository, atLeastOnce())
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            null,
                            null,
                            null,
                            Objects.requireNonNull(testUser.getId()),
                            null,
                            Objects.requireNonNull(testUser.getId()),
                            null);
        }

        @Test
        @DisplayName("비로그인 사용자 조회 시 visibleToUserId에 null을 전달한다")
        void getPosts_anonymousUser_passesNullVisibleToUserId() {
            // given
            List<Post> posts = List.of(createPost(otherUser));
            doReturn(withSortValues(posts))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null, 21, PostPeriod.ALL, PostSortType.LATEST, null, null, null, null, null, null, null);

            // when
            postListReadService.getPosts(null, 20, PostPeriod.ALL, PostSortType.LATEST, null, null, null);

            // then
            verify(postRepository, atLeastOnce())
                    .findPostsWithConditions(
                            null, 21, PostPeriod.ALL, PostSortType.LATEST, null, null, null, null, null, null, null);
        }

        @Test
        @DisplayName("태그 ID 필터 전달 시 중복 제거된 UUID 목록으로 Repository를 호출한다")
        void getPosts_withTagIds_passesDistinctTagIds() {
            // given
            List<Post> posts = List.of(createPost(otherUser));
            UUID firstTagId = UUID.randomUUID();
            UUID secondTagId = UUID.randomUUID();
            doReturn(withSortValues(posts))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            null,
                            null,
                            null,
                            null,
                            List.of(firstTagId, secondTagId),
                            null,
                            null);

            // when
            postListReadService.getPosts(
                    null,
                    20,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    null,
                    null,
                    null,
                    List.of(firstTagId, secondTagId, firstTagId),
                    null);

            // then
            verify(postRepository, atLeastOnce())
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            null,
                            null,
                            null,
                            null,
                            List.of(firstTagId, secondTagId),
                            null,
                            null);
        }

        @Test
        @DisplayName("썸네일 지정이 없으면 업로드 순서가 아니라 본문에 먼저 등장한 첨부의 presigned URL을 반환한다")
        void getPosts_withoutThumbnailImage_returnsFirstAttachmentReferencedInContent() {
            // given
            Post post = createPost(otherUser);
            Attachment firstAttachment = createAttachment(
                    Objects.requireNonNull(post.getId()),
                    "posts/" + post.getId() + "/uuid-1/first.jpg",
                    Instant.ofEpochMilli(1_000L));
            Attachment laterAttachment = createAttachment(
                    Objects.requireNonNull(post.getId()),
                    "posts/" + post.getId() + "/uuid-2/later.jpg",
                    Instant.ofEpochMilli(2_000L));
            post.setContent(
                    "<img src=\"" + laterAttachment.getId() + "\" /><img src=\"" + firstAttachment.getId() + "\" />");
            doReturn(withSortValues(List.of(post)))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null, 21, PostPeriod.ALL, PostSortType.LATEST, null, null, null, null, null, null, null);
            doReturn(Map.of(Objects.requireNonNull(post.getId()), List.of(laterAttachment, firstAttachment)))
                    .when(attachmentService)
                    .getConfirmedAttachmentsByReferenceIds(
                            List.of(Objects.requireNonNull(post.getId())), AttachmentReferenceType.POST);
            Map<UUID, String> presignedUrlByAttachmentId = new LinkedHashMap<>();
            presignedUrlByAttachmentId.put(
                    Objects.requireNonNull(laterAttachment.getId()), "https://cdn.example.com/later.jpg");
            presignedUrlByAttachmentId.put(
                    Objects.requireNonNull(firstAttachment.getId()), "https://cdn.example.com/first.jpg");
            doReturn(presignedUrlByAttachmentId)
                    .when(attachmentService)
                    .generatePresignedDownloadUrlMapByAttachments(List.of(laterAttachment, firstAttachment));

            // when
            CursorPageResponse<PostListItemResponse> result =
                    postListReadService.getPosts(null, 20, PostPeriod.ALL, PostSortType.LATEST, null, null, null);

            // then
            assertThat(singleElement(result.getContent()).getThumbnailUrl())
                    .isEqualTo("https://cdn.example.com/later.jpg");
        }

        @Test
        @DisplayName("게시물에 thumbnailImage가 있으면 attachment fallback 없이 해당 값을 사용한다")
        void getPosts_withThumbnailImage_usesThumbnailImageFirst() {
            // given
            UUID thumbnailAttachmentId = UUID.randomUUID();
            Post post = createPost(otherUser, PostStatusEnum.PUBLISHED, thumbnailAttachmentId, null);
            Attachment thumbnailAttachment = createAttachment(
                    Objects.requireNonNull(post.getId()),
                    "posts/thumbnail-object-key.jpg",
                    Instant.ofEpochMilli(1_000L));
            thumbnailAttachment.setId(thumbnailAttachmentId);
            Attachment otherAttachment = createAttachment(
                    Objects.requireNonNull(post.getId()), "posts/other-object-key.jpg", Instant.ofEpochMilli(2_000L));
            doReturn(withSortValues(List.of(post)))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null, 21, PostPeriod.ALL, PostSortType.LATEST, null, null, null, null, null, null, null);
            doReturn(Map.of(Objects.requireNonNull(post.getId()), List.of(otherAttachment, thumbnailAttachment)))
                    .when(attachmentService)
                    .getConfirmedAttachmentsByReferenceIds(
                            List.of(Objects.requireNonNull(post.getId())), AttachmentReferenceType.POST);
            Map<UUID, String> presignedUrlByAttachmentId = new LinkedHashMap<>();
            presignedUrlByAttachmentId.put(
                    Objects.requireNonNull(otherAttachment.getId()), "https://cdn.example.com/other.jpg");
            presignedUrlByAttachmentId.put(thumbnailAttachmentId, "https://cdn.example.com/thumbnail.jpg");
            doReturn(presignedUrlByAttachmentId)
                    .when(attachmentService)
                    .generatePresignedDownloadUrlMapByAttachments(List.of(otherAttachment, thumbnailAttachment));

            // when
            CursorPageResponse<PostListItemResponse> result =
                    postListReadService.getPosts(null, 20, PostPeriod.ALL, PostSortType.LATEST, null, null, null);

            // then
            assertThat(singleElement(result.getContent()).getThumbnailUrl())
                    .isEqualTo("https://cdn.example.com/thumbnail.jpg");
        }
    }

    @Nested
    @DisplayName("getPosts (authorId 필터)")
    class GetPostsWithAuthorId {
        @BeforeEach
        void setUp() {
            doReturn(Collections.emptyMap())
                    .when(attachmentService)
                    .getConfirmedAttachmentsByReferenceIds(any(), eq(AttachmentReferenceType.POST));
            doReturn(Collections.emptyMap())
                    .when(attachmentService)
                    .getConfirmedAttachmentsByReferenceIds(any(), eq(AttachmentReferenceType.USER));
            doReturn(Collections.emptyMap())
                    .when(attachmentService)
                    .generatePresignedDownloadUrlMapByAttachments(Collections.emptyList());
            doReturn(Collections.emptyList()).when(postReadLogRepository).findByUserIdAndPostIdIn(any(), any());
            doReturn(Collections.emptyList()).when(postLikeLogRepository).findByUserIdAndPostIdIn(any(), any());
            doReturn(Collections.emptySet()).when(userBanService).getBannedUserIds(any());
        }

        @Test
        @DisplayName("본인 조회 시 DRAFT를 제외한 공개 가능 상태만 Repository에 전달한다")
        void getPosts_ownPosts_excludesDraftStatus() {
            // given
            List<Post> posts = List.of(createPost(testUser));
            doReturn(withSortValues(posts))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            Objects.requireNonNull(testUser.getId()),
                            List.of(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE),
                            null,
                            null,
                            null,
                            Objects.requireNonNull(testUser.getId()),
                            null);
            doReturn(Collections.emptyList())
                    .when(postReadLogRepository)
                    .findByUserIdAndPostIdIn(eq(Objects.requireNonNull(testUser.getId())), any());

            // when
            postListReadService.getPosts(
                    null,
                    20,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    Objects.requireNonNull(testUser.getId()),
                    Objects.requireNonNull(testUser.getId()),
                    null);

            // then
            verify(postRepository, atLeastOnce())
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            Objects.requireNonNull(testUser.getId()),
                            List.of(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE),
                            null,
                            null,
                            null,
                            Objects.requireNonNull(testUser.getId()),
                            null);
        }

        @Test
        @DisplayName("본인 조회 시 Repository 상태 필터에 DRAFT가 포함되지 않는다")
        void getPosts_ownPosts_doesNotPassDraftStatus() {
            // given
            List<Post> posts = List.of(createPost(testUser, PostStatusEnum.PRIVATE, null, null));
            doReturn(withSortValues(posts))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            Objects.requireNonNull(testUser.getId()),
                            List.of(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE),
                            null,
                            null,
                            null,
                            Objects.requireNonNull(testUser.getId()),
                            null);
            doReturn(Collections.emptyList())
                    .when(postReadLogRepository)
                    .findByUserIdAndPostIdIn(eq(Objects.requireNonNull(testUser.getId())), any());

            // when
            postListReadService.getPosts(
                    null,
                    20,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    Objects.requireNonNull(testUser.getId()),
                    Objects.requireNonNull(testUser.getId()),
                    null);

            // then
            verify(postRepository, never())
                    .findPostsWithConditions(
                            any(),
                            anyInt(),
                            any(),
                            any(),
                            eq(Objects.requireNonNull(testUser.getId())),
                            argThat(statuses -> statuses != null && statuses.contains(PostStatusEnum.DRAFT)),
                            any(),
                            isNull(),
                            any(),
                            any(),
                            isNull());
        }

        @Test
        @DisplayName("타인 조회 시 PUBLISHED만으로 Repository를 호출한다")
        void getPosts_otherUserPosts_queriesPublishedOnly() {
            // given
            List<Post> posts = List.of(createPost(otherUser));
            doReturn(withSortValues(posts))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            Objects.requireNonNull(otherUser.getId()),
                            List.of(PostStatusEnum.PUBLISHED),
                            null,
                            null,
                            null,
                            Objects.requireNonNull(testUser.getId()),
                            null);
            doReturn(Collections.emptyList())
                    .when(postReadLogRepository)
                    .findByUserIdAndPostIdIn(eq(Objects.requireNonNull(testUser.getId())), any());

            // when
            postListReadService.getPosts(
                    null,
                    20,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    Objects.requireNonNull(testUser.getId()),
                    Objects.requireNonNull(otherUser.getId()),
                    null);

            // then
            verify(postRepository, atLeastOnce())
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            Objects.requireNonNull(otherUser.getId()),
                            List.of(PostStatusEnum.PUBLISHED),
                            null,
                            null,
                            null,
                            Objects.requireNonNull(testUser.getId()),
                            null);
        }

        @Test
        @DisplayName("비로그인 사용자 조회 시 PUBLISHED만으로 Repository를 호출하고 isRead는 항상 false이다")
        void getPosts_anonymousUser_queriesPublishedOnly() {
            // given
            List<Post> posts = List.of(createPost(otherUser));
            doReturn(withSortValues(posts))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            Objects.requireNonNull(otherUser.getId()),
                            List.of(PostStatusEnum.PUBLISHED),
                            null,
                            null,
                            null,
                            null,
                            null);

            // when
            CursorPageResponse<PostListItemResponse> result = postListReadService.getPosts(
                    null,
                    20,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    null,
                    Objects.requireNonNull(otherUser.getId()),
                    null);

            // then
            verify(postRepository, atLeastOnce())
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            Objects.requireNonNull(otherUser.getId()),
                            List.of(PostStatusEnum.PUBLISHED),
                            null,
                            null,
                            null,
                            null,
                            null);
            assertThat(result.getContent()).allSatisfy(postListItem -> assertThat(postListItem.getIsRead())
                    .isFalse());
        }

        @Test
        @DisplayName("잘못된 커서 전달 시 빈 응답을 반환한다")
        void getPosts_invalidCursor_returnsEmptyResponse() {
            // given & when
            CursorPageResponse<PostListItemResponse> result = postListReadService.getPosts(
                    "invalid-cursor-string",
                    20,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    Objects.requireNonNull(testUser.getId()),
                    Objects.requireNonNull(testUser.getId()),
                    null);

            // then
            assertThat(result.getContent()).isEmpty();
            assertThat(result.getNextCursor()).isNull();
            assertThat(result.getHasNext()).isFalse();
            assertThat(result.getSize()).isEqualTo(0);
        }

        @Test
        @DisplayName("다음 페이지가 있으면 hasNext가 true이고 nextCursor가 반환된다")
        void getPosts_hasMorePosts_returnsHasNextTrue() {
            // given
            List<Post> posts = IntStream.rangeClosed(1, 3)
                    .mapToObj(index -> createPost(testUser))
                    .toList();
            doReturn(withSortValues(posts))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null,
                            3,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            Objects.requireNonNull(testUser.getId()),
                            List.of(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE),
                            null,
                            null,
                            null,
                            Objects.requireNonNull(testUser.getId()),
                            null);
            doReturn(Collections.emptyList())
                    .when(postReadLogRepository)
                    .findByUserIdAndPostIdIn(eq(Objects.requireNonNull(testUser.getId())), any());

            // when
            CursorPageResponse<PostListItemResponse> result = postListReadService.getPosts(
                    null,
                    2,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    Objects.requireNonNull(testUser.getId()),
                    Objects.requireNonNull(testUser.getId()),
                    null);

            // then
            assertThat(result.getHasNext()).isTrue();
            assertThat(result.getNextCursor()).isNotNull();
            assertThat(result.getContent()).hasSize(2);
        }

        @Test
        @DisplayName("기간 랭킹 nextCursor는 전체 누적값이 아니라 기간 내 일별 집계 합계를 담는다")
        void getPosts_periodRankingNextCursor_usesDailyStatsSortValue() {
            // given
            List<Post> posts = IntStream.rangeClosed(1, 3)
                    .mapToObj(index -> createPost(testUser))
                    .toList();
            Post lastContentPost = posts.get(1);
            lastContentPost.setCommentCount(100L);
            doReturn(withSortValues(posts, post -> Objects.equals(post.getId(), lastContentPost.getId()) ? 5L : 10L))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null,
                            3,
                            PostPeriod.MONTH,
                            PostSortType.COMMENT,
                            Objects.requireNonNull(testUser.getId()),
                            List.of(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE),
                            null,
                            null,
                            null,
                            Objects.requireNonNull(testUser.getId()),
                            null);
            doReturn(Collections.emptyList())
                    .when(postReadLogRepository)
                    .findByUserIdAndPostIdIn(eq(Objects.requireNonNull(testUser.getId())), any());

            // when
            CursorPageResponse<PostListItemResponse> result = postListReadService.getPosts(
                    null,
                    2,
                    PostPeriod.MONTH,
                    PostSortType.COMMENT,
                    Objects.requireNonNull(testUser.getId()),
                    Objects.requireNonNull(testUser.getId()),
                    null);

            // then
            PostCursor decodedCursor = PostCursor.decode(Objects.requireNonNull(result.getNextCursor()));
            assertThat(decodedCursor == null ? null : decodedCursor.getSortValue())
                    .isEqualTo(5L);
        }

        @Test
        @DisplayName("다음 페이지가 없으면 hasNext가 false이고 nextCursor가 null이다")
        void getPosts_noMorePosts_returnsHasNextFalse() {
            // given
            List<Post> posts = List.of(createPost(testUser));
            doReturn(withSortValues(posts))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            Objects.requireNonNull(testUser.getId()),
                            List.of(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE),
                            null,
                            null,
                            null,
                            Objects.requireNonNull(testUser.getId()),
                            null);
            doReturn(Collections.emptyList())
                    .when(postReadLogRepository)
                    .findByUserIdAndPostIdIn(eq(Objects.requireNonNull(testUser.getId())), any());

            // when
            CursorPageResponse<PostListItemResponse> result = postListReadService.getPosts(
                    null,
                    20,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    Objects.requireNonNull(testUser.getId()),
                    Objects.requireNonNull(testUser.getId()),
                    null);

            // then
            assertThat(result.getHasNext()).isFalse();
            assertThat(result.getNextCursor()).isNull();
            assertThat(result.getContent()).hasSize(1);
        }

        @Test
        @DisplayName("로그인 사용자가 조회 시 읽음 기록이 반영된다")
        void getPosts_loggedInUser_appliesReadStatus() {
            // given
            Post post1 = createPost(otherUser);
            Post post2 = createPost(otherUser);
            List<Post> posts = List.of(post1, post2);
            PostReadLog readLog = PostReadLog.builder()
                    .postId(Objects.requireNonNull(post1.getId()))
                    .user(testUser)
                    .build();

            doReturn(withSortValues(posts))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            Objects.requireNonNull(otherUser.getId()),
                            List.of(PostStatusEnum.PUBLISHED),
                            null,
                            null,
                            null,
                            Objects.requireNonNull(testUser.getId()),
                            null);
            doReturn(List.of(readLog))
                    .when(postReadLogRepository)
                    .findByUserIdAndPostIdIn(eq(Objects.requireNonNull(testUser.getId())), any());

            // when
            CursorPageResponse<PostListItemResponse> result = postListReadService.getPosts(
                    null,
                    20,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    Objects.requireNonNull(testUser.getId()),
                    Objects.requireNonNull(otherUser.getId()),
                    null);

            // then
            Map<UUID, PostListItemResponse> responseMap = new LinkedHashMap<>();
            for (PostListItemResponse postListItem : result.getContent()) {
                responseMap.put(postListItem.getId(), postListItem);
            }
            assertThat(Objects.requireNonNull(responseMap.get(Objects.requireNonNull(post1.getId())))
                            .getIsRead())
                    .isTrue();
            assertThat(Objects.requireNonNull(responseMap.get(Objects.requireNonNull(post2.getId())))
                            .getIsRead())
                    .isFalse();
        }

        @Test
        @DisplayName("게시물 카테고리가 있으면 응답에 함께 포함된다")
        void getPosts_includesCategoryInResponse() {
            // given
            Category category = createCategory(otherUser, "Kotlin", "backend/kotlin", 2, null);
            List<Post> posts = List.of(createPost(otherUser, PostStatusEnum.PUBLISHED, null, category));
            doReturn(withSortValues(posts))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            Objects.requireNonNull(otherUser.getId()),
                            List.of(PostStatusEnum.PUBLISHED),
                            null,
                            null,
                            null,
                            null,
                            null);

            // when
            CursorPageResponse<PostListItemResponse> result = postListReadService.getPosts(
                    null,
                    20,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    null,
                    Objects.requireNonNull(otherUser.getId()),
                    null);

            // then
            PostListItemResponse response = singleElement(result.getContent());
            assertThat(response.getCategory()).isNotNull();
            assertThat(Objects.requireNonNull(response.getCategory()).getId()).isEqualTo(category.getId());
            assertThat(Objects.requireNonNull(response.getCategory()).getName()).isEqualTo(category.getName());
            assertThat(Objects.requireNonNull(response.getCategory()).getPath()).isEqualTo(category.getPath());
            assertThat(Objects.requireNonNull(response.getCategory()).getDepth())
                    .isEqualTo(category.getDepth());
        }

        @Test
        @DisplayName("서비스 프로필 이미지 attachment가 있으면 작성자 프로필 이미지에 presigned URL을 사용한다")
        void getPosts_serviceProfileImageAttachment_usesPresignedAuthorProfileImageUrl() {
            UUID attachmentId = UUID.randomUUID();
            otherUser.setServiceProfileImageAttachmentId(attachmentId);
            List<Post> posts = List.of(createPost(otherUser));
            Attachment profileAttachment =
                    createUserProfileAttachment(Objects.requireNonNull(otherUser.getId()), attachmentId);

            doReturn(withSortValues(posts))
                    .when(postRepository)
                    .findPostsWithConditions(
                            null,
                            21,
                            PostPeriod.ALL,
                            PostSortType.LATEST,
                            Objects.requireNonNull(otherUser.getId()),
                            List.of(PostStatusEnum.PUBLISHED),
                            null,
                            null,
                            null,
                            null,
                            null);
            doReturn(Map.of(Objects.requireNonNull(otherUser.getId()), List.of(profileAttachment)))
                    .when(attachmentService)
                    .getConfirmedAttachmentsByReferenceIds(
                            List.of(Objects.requireNonNull(otherUser.getId())), AttachmentReferenceType.USER);
            doReturn(Map.of(attachmentId, "https://cdn.example.com/authors/other-user.png"))
                    .when(attachmentService)
                    .generatePresignedDownloadUrlMapByAttachments(List.of(profileAttachment));

            CursorPageResponse<PostListItemResponse> result = postListReadService.getPosts(
                    null,
                    20,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    null,
                    Objects.requireNonNull(otherUser.getId()),
                    null);

            assertThat(singleElement(result.getContent()).getAuthorProfileImageUrl())
                    .isEqualTo("https://cdn.example.com/authors/other-user.png");
        }
    }
}

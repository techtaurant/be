package com.techtaurant.mainserver.post.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.lock.DistributedLock;
import com.techtaurant.mainserver.notification.application.NotificationWriteService;
import com.techtaurant.mainserver.post.dto.CreatePostRequest;
import com.techtaurant.mainserver.post.dto.PostResponse;
import com.techtaurant.mainserver.post.dto.UpdatePostRequest;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 게시물 쓰기 경로의 입력 검증과 카테고리 경로 해석 분기를 검증한다.
 *
 * 첨부/썸네일 동작은 {@link PostWriteServiceAttachmentTest}, DB 반영 여부는
 * PostWriteServicePersistenceTest가 담당하고, 여기서는 상태별 필수값 규칙과
 * categoryPath 파싱 규칙만 다룬다.
 */
@DisplayName("게시물 쓰기 검증 단위 테스트")
class PostWriteServiceValidationTest {
    private final PostRepository postRepository = strictMock(PostRepository.class);
    private final CategoryRepository categoryRepository = strictMock(CategoryRepository.class);
    private final TagWriteService tagWriteService = strictMock(TagWriteService.class);
    private final UserRepository userRepository = strictMock(UserRepository.class);
    private final UserFollowRepository userFollowRepository = strictMock(UserFollowRepository.class);
    private final DistributedLock distributedLock = strictMock(DistributedLock.class);
    private final AttachmentService attachmentService = strictMock(AttachmentService.class);
    private final NotificationWriteService notificationWriteService = strictMock(NotificationWriteService.class);

    private final PostWriteService postWriteService = new PostWriteService(
            postRepository,
            categoryRepository,
            tagWriteService,
            userRepository,
            userFollowRepository,
            distributedLock,
            attachmentService,
            notificationWriteService);

    private User author;

    @BeforeEach
    void setUp() {
        author = User.builder()
                .name("작성자")
                .email("writer@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("writer-id")
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.jpg")
                .build();
        author.setId(UUID.randomUUID());

        doReturn(Optional.of(author)).when(userRepository).findById(Objects.requireNonNull(author.getId()));
        doReturn(Collections.emptyList())
                .when(userFollowRepository)
                .findFollowerIdsByFollowingId(Objects.requireNonNull(author.getId()));
        doReturn(Collections.emptySet()).when(tagWriteService).resolveTags(any());
        doNothing().when(attachmentService).claimTmpAttachments(any(), any(), any());
        doNothing().when(attachmentService).confirmAttachmentsByIds(any(), any(), any());
        doNothing().when(attachmentService).deleteOrphanedAttachmentsByIds(any(), any(), any());
        doAnswer(invocation -> postRepository.findPostByIdWithAuthor(invocation.getArgument(0)))
                .when(postRepository)
                .findPostByIdWithAuthorForUpdate(any());
        doAnswer(invocation -> {
                    Post post = invocation.getArgument(0);
                    if (post.getId() == null) {
                        post.setId(UUID.randomUUID());
                    }
                    return post;
                })
                .when(postRepository)
                .save(any());
        doReturn(Instant.now()).when(postRepository).updateThumbnailImage(any(), any());
        doAnswer(invocation -> invocation.<Supplier<Category>>getArgument(1).get())
                .when(distributedLock)
                .withLockAndTransaction(any(), any());
    }

    @Nested
    @DisplayName("작성자 검증")
    class AuthorValidation {
        @Test
        @DisplayName("존재하지 않는 사용자가 작성하면 ID_NOT_FOUND로 실패한다")
        void createPost_withUnknownUser_throwsIdNotFound() {
            // given
            UUID unknownUserId = UUID.randomUUID();
            doReturn(Optional.empty()).when(userRepository).findById(unknownUserId);

            // when & then
            assertThatThrownBy(() -> postWriteService.createPost(
                            unknownUserId,
                            CreatePostRequest.builder()
                                    .title("제목")
                                    .content("본문")
                                    .build()))
                    .isInstanceOf(ApiException.class)
                    .hasMessage(UserStatus.ID_NOT_FOUND.getDescription());
        }
    }

    @Nested
    @DisplayName("상태별 제목/본문 필수값")
    class RequiredFieldsByStatus {
        @Test
        @DisplayName("DRAFT는 제목과 본문이 비어 있으면 기본값을 채운다")
        void createPost_draftWithBlankFields_fillsDefaults() {
            // given
            CreatePostRequest request = CreatePostRequest.builder()
                    .title("  ")
                    .content("")
                    .status(PostStatusEnum.DRAFT)
                    .build();

            // when
            PostResponse response = postWriteService.createPost(Objects.requireNonNull(author.getId()), request);

            // then
            assertThat(response.getTitle()).isEqualTo("새 게시물");
            assertThat(response.getContent()).isEqualTo("Empty");
            verify(attachmentService, never()).confirmAttachmentsByIds(any(), any(), any());
        }

        @Test
        @DisplayName("DRAFT가 아니면 제목이 비어 있을 때 TITLE_REQUIRED로 실패한다")
        void createPost_publishedWithBlankTitle_throwsTitleRequired() {
            // given
            CreatePostRequest request = CreatePostRequest.builder()
                    .title("   ")
                    .content("본문")
                    .status(PostStatusEnum.PUBLISHED)
                    .build();

            // when & then
            assertThatThrownBy(() -> postWriteService.createPost(Objects.requireNonNull(author.getId()), request))
                    .isInstanceOf(ApiException.class)
                    .hasMessage(PostStatus.TITLE_REQUIRED.getDescription());
        }

        @Test
        @DisplayName("DRAFT가 아니면 본문이 비어 있을 때 CONTENT_REQUIRED로 실패한다")
        void createPost_publishedWithBlankContent_throwsContentRequired() {
            // given
            CreatePostRequest request = CreatePostRequest.builder()
                    .title("제목")
                    .content("   ")
                    .status(PostStatusEnum.PRIVATE)
                    .build();

            // when & then
            assertThatThrownBy(() -> postWriteService.createPost(Objects.requireNonNull(author.getId()), request))
                    .isInstanceOf(ApiException.class)
                    .hasMessage(PostStatus.CONTENT_REQUIRED.getDescription());
        }
    }

    @Nested
    @DisplayName("categoryPath 해석")
    class CategoryPathResolution {
        @Test
        @DisplayName("categoryPath가 없으면 카테고리를 조회하지 않고 null로 저장한다")
        void createPost_withoutCategoryPath_savesWithoutCategory() {
            // given
            AtomicReference<Post> savedPostReference = new AtomicReference<>();
            doAnswer(invocation -> {
                        Post post = invocation.getArgument(0);
                        if (post.getId() == null) {
                            post.setId(UUID.randomUUID());
                        }
                        savedPostReference.set(post);
                        return post;
                    })
                    .when(postRepository)
                    .save(any());

            // when
            postWriteService.createPost(
                    Objects.requireNonNull(author.getId()),
                    CreatePostRequest.builder().title("제목").content("본문").build());

            // then
            Post savedPost = savedPostReference.get();
            Category savedCategory = savedPost == null ? null : savedPost.getCategory();
            assertThat(savedCategory).isNull();
            verify(categoryRepository, never()).findByUserAndPath(any(), any());
        }

        @Test
        @DisplayName("구분자만 있는 categoryPath는 카테고리를 만들지 않는다")
        void createPost_withSeparatorOnlyCategoryPath_savesWithoutCategory() {
            // given
            AtomicReference<Post> savedPostReference = new AtomicReference<>();
            doAnswer(invocation -> {
                        Post post = invocation.getArgument(0);
                        if (post.getId() == null) {
                            post.setId(UUID.randomUUID());
                        }
                        savedPostReference.set(post);
                        return post;
                    })
                    .when(postRepository)
                    .save(any());

            // when
            postWriteService.createPost(
                    Objects.requireNonNull(author.getId()),
                    CreatePostRequest.builder()
                            .title("제목")
                            .content("본문")
                            .categoryPath("///")
                            .build());

            // then
            Post savedPost = savedPostReference.get();
            Category savedCategory = savedPost == null ? null : savedPost.getCategory();
            assertThat(savedCategory).isNull();
            verify(categoryRepository, never()).findByUserAndPath(any(), any());
        }

        @Test
        @DisplayName("최대 깊이를 넘는 categoryPath는 CATEGORY_DEPTH_EXCEEDED로 실패한다")
        void createPost_withTooDeepCategoryPath_throwsDepthExceeded() {
            // given
            CreatePostRequest request = CreatePostRequest.builder()
                    .title("제목")
                    .content("본문")
                    .categoryPath("a/b/c/d/e/f")
                    .build();

            // when & then
            assertThatThrownBy(() -> postWriteService.createPost(Objects.requireNonNull(author.getId()), request))
                    .isInstanceOf(ApiException.class)
                    .hasMessage(PostStatus.CATEGORY_DEPTH_EXCEEDED.getDescription());
        }

        @Test
        @DisplayName("없는 단계는 새로 만들고 있는 단계는 재사용하며 마지막 단계를 게시물에 연결한다")
        void createPost_withNestedCategoryPath_createsMissingLevelsOnly() {
            // given
            Category existingRoot = Category.builder()
                    .user(author)
                    .name("java")
                    .path("java")
                    .depth(1)
                    .build();
            existingRoot.setId(UUID.randomUUID());
            doReturn(existingRoot).when(categoryRepository).findByUserAndPath(author, "java");
            doReturn(null).when(categoryRepository).findByUserAndPath(author, "java/spring");
            doAnswer(invocation -> {
                        Category category = invocation.getArgument(0);
                        category.setId(UUID.randomUUID());
                        return category;
                    })
                    .when(categoryRepository)
                    .save(any());

            AtomicReference<Post> savedPostReference = new AtomicReference<>();
            doAnswer(invocation -> {
                        Post post = invocation.getArgument(0);
                        if (post.getId() == null) {
                            post.setId(UUID.randomUUID());
                        }
                        savedPostReference.set(post);
                        return post;
                    })
                    .when(postRepository)
                    .save(any());

            // when
            postWriteService.createPost(
                    Objects.requireNonNull(author.getId()),
                    CreatePostRequest.builder()
                            .title("제목")
                            .content("본문")
                            .categoryPath("java/spring")
                            .build());

            // then
            Post savedPost = savedPostReference.get();
            Category leafCategory = savedPost == null ? null : savedPost.getCategory();
            String leafCategoryPath = leafCategory == null ? null : leafCategory.getPath();
            String leafCategoryName = leafCategory == null ? null : leafCategory.getName();
            Integer leafCategoryDepth = leafCategory == null ? null : leafCategory.getDepth();
            Category leafCategoryParent = leafCategory == null ? null : leafCategory.getParent();
            assertThat(leafCategoryPath).isEqualTo("java/spring");
            assertThat(leafCategoryName).isEqualTo("spring");
            assertThat(leafCategoryDepth).isEqualTo(2);
            assertThat(leafCategoryParent).isEqualTo(existingRoot);
            verify(categoryRepository, times(1)).save(any());
        }
    }

    @Nested
    @DisplayName("updatePost 권한과 상태 전환")
    class UpdateValidation {
        @Test
        @DisplayName("없는 게시물을 수정하면 POST_NOT_FOUND로 실패한다")
        void updatePost_withUnknownPost_throwsPostNotFound() {
            // given
            UUID postId = UUID.randomUUID();
            doReturn(null).when(postRepository).findPostByIdWithAuthor(postId);

            // when & then
            assertThatThrownBy(() -> postWriteService.updatePost(
                            postId,
                            UpdatePostRequest.builder().title("제목").build(),
                            Objects.requireNonNull(author.getId())))
                    .isInstanceOf(ApiException.class)
                    .hasMessage(PostStatus.POST_NOT_FOUND.getDescription());
        }

        @Test
        @DisplayName("다른 사용자의 게시물을 수정하면 CANNOT_MODIFY_OTHERS_POST로 실패한다")
        void updatePost_withOtherAuthor_throwsCannotModifyOthersPost() {
            // given
            Post post = publishedPost();
            doReturn(post).when(postRepository).findPostByIdWithAuthor(Objects.requireNonNull(post.getId()));

            // when & then
            assertThatThrownBy(() -> postWriteService.updatePost(
                            Objects.requireNonNull(post.getId()),
                            UpdatePostRequest.builder().title("제목").build(),
                            UUID.randomUUID()))
                    .isInstanceOf(ApiException.class)
                    .hasMessage(PostStatus.CANNOT_MODIFY_OTHERS_POST.getDescription());
        }

        @Test
        @DisplayName("DRAFT 상태만 변경하면 생략한 썸네일과 첨부를 유지한다")
        void updatePost_toDraft_keepsOmittedThumbnailAndAttachments() {
            // given
            UUID thumbnailAttachmentId = UUID.randomUUID();
            Post post = publishedPost();
            post.setThumbnailImage(thumbnailAttachmentId);
            doReturn(post).when(postRepository).findPostByIdWithAuthor(Objects.requireNonNull(post.getId()));

            // when
            postWriteService.updatePost(
                    Objects.requireNonNull(post.getId()),
                    UpdatePostRequest.builder().status(PostStatusEnum.DRAFT).build(),
                    Objects.requireNonNull(author.getId()));

            // then
            assertThat(post.getStatus()).isEqualTo(PostStatusEnum.DRAFT);
            assertThat(post.getThumbnailImage()).isEqualTo(thumbnailAttachmentId);
            verify(attachmentService, never()).confirmAttachmentsByIds(any(), any(), any());
            verify(attachmentService, never()).deleteOrphanedAttachmentsByIds(any(), any(), any());
        }

        @Test
        @DisplayName("DRAFT에서 발행으로 전환할 때 제목이 비어 있으면 TITLE_REQUIRED로 실패한다")
        void updatePost_publishingBlankTitledDraft_throwsTitleRequired() {
            // given
            Post post = Post.builder()
                    .title("  ")
                    .content("본문")
                    .author(author)
                    .status(PostStatusEnum.DRAFT)
                    .build();
            post.setId(UUID.randomUUID());
            doReturn(post).when(postRepository).findPostByIdWithAuthor(Objects.requireNonNull(post.getId()));

            // when & then
            assertThatThrownBy(() -> postWriteService.updatePost(
                            Objects.requireNonNull(post.getId()),
                            UpdatePostRequest.builder()
                                    .status(PostStatusEnum.PUBLISHED)
                                    .build(),
                            Objects.requireNonNull(author.getId())))
                    .isInstanceOf(ApiException.class)
                    .hasMessage(PostStatus.TITLE_REQUIRED.getDescription());
        }

        @Test
        @DisplayName("DRAFT에서 발행으로 전환할 때 본문이 비어 있으면 CONTENT_REQUIRED로 실패한다")
        void updatePost_publishingBlankContentDraft_throwsContentRequired() {
            // given
            Post post = Post.builder()
                    .title("제목")
                    .content("   ")
                    .author(author)
                    .status(PostStatusEnum.DRAFT)
                    .build();
            post.setId(UUID.randomUUID());
            doReturn(post).when(postRepository).findPostByIdWithAuthor(Objects.requireNonNull(post.getId()));

            // when & then
            assertThatThrownBy(() -> postWriteService.updatePost(
                            Objects.requireNonNull(post.getId()),
                            UpdatePostRequest.builder()
                                    .status(PostStatusEnum.PUBLISHED)
                                    .build(),
                            Objects.requireNonNull(author.getId())))
                    .isInstanceOf(ApiException.class)
                    .hasMessage(PostStatus.CONTENT_REQUIRED.getDescription());
        }

        @Test
        @DisplayName("요청에 담긴 필드만 수정하고 나머지는 유지한다")
        void updatePost_withPartialRequest_updatesOnlyProvidedFields() {
            // given
            Post post = publishedPost();
            doReturn(post).when(postRepository).findPostByIdWithAuthor(Objects.requireNonNull(post.getId()));
            Category existingCategory = Category.builder()
                    .user(author)
                    .name("java")
                    .path("java")
                    .depth(1)
                    .build();
            existingCategory.setId(UUID.randomUUID());
            doReturn(existingCategory).when(categoryRepository).findByUserAndPath(author, "java");

            // when
            PostResponse response = postWriteService.updatePost(
                    Objects.requireNonNull(post.getId()),
                    UpdatePostRequest.builder()
                            .content("수정된 본문")
                            .categoryPath("java")
                            .tags(List.of("Spring"))
                            .build(),
                    Objects.requireNonNull(author.getId()));

            // then
            assertThat(response.getTitle()).isEqualTo("원본 제목");
            assertThat(response.getContent()).isEqualTo("수정된 본문");
            assertThat(response.getCategoryPath()).isEqualTo("java");
            verify(tagWriteService, atLeastOnce()).resolveTags(List.of("spring"));
        }
    }

    @Nested
    @DisplayName("deletePost 권한")
    class DeleteValidation {
        @Test
        @DisplayName("없는 게시물을 삭제하면 POST_NOT_FOUND로 실패한다")
        void deletePost_withUnknownPost_throwsPostNotFound() {
            // given
            UUID postId = UUID.randomUUID();
            doReturn(null).when(postRepository).findPostByIdWithAuthorForUpdate(postId);

            // when & then
            assertThatThrownBy(() -> postWriteService.deletePost(postId, Objects.requireNonNull(author.getId())))
                    .isInstanceOf(ApiException.class)
                    .hasMessage(PostStatus.POST_NOT_FOUND.getDescription());
        }

        @Test
        @DisplayName("다른 사용자의 게시물을 삭제하면 CANNOT_MODIFY_OTHERS_POST로 실패하고 첨부를 지우지 않는다")
        void deletePost_withOtherAuthor_throwsAndKeepsAttachments() {
            // given
            Post post = publishedPost();
            doReturn(post).when(postRepository).findPostByIdWithAuthorForUpdate(Objects.requireNonNull(post.getId()));
            doNothing().when(attachmentService).deleteAttachmentsByReference(any(), any());

            // when & then
            assertThatThrownBy(
                            () -> postWriteService.deletePost(Objects.requireNonNull(post.getId()), UUID.randomUUID()))
                    .isInstanceOf(ApiException.class)
                    .hasMessage(PostStatus.CANNOT_MODIFY_OTHERS_POST.getDescription());
            verify(attachmentService, never()).deleteAttachmentsByReference(any(), any());
        }

        @Test
        @DisplayName("작성자가 삭제하면 썸네일 참조를 끊고 첨부와 게시물을 함께 지운다")
        void deletePost_withAuthor_clearsThumbnailAndDeletesAttachments() {
            // given
            Post post = publishedPost();
            post.setThumbnailImage(UUID.randomUUID());
            doReturn(post).when(postRepository).findPostByIdWithAuthorForUpdate(Objects.requireNonNull(post.getId()));
            doNothing().when(attachmentService).deleteAttachmentsByReference(any(), any());
            doNothing().when(postRepository).delete(post);

            // when
            postWriteService.deletePost(Objects.requireNonNull(post.getId()), Objects.requireNonNull(author.getId()));

            // then
            assertThat(post.getThumbnailImage()).isNull();
            verify(attachmentService, atLeastOnce())
                    .deleteAttachmentsByReference(Objects.requireNonNull(post.getId()), AttachmentReferenceType.POST);
            verify(postRepository, atLeastOnce()).delete(post);
        }
    }

    @Nested
    @DisplayName("팔로워 알림")
    class FollowerNotification {
        @Test
        @DisplayName("PUBLISHED로 생성하면 팔로워에게 알림을 보낸다")
        void createPost_published_notifiesFollowers() {
            // given
            List<UUID> followerIds = List.of(UUID.randomUUID(), UUID.randomUUID());
            doReturn(followerIds)
                    .when(userFollowRepository)
                    .findFollowerIdsByFollowingId(Objects.requireNonNull(author.getId()));
            doReturn(UUID.randomUUID())
                    .when(notificationWriteService)
                    .createFollowerPostNotification(any(), any(), any());

            // when
            PostResponse response = postWriteService.createPost(
                    Objects.requireNonNull(author.getId()),
                    CreatePostRequest.builder()
                            .title("제목")
                            .content("본문")
                            .status(PostStatusEnum.PUBLISHED)
                            .build());

            // then
            verify(notificationWriteService, atLeastOnce())
                    .createFollowerPostNotification(
                            Objects.requireNonNull(author.getId()), followerIds, response.getId());
        }

        @Test
        @DisplayName("PUBLISHED가 아니면 팔로워 알림을 보내지 않는다")
        void createPost_nonPublished_doesNotNotifyFollowers() {
            // given
            doReturn(UUID.randomUUID())
                    .when(notificationWriteService)
                    .createFollowerPostNotification(any(), any(), any());

            // when
            postWriteService.createPost(
                    Objects.requireNonNull(author.getId()),
                    CreatePostRequest.builder()
                            .title("제목")
                            .content("본문")
                            .status(PostStatusEnum.PRIVATE)
                            .build());

            // then
            verify(notificationWriteService, never()).createFollowerPostNotification(any(), any(), any());
        }
    }

    private Post publishedPost() {
        Post post = Post.builder()
                .title("원본 제목")
                .content("원본 본문")
                .author(author)
                .status(PostStatusEnum.PUBLISHED)
                .build();
        post.setId(UUID.randomUUID());
        return post;
    }
}

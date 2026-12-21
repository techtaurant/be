package com.techtaurant.mainserver.post.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.common.lock.DistributedLock;
import com.techtaurant.mainserver.notification.application.NotificationWriteService;
import com.techtaurant.mainserver.post.dto.CreatePostRequest;
import com.techtaurant.mainserver.post.dto.PostResponse;
import com.techtaurant.mainserver.post.dto.UpdatePostRequest;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class PostWriteServiceAttachmentTest {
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
        doNothing().when(attachmentService).deleteAttachmentsByReference(any(), any());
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
        doNothing().when(postRepository).delete(any());
        doReturn(Instant.now()).when(postRepository).updateThumbnailImage(any(), any());
    }

    @Nested
    @DisplayName("updatePost 동시성")
    class UpdatePostConcurrency {
        @Test
        @DisplayName("게시물 수정은 행 잠금 조회를 사용한다")
        void updatePost_existingPost_usesLockedLookup() {
            // given
            UUID postId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("기존 본문")
                    .author(author)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);
            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            // when
            PostResponse response = postWriteService.updatePost(
                    postId, UpdatePostRequest.builder().title("수정 제목").build(), Objects.requireNonNull(author.getId()));

            // then
            assertThat(response.getTitle()).isEqualTo("수정 제목");
            verify(postRepository, times(1)).findPostByIdWithAuthorForUpdate(postId);
        }
    }

    @Nested
    @DisplayName("createPost")
    class CreatePost {
        @Test
        @DisplayName("thumbnailAttachmentId를 지정하면 본문 첨부와 함께 confirm하고 thumbnailImage로 저장한다")
        void createPost_withThumbnailAttachmentId_savesThumbnailImage() {
            // given
            UUID attachmentId = UUID.randomUUID();
            UUID thumbnailAttachmentId = UUID.randomUUID();
            Instant thumbnailUpdatedAt = Instant.parse("2026-08-01T00:00:00Z");
            AtomicReference<Post> savedPostReference = new AtomicReference<>();
            CreatePostRequest request = CreatePostRequest.builder()
                    .title("게시물")
                    .content("<p>본문</p><img src=\"" + attachmentId + "\" />")
                    .attachmentIds(List.of(attachmentId))
                    .thumbnailAttachmentId(thumbnailAttachmentId)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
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
            doReturn(thumbnailUpdatedAt).when(postRepository).updateThumbnailImage(any(), any());
            // when
            PostResponse response = postWriteService.createPost(Objects.requireNonNull(author.getId()), request);

            // then
            verify(attachmentService, atLeastOnce())
                    .confirmAttachmentsByIds(
                            response.getId(),
                            AttachmentReferenceType.POST,
                            List.of(attachmentId, thumbnailAttachmentId));
            Post savedPost = savedPostReference.get();
            UUID savedThumbnailImage = savedPost == null ? null : savedPost.getThumbnailImage();
            assertThat(savedThumbnailImage).isEqualTo(thumbnailAttachmentId);
            assertThat(response.getUpdatedAt()).isEqualTo(thumbnailUpdatedAt);
        }

        @Test
        @DisplayName("DRAFT 생성 시 thumbnailAttachmentId는 확정 없이 썸네일로 저장한다")
        void createPost_draftWithThumbnailAttachmentId_savesThumbnailWithoutConfirm() {
            // given
            UUID thumbnailAttachmentId = UUID.randomUUID();
            AtomicReference<Post> savedPostReference = new AtomicReference<>();
            CreatePostRequest request = CreatePostRequest.builder()
                    .title("임시저장 게시물")
                    .content("본문")
                    .thumbnailAttachmentId(thumbnailAttachmentId)
                    .status(PostStatusEnum.DRAFT)
                    .build();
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
            postWriteService.createPost(Objects.requireNonNull(author.getId()), request);

            // then
            Post savedPost = savedPostReference.get();
            UUID savedThumbnailImage = savedPost == null ? null : savedPost.getThumbnailImage();
            assertThat(savedThumbnailImage).isEqualTo(thumbnailAttachmentId);
            verify(attachmentService, never()).confirmAttachmentsByIds(any(), any(), any());
        }

        @Test
        @DisplayName("발행 게시물 본문의 attachmentId를 확정하고 본문은 그대로 유지한다")
        void createPost_publishedPost_confirmsAttachmentIdsWithoutRewritingContent() {
            // given
            UUID attachmentId = UUID.randomUUID();
            CreatePostRequest request = CreatePostRequest.builder()
                    .title("게시물")
                    .content("<p>본문</p><img src=\"" + attachmentId + "\" />")
                    .attachmentIds(List.of(attachmentId))
                    .status(PostStatusEnum.PUBLISHED)
                    .build();

            // when
            PostResponse response = postWriteService.createPost(Objects.requireNonNull(author.getId()), request);

            // then
            verify(attachmentService, atLeastOnce())
                    .confirmAttachmentsByIds(response.getId(), AttachmentReferenceType.POST, List.of(attachmentId));
            assertThat(response.getContent()).contains(attachmentId.toString());
        }

        @Test
        @DisplayName("요청 attachmentIds에만 있고 본문에 없는 첨부는 확정하지 않는다")
        void createPost_requestAttachmentIdsOnly_doesNotConfirmMissingContentIds() {
            // given
            UUID attachmentId = UUID.randomUUID();
            CreatePostRequest request = CreatePostRequest.builder()
                    .title("게시물")
                    .content("<p>본문</p>")
                    .attachmentIds(List.of(attachmentId))
                    .status(PostStatusEnum.PUBLISHED)
                    .build();

            // when
            PostResponse response = postWriteService.createPost(Objects.requireNonNull(author.getId()), request);

            // then
            verify(attachmentService, atLeastOnce())
                    .confirmAttachmentsByIds(response.getId(), AttachmentReferenceType.POST, Collections.emptyList());
        }

        @Test
        @DisplayName("attachmentIds 없이 본문에 ID가 있어도 확정하지 않는다")
        void createPost_withoutRequestAttachmentIds_doesNotConfirmFromContentOnly() {
            // given
            UUID attachmentId = UUID.randomUUID();
            CreatePostRequest request = CreatePostRequest.builder()
                    .title("게시물")
                    .content("![이미지](" + attachmentId + ")")
                    .status(PostStatusEnum.PUBLISHED)
                    .build();

            // when
            PostResponse response = postWriteService.createPost(Objects.requireNonNull(author.getId()), request);

            // then
            verify(attachmentService, atLeastOnce())
                    .confirmAttachmentsByIds(response.getId(), AttachmentReferenceType.POST, Collections.emptyList());
            assertThat(response.getContent()).contains(attachmentId.toString());
        }
    }

    @Nested
    @DisplayName("updatePost")
    class UpdatePost {
        @Test
        @DisplayName("thumbnailAttachmentId가 없으면 기존 thumbnailImage를 우선 유지한다")
        void updatePost_withoutThumbnailAttachmentId_keepsCurrentThumbnailImage() {
            // given
            UUID postId = UUID.randomUUID();
            UUID currentThumbnailAttachmentId = UUID.randomUUID();
            UUID otherAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("기존 본문")
                    .author(author)
                    .thumbnailImage(currentThumbnailAttachmentId)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            UpdatePostRequest request = UpdatePostRequest.builder()
                    .content("<img src=\"" + currentThumbnailAttachmentId + "\" /><img src=\"" + otherAttachmentId
                            + "\" />")
                    .attachmentIds(List.of(currentThumbnailAttachmentId, otherAttachmentId))
                    .status(PostStatusEnum.PUBLISHED)
                    .build();

            // when
            postWriteService.updatePost(postId, request, Objects.requireNonNull(author.getId()));

            // then
            assertThat(post.getThumbnailImage()).isEqualTo(currentThumbnailAttachmentId);
            verify(attachmentService, atLeastOnce())
                    .deleteOrphanedAttachmentsByIds(
                            postId,
                            AttachmentReferenceType.POST,
                            List.of(currentThumbnailAttachmentId, otherAttachmentId));
        }

        @Test
        @DisplayName("thumbnailAttachmentId가 없으면 기존 thumbnailImage가 본문에서 빠져도 유지한다")
        void updatePost_withoutThumbnailAttachmentId_keepsCurrentThumbnailWhenRemovedFromContent() {
            // given
            UUID postId = UUID.randomUUID();
            UUID currentThumbnailAttachmentId = UUID.randomUUID();
            UUID remainingAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("기존 본문")
                    .author(author)
                    .thumbnailImage(currentThumbnailAttachmentId)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            UpdatePostRequest request = UpdatePostRequest.builder()
                    .content("<img src=\"" + remainingAttachmentId + "\" />")
                    .attachmentIds(List.of(remainingAttachmentId))
                    .status(PostStatusEnum.PUBLISHED)
                    .build();

            // when
            postWriteService.updatePost(postId, request, Objects.requireNonNull(author.getId()));

            // then
            assertThat(post.getThumbnailImage()).isEqualTo(currentThumbnailAttachmentId);
            verify(attachmentService, atLeastOnce())
                    .confirmAttachmentsByIds(postId, AttachmentReferenceType.POST, List.of(remainingAttachmentId));
            verify(attachmentService, atLeastOnce())
                    .deleteOrphanedAttachmentsByIds(
                            postId,
                            AttachmentReferenceType.POST,
                            List.of(remainingAttachmentId, currentThumbnailAttachmentId));
        }

        @Test
        @DisplayName("본문 첨부와 thumbnailAttachmentId를 함께 전달하면 한 번의 confirm으로 처리하고 유지한다")
        void updatePost_withAttachmentIdsAndThumbnailAttachmentId_confirmsInSingleCall() {
            // given
            UUID postId = UUID.randomUUID();
            UUID contentAttachmentId = UUID.randomUUID();
            UUID thumbnailAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("기존 본문")
                    .author(author)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            UpdatePostRequest request = UpdatePostRequest.builder()
                    .content("<img src=\"" + contentAttachmentId + "\" />")
                    .attachmentIds(List.of(contentAttachmentId))
                    .thumbnailAttachmentId(thumbnailAttachmentId)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();

            // when
            postWriteService.updatePost(postId, request, Objects.requireNonNull(author.getId()));

            // then
            // 나눠 호출하면 앞선 호출이 S3를 바꾼 뒤 뒤 호출의 검증이 실패할 수 있으므로 한 번에 넘긴다.
            verify(attachmentService, times(1))
                    .confirmAttachmentsByIds(
                            postId, AttachmentReferenceType.POST, List.of(contentAttachmentId, thumbnailAttachmentId));
            verify(attachmentService, atLeastOnce())
                    .deleteOrphanedAttachmentsByIds(
                            postId, AttachmentReferenceType.POST, List.of(contentAttachmentId, thumbnailAttachmentId));
            assertThat(post.getThumbnailImage()).isEqualTo(thumbnailAttachmentId);
        }

        @Test
        @DisplayName("요청으로 받은 attachmentId 목록 기준으로 orphan 첨부를 정리한다")
        void updatePost_attachmentIdsRequest_keepsRequestedAttachments() {
            // given
            UUID postId = UUID.randomUUID();
            UUID newAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("기존 본문")
                    .author(author)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            UpdatePostRequest request = UpdatePostRequest.builder()
                    .content("<img src=\"" + newAttachmentId + "\" />")
                    .attachmentIds(List.of(newAttachmentId))
                    .status(PostStatusEnum.PUBLISHED)
                    .build();

            // when
            PostResponse response =
                    postWriteService.updatePost(postId, request, Objects.requireNonNull(author.getId()));

            // then
            verify(attachmentService, atLeastOnce())
                    .confirmAttachmentsByIds(postId, AttachmentReferenceType.POST, List.of(newAttachmentId));
            verify(attachmentService, atLeastOnce())
                    .deleteOrphanedAttachmentsByIds(postId, AttachmentReferenceType.POST, List.of(newAttachmentId));
            assertThat(response.getContent()).contains(newAttachmentId.toString());
        }

        @Test
        @DisplayName("attachmentIds에서 빠져도 본문에 참조가 남아 있으면 기존 첨부를 유지한다")
        void updatePost_attachmentIdsOmittingReferencedAttachment_keepsItByContent() {
            // given
            UUID postId = UUID.randomUUID();
            UUID existingAttachmentId = UUID.randomUUID();
            UUID newAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("<img src=\"" + existingAttachmentId + "\" />")
                    .author(author)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            // when: 새로 추가한 첨부만 attachmentIds에 담고 기존 첨부는 본문에만 남긴다
            postWriteService.updatePost(
                    postId,
                    UpdatePostRequest.builder()
                            .content("<img src=\"" + existingAttachmentId + "\" /><img src=\"" + newAttachmentId
                                    + "\" />")
                            .attachmentIds(List.of(newAttachmentId))
                            .build(),
                    Objects.requireNonNull(author.getId()));

            // then
            verify(attachmentService, atLeastOnce())
                    .deleteOrphanedAttachmentsByIds(
                            postId, AttachmentReferenceType.POST, List.of(existingAttachmentId, newAttachmentId));
            verify(attachmentService, atLeastOnce())
                    .confirmAttachmentsByIds(postId, AttachmentReferenceType.POST, List.of(newAttachmentId));
        }

        @Test
        @DisplayName("attachmentIds로 보내도 본문에 참조가 없으면 확정하지 않고 유지 대상에서 제외한다")
        void updatePost_attachmentIdsAbsentFromContent_isNeitherConfirmedNorKept() {
            // given
            UUID postId = UUID.randomUUID();
            UUID unreferencedAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("기존 본문")
                    .author(author)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            // when
            postWriteService.updatePost(
                    postId,
                    UpdatePostRequest.builder()
                            .content("<p>첨부를 넣지 않은 본문</p>")
                            .attachmentIds(List.of(unreferencedAttachmentId))
                            .build(),
                    Objects.requireNonNull(author.getId()));

            // then
            verify(attachmentService, atLeastOnce())
                    .confirmAttachmentsByIds(postId, AttachmentReferenceType.POST, Collections.emptyList());
            verify(attachmentService, atLeastOnce())
                    .deleteOrphanedAttachmentsByIds(postId, AttachmentReferenceType.POST, Collections.emptyList());
        }

        @Test
        @DisplayName("본문에만 있고 attachmentIds가 없으면 확정하지 않은 채 유지 대상으로만 둔다")
        void updatePost_attachmentOnlyInContent_isKeptWithoutConfirm() {
            // given
            UUID postId = UUID.randomUUID();
            UUID unconfirmedAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("기존 본문")
                    .author(author)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            // when
            postWriteService.updatePost(
                    postId,
                    UpdatePostRequest.builder()
                            .content("<img src=\"" + unconfirmedAttachmentId + "\" />")
                            .build(),
                    Objects.requireNonNull(author.getId()));

            // then
            verify(attachmentService, never()).confirmAttachmentsByIds(any(), any(), any());
            verify(attachmentService, atLeastOnce())
                    .deleteOrphanedAttachmentsByIds(
                            postId, AttachmentReferenceType.POST, List.of(unconfirmedAttachmentId));
        }

        @Test
        @DisplayName("첨부 필드 없이 본문에서 참조를 제거하면 기존 본문 첨부를 삭제하고 썸네일은 유지한다")
        void updatePost_withoutAttachmentFields_removesUnreferencedBodyAttachmentAndKeepsThumbnail() {
            // given
            UUID postId = UUID.randomUUID();
            UUID currentBodyAttachmentId = UUID.randomUUID();
            UUID currentThumbnailAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("<img src=\"" + currentBodyAttachmentId + "\" />")
                    .author(author)
                    .thumbnailImage(currentThumbnailAttachmentId)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            UpdatePostRequest request = UpdatePostRequest.builder()
                    .content("<p>첨부 참조를 제거한 본문</p>")
                    .status(PostStatusEnum.PUBLISHED)
                    .build();

            // when
            PostResponse response =
                    postWriteService.updatePost(postId, request, Objects.requireNonNull(author.getId()));

            // then
            verify(attachmentService, never()).confirmAttachmentsByIds(any(), any(), any());
            verify(attachmentService, atLeastOnce())
                    .deleteOrphanedAttachmentsByIds(
                            postId, AttachmentReferenceType.POST, List.of(currentThumbnailAttachmentId));
            assertThat(response.getContent()).doesNotContain(currentBodyAttachmentId.toString());
            assertThat(post.getThumbnailImage()).isEqualTo(currentThumbnailAttachmentId);
        }

        @Test
        @DisplayName("첨부 필드 없이 본문 참조를 유지하면 기존 본문 첨부와 썸네일을 유지한다")
        void updatePost_withoutAttachmentFields_keepsReferencedBodyAttachmentAndThumbnail() {
            // given
            UUID postId = UUID.randomUUID();
            UUID currentBodyAttachmentId = UUID.randomUUID();
            UUID currentThumbnailAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("기존 본문")
                    .author(author)
                    .thumbnailImage(currentThumbnailAttachmentId)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            // when
            postWriteService.updatePost(
                    postId,
                    UpdatePostRequest.builder()
                            .content("<img src=\"" + currentBodyAttachmentId + "\" />")
                            .build(),
                    Objects.requireNonNull(author.getId()));

            // then
            verify(attachmentService, never()).confirmAttachmentsByIds(any(), any(), any());
            verify(attachmentService, atLeastOnce())
                    .deleteOrphanedAttachmentsByIds(
                            postId,
                            AttachmentReferenceType.POST,
                            List.of(currentBodyAttachmentId, currentThumbnailAttachmentId));
            assertThat(post.getThumbnailImage()).isEqualTo(currentThumbnailAttachmentId);
        }

        @Test
        @DisplayName("attachmentIds를 빈 목록으로 명시해도 생략한 썸네일은 유지한다")
        void updatePost_withEmptyAttachmentIds_keepsOmittedThumbnail() {
            // given
            UUID postId = UUID.randomUUID();
            UUID currentThumbnailAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("기존 본문")
                    .author(author)
                    .thumbnailImage(currentThumbnailAttachmentId)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            // when
            postWriteService.updatePost(
                    postId,
                    UpdatePostRequest.builder()
                            .attachmentIds(Collections.emptyList())
                            .build(),
                    Objects.requireNonNull(author.getId()));

            // then
            verify(attachmentService, atLeastOnce())
                    .deleteOrphanedAttachmentsByIds(
                            postId, AttachmentReferenceType.POST, List.of(currentThumbnailAttachmentId));
            assertThat(post.getThumbnailImage()).isEqualTo(currentThumbnailAttachmentId);
        }

        @Test
        @DisplayName("DRAFT 상태만 지정하면 생략한 첨부와 썸네일은 유지한다")
        void updatePost_withDraftStatusOnly_keepsOmittedAttachmentsAndThumbnail() {
            // given
            UUID postId = UUID.randomUUID();
            UUID currentThumbnailAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("기존 본문")
                    .author(author)
                    .thumbnailImage(currentThumbnailAttachmentId)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            // when
            postWriteService.updatePost(
                    postId,
                    UpdatePostRequest.builder().status(PostStatusEnum.DRAFT).build(),
                    Objects.requireNonNull(author.getId()));

            // then
            assertThat(post.getStatus()).isEqualTo(PostStatusEnum.DRAFT);
            assertThat(post.getThumbnailImage()).isEqualTo(currentThumbnailAttachmentId);
            verify(attachmentService, never()).confirmAttachmentsByIds(any(), any(), any());
            verify(attachmentService, never()).deleteOrphanedAttachmentsByIds(any(), any(), any());
        }

        @Test
        @DisplayName("DRAFT로 전환하면서 본문과 첨부를 전달하면 썸네일만 저장하고 첨부를 확정하거나 정리하지 않는다")
        void updatePost_toDraftWithAttachmentFields_savesThumbnailAndSkipsConfirmAndCleanup() {
            // given
            UUID postId = UUID.randomUUID();
            UUID newAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("기존 본문")
                    .author(author)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            // when
            postWriteService.updatePost(
                    postId,
                    UpdatePostRequest.builder()
                            .content("<img src=\"" + newAttachmentId + "\" />")
                            .attachmentIds(List.of(newAttachmentId))
                            .thumbnailAttachmentId(newAttachmentId)
                            .status(PostStatusEnum.DRAFT)
                            .build(),
                    Objects.requireNonNull(author.getId()));

            // then
            assertThat(post.getThumbnailImage()).isEqualTo(newAttachmentId);
            verify(attachmentService, never()).confirmAttachmentsByIds(any(), any(), any());
            verify(attachmentService, never()).deleteOrphanedAttachmentsByIds(any(), any(), any());
        }

        @Test
        @DisplayName("이미 DRAFT인 게시물은 첨부를 전달해도 확정하거나 정리하지 않는다")
        void updatePost_draftPostWithAttachmentFields_skipsAttachmentConfirmAndCleanup() {
            // given
            UUID postId = UUID.randomUUID();
            UUID newAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("기존 본문")
                    .author(author)
                    .status(PostStatusEnum.DRAFT)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            // when
            postWriteService.updatePost(
                    postId,
                    UpdatePostRequest.builder()
                            .content("<img src=\"" + newAttachmentId + "\" />")
                            .attachmentIds(List.of(newAttachmentId))
                            .build(),
                    Objects.requireNonNull(author.getId()));

            // then
            verify(attachmentService, never()).confirmAttachmentsByIds(any(), any(), any());
            verify(attachmentService, never()).deleteOrphanedAttachmentsByIds(any(), any(), any());
        }

        @Test
        @DisplayName("thumbnailAttachmentId만 지정하면 새 썸네일을 확정하고 본문 참조 첨부는 유지한 채 이전 썸네일을 정리한다")
        void updatePost_withOnlyThumbnailAttachmentId_replacesThumbnailAndKeepsReferencedAttachments() {
            // given
            UUID postId = UUID.randomUUID();
            UUID currentBodyAttachmentId = UUID.randomUUID();
            UUID previousThumbnailAttachmentId = UUID.randomUUID();
            UUID newThumbnailAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("<img src=\"" + currentBodyAttachmentId + "\" />")
                    .author(author)
                    .thumbnailImage(previousThumbnailAttachmentId)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            // when
            postWriteService.updatePost(
                    postId,
                    UpdatePostRequest.builder()
                            .thumbnailAttachmentId(newThumbnailAttachmentId)
                            .build(),
                    Objects.requireNonNull(author.getId()));

            // then
            verify(attachmentService, atLeastOnce())
                    .confirmAttachmentsByIds(postId, AttachmentReferenceType.POST, List.of(newThumbnailAttachmentId));
            verify(attachmentService, atLeastOnce())
                    .deleteOrphanedAttachmentsByIds(
                            postId,
                            AttachmentReferenceType.POST,
                            List.of(currentBodyAttachmentId, newThumbnailAttachmentId));
            assertThat(post.getThumbnailImage()).isEqualTo(newThumbnailAttachmentId);
        }

        @Test
        @DisplayName("썸네일을 본문에 남아 있는 첨부로 교체하면 이전 썸네일만 정리 대상에서 빠진다")
        void updatePost_replaceThumbnailWithReferencedAttachment_keepsOnlyReferencedAttachments() {
            // given
            UUID postId = UUID.randomUUID();
            UUID currentBodyAttachmentId = UUID.randomUUID();
            UUID previousThumbnailAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("<img src=\"" + currentBodyAttachmentId + "\" />")
                    .author(author)
                    .thumbnailImage(previousThumbnailAttachmentId)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            // when
            postWriteService.updatePost(
                    postId,
                    UpdatePostRequest.builder()
                            .thumbnailAttachmentId(currentBodyAttachmentId)
                            .build(),
                    Objects.requireNonNull(author.getId()));

            // then
            verify(attachmentService, atLeastOnce())
                    .deleteOrphanedAttachmentsByIds(
                            postId, AttachmentReferenceType.POST, List.of(currentBodyAttachmentId));
            assertThat(post.getThumbnailImage()).isEqualTo(currentBodyAttachmentId);
        }

        @Test
        @DisplayName("수정 시 요청 attachmentIds에만 있는 첨부는 유지 대상으로 보지 않는다")
        void updatePost_requestAttachmentIdsOnly_ignoresMissingContentIds() {
            // given
            UUID postId = UUID.randomUUID();
            UUID requestOnlyAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("기존 제목")
                    .content("기존 본문")
                    .author(author)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostByIdWithAuthor(postId);

            UpdatePostRequest request = UpdatePostRequest.builder()
                    .content("<p>본문만 수정</p>")
                    .attachmentIds(List.of(requestOnlyAttachmentId))
                    .status(PostStatusEnum.PUBLISHED)
                    .build();

            // when
            postWriteService.updatePost(postId, request, Objects.requireNonNull(author.getId()));

            // then
            verify(attachmentService, atLeastOnce())
                    .confirmAttachmentsByIds(postId, AttachmentReferenceType.POST, Collections.emptyList());
            verify(attachmentService, atLeastOnce())
                    .deleteOrphanedAttachmentsByIds(postId, AttachmentReferenceType.POST, Collections.emptyList());
        }
    }

    @Nested
    @DisplayName("deletePost")
    class DeletePost {
        @Test
        @DisplayName("게시물 삭제 시 연관 첨부를 먼저 정리한 뒤 게시물을 삭제한다")
        void deletePost_existingPost_deletesAttachmentsBeforePost() {
            // given
            UUID postId = UUID.randomUUID();
            UUID thumbnailAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("삭제 대상")
                    .content("본문")
                    .author(author)
                    .thumbnailImage(thumbnailAttachmentId)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);
            doReturn(post).when(postRepository).findPostByIdWithAuthorForUpdate(postId);

            // when
            postWriteService.deletePost(postId, Objects.requireNonNull(author.getId()));

            // then
            InOrder inOrder = inOrder(postRepository, attachmentService);
            inOrder.verify(postRepository, calls(1)).findPostByIdWithAuthorForUpdate(postId);
            inOrder.verify(attachmentService, calls(1))
                    .deleteAttachmentsByReference(postId, AttachmentReferenceType.POST);
            inOrder.verify(postRepository, calls(1)).delete(post);
            assertThat(post.getThumbnailImage()).isNull();
        }
    }
}

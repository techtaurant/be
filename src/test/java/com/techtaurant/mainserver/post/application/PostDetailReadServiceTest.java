package com.techtaurant.mainserver.post.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.post.dto.PostDetailAttachmentPresignedUrlResponse;
import com.techtaurant.mainserver.post.dto.PostDetailResponse;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostLikeLog;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.PostLikeLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostReadLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.application.UserProfileImageResolver;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class PostDetailReadServiceTest {
    private final PostRepository postRepository = strictMock(PostRepository.class);
    private final PostLikeLogRepository postLikeLogRepository = strictMock(PostLikeLogRepository.class);
    private final PostReadLogRepository postReadLogRepository = strictMock(PostReadLogRepository.class);
    private final AttachmentService attachmentService = strictMock(AttachmentService.class);
    private final UserProfileImageResolver userProfileImageResolver = new UserProfileImageResolver(
            attachmentService, "/static/images/user-thumbnail.png", "http://localhost:8080");

    private final PostDetailReadService postDetailReadService = new PostDetailReadService(
            postRepository, postLikeLogRepository, postReadLogRepository, attachmentService, userProfileImageResolver);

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

        doReturn(Collections.emptyMap())
                .when(attachmentService)
                .generatePresignedDownloadUrlMapByReference(any(), any());
        doReturn(Collections.emptyMap())
                .when(attachmentService)
                .getConfirmedAttachmentsByReferenceIds(any(), eq(AttachmentReferenceType.USER));
        doReturn(Collections.emptyMap())
                .when(attachmentService)
                .generatePresignedDownloadUrlMapByAttachments(Collections.emptyList());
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
    @DisplayName("getPostDetail")
    class GetPostDetail {
        @Test
        @DisplayName("연결된 attachmentId와 presigned URL 매핑을 별도 필드로 반환한다")
        void getPostDetail_attachmentReferences_returnsPresignedUrlMappings() {
            // given
            UUID postId = UUID.randomUUID();
            UUID viewerId = UUID.randomUUID();
            UUID attachmentId = UUID.randomUUID();
            String content = "<img src=\"" + attachmentId + "\" />";
            Post post = Post.builder()
                    .title("게시물")
                    .content(content)
                    .author(author)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostDetailByIdForViewer(postId, viewerId);
            doReturn(null).when(postLikeLogRepository).findByPostIdAndUserId(postId, viewerId);
            doReturn(true).when(postReadLogRepository).existsByPostIdAndUserId(postId, viewerId);
            doReturn(Map.of(attachmentId, "https://cdn.example.com/attachment.png"))
                    .when(attachmentService)
                    .generatePresignedDownloadUrlMapByReference(postId, AttachmentReferenceType.POST);

            // when
            PostDetailResponse result = postDetailReadService.getPostDetail(postId, viewerId);

            // then
            assertThat(result.getLikeStatus()).isEqualTo(LikeStatus.NONE);
            assertThat(result.getIsRead()).isTrue();
            assertThat(result.getContent()).isEqualTo(content);
            PostDetailAttachmentPresignedUrlResponse attachmentPresignedUrl =
                    singleElement(result.getAttachmentPresignedUrls());
            assertThat(attachmentPresignedUrl.getAttachmentId()).isEqualTo(attachmentId);
            assertThat(attachmentPresignedUrl.getPresignedUrl()).isEqualTo("https://cdn.example.com/attachment.png");
        }

        @Test
        @DisplayName("확정 전 첨부를 썸네일로 지정한 임시저장 게시물도 썸네일 attachmentId를 반환한다")
        void getPostDetail_draftWithUnconfirmedThumbnail_returnsThumbnailAttachmentId() {
            // given
            UUID postId = UUID.randomUUID();
            UUID viewerId = Objects.requireNonNull(author.getId());
            UUID thumbnailAttachmentId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("임시저장 게시물")
                    .content("본문")
                    .author(author)
                    .thumbnailImage(thumbnailAttachmentId)
                    .status(PostStatusEnum.DRAFT)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostDetailByIdForViewer(postId, viewerId);
            doReturn(null).when(postLikeLogRepository).findByPostIdAndUserId(postId, viewerId);
            doReturn(false).when(postReadLogRepository).existsByPostIdAndUserId(postId, viewerId);

            // when
            PostDetailResponse result = postDetailReadService.getPostDetail(postId, viewerId);

            // then
            assertThat(result.getThumbnailAttachmentId()).isEqualTo(thumbnailAttachmentId);
            assertThat(result.getAttachmentPresignedUrls()).isEmpty();
        }

        @Test
        @DisplayName("비로그인 사용자는 읽음 여부를 false로 반환한다")
        void getPostDetail_anonymousUser_returnsUnread() {
            // given
            UUID postId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("게시물")
                    .content("본문")
                    .author(author)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostDetailByIdForViewer(postId, null);

            // when
            PostDetailResponse result = postDetailReadService.getPostDetail(postId, null);

            // then
            assertThat(result.getIsRead()).isFalse();
            assertThat(result.getAttachmentPresignedUrls()).isEmpty();
        }

        @Test
        @DisplayName("좋아요 로그가 있으면 likeStatus에 반영한다")
        void getPostDetail_likedPost_returnsLikeStatus() {
            // given
            UUID postId = UUID.randomUUID();
            UUID viewerId = UUID.randomUUID();
            Post post = Post.builder()
                    .title("게시물")
                    .content("본문")
                    .author(author)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);
            PostLikeLog likeLog =
                    PostLikeLog.builder().post(post).user(author).isLiked(true).build();

            doReturn(post).when(postRepository).findPostDetailByIdForViewer(postId, viewerId);
            doReturn(likeLog).when(postLikeLogRepository).findByPostIdAndUserId(postId, viewerId);
            doReturn(false).when(postReadLogRepository).existsByPostIdAndUserId(postId, viewerId);

            // when
            PostDetailResponse result = postDetailReadService.getPostDetail(postId, viewerId);

            // then
            assertThat(result.getLikeStatus()).isEqualTo(LikeStatus.LIKE);
            assertThat(result.getAttachmentPresignedUrls()).isEmpty();
        }

        @Test
        @DisplayName("서비스 프로필 이미지 attachment가 있으면 작성자 프로필 이미지에 presigned URL을 사용한다")
        void getPostDetail_serviceProfileImageAttachment_usesPresignedAuthorProfileImageUrl() {
            UUID postId = UUID.randomUUID();
            UUID attachmentId = UUID.randomUUID();
            author.setServiceProfileImageAttachmentId(attachmentId);
            Attachment profileAttachment =
                    createUserProfileAttachment(Objects.requireNonNull(author.getId()), attachmentId);
            Post post = Post.builder()
                    .title("게시물")
                    .content("본문")
                    .author(author)
                    .status(PostStatusEnum.PUBLISHED)
                    .build();
            post.setId(postId);

            doReturn(post).when(postRepository).findPostDetailByIdForViewer(postId, null);
            doReturn(Map.of(Objects.requireNonNull(author.getId()), List.of(profileAttachment)))
                    .when(attachmentService)
                    .getConfirmedAttachmentsByReferenceIds(
                            List.of(Objects.requireNonNull(author.getId())), AttachmentReferenceType.USER);
            doReturn(Map.of(attachmentId, "https://cdn.example.com/authors/detail-author.png"))
                    .when(attachmentService)
                    .generatePresignedDownloadUrlMapByAttachments(List.of(profileAttachment));

            PostDetailResponse result = postDetailReadService.getPostDetail(postId, null);

            assertThat(result.getAuthor().getProfileImageUrl())
                    .isEqualTo("https://cdn.example.com/authors/detail-author.png");
        }
    }
}

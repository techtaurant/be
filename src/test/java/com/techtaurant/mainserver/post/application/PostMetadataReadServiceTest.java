package com.techtaurant.mainserver.post.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.post.dto.PostMetadataResponse;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PostMetadataReadServiceTest {
    private final AttachmentService attachmentService = strictMock(AttachmentService.class);

    private final PostMetadataReadService postMetadataReadService = new PostMetadataReadService(
            attachmentService,
            new PostThumbnailResolver(),
            "/static/images/post-thumbnail.png",
            "http://localhost:8080");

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
    }

    @Test
    @DisplayName("metadata는 카운트와 presigned URL 데이터를 전달한 게시물 순서대로 반환한다")
    void getPostMetadataForPosts_returnsCountsAndPresignedUrlsInGivenOrder() {
        // given
        Post firstPost = createPost("첫 번째 게시물", 10L, 2L, 1L);
        Post secondPost = createPost("두 번째 게시물", 20L, 5L, 3L);
        Attachment thumbnailAttachment = createAttachment(
                Objects.requireNonNull(firstPost.getId()),
                "posts/" + firstPost.getId() + "/thumbnail.jpg",
                Instant.ofEpochMilli(1_000L));
        Attachment bodyAttachment = createAttachment(
                Objects.requireNonNull(firstPost.getId()),
                "posts/" + firstPost.getId() + "/body.jpg",
                Instant.ofEpochMilli(2_000L));
        firstPost.setThumbnailImage(thumbnailAttachment.getId());

        doReturn(Map.of(Objects.requireNonNull(firstPost.getId()), List.of(thumbnailAttachment, bodyAttachment)))
                .when(attachmentService)
                .getConfirmedAttachmentsByReferenceIds(
                        List.of(Objects.requireNonNull(secondPost.getId()), Objects.requireNonNull(firstPost.getId())),
                        AttachmentReferenceType.POST);
        Map<UUID, String> presignedUrlByAttachmentId = new LinkedHashMap<>();
        presignedUrlByAttachmentId.put(
                Objects.requireNonNull(thumbnailAttachment.getId()), "https://cdn.example.com/thumbnail.jpg");
        presignedUrlByAttachmentId.put(
                Objects.requireNonNull(bodyAttachment.getId()), "https://cdn.example.com/body.jpg");
        doReturn(presignedUrlByAttachmentId)
                .when(attachmentService)
                .generatePresignedDownloadUrlMapByAttachments(List.of(thumbnailAttachment, bodyAttachment));

        // when
        List<PostMetadataResponse> result =
                postMetadataReadService.getPostMetadataForPosts(List.of(secondPost, firstPost));

        // then
        assertThat(result.stream().map(PostMetadataResponse::getPostId).toList())
                .containsExactly(secondPost.getId(), firstPost.getId());
        assertThat(result.get(0).getViewCount()).isEqualTo(20L);
        assertThat(result.get(0).getThumbnailUrl()).isEqualTo("http://localhost:8080/static/images/post-thumbnail.png");
        assertThat(result.get(1).getViewCount()).isEqualTo(10L);
        assertThat(result.get(1).getThumbnailUrl()).isEqualTo("https://cdn.example.com/thumbnail.jpg");
        assertThat(result.get(1).getAttachmentPresignedUrls()).hasSize(2);
    }

    private Post createPost(String title, long viewCount, long likeCount, long commentCount) {
        Post post = Post.builder()
                .title(title)
                .content("본문")
                .author(author)
                .viewCount(viewCount)
                .likeCount(likeCount)
                .commentCount(commentCount)
                .build();
        post.setId(UUID.randomUUID());
        return post;
    }

    private Attachment createAttachment(UUID postId, String objectKey, Instant createdAt) {
        Attachment attachment = Attachment.builder()
                .referenceId(postId)
                .referenceType(AttachmentReferenceType.POST)
                .objectKey(objectKey)
                .status(AttachmentStatus.CONFIRMED)
                .originalFileName("image.jpg")
                .contentType("image/jpeg")
                .fileSize(1024L)
                .build();
        attachment.setId(UUID.randomUUID());
        attachment.setCreatedAt(createdAt);
        return attachment;
    }
}

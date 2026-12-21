package com.techtaurant.mainserver.post.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PostThumbnailResolverTest {
    private final PostThumbnailResolver postThumbnailResolver = new PostThumbnailResolver();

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
    @DisplayName("명시적으로 지정한 썸네일이 본문에 없어도 그 첨부를 사용한다")
    void resolve_withExplicitThumbnail_usesThumbnailEvenWhenAbsentFromContent() {
        // given
        Attachment thumbnailAttachment = createAttachment(Instant.ofEpochMilli(3_000L));
        Attachment bodyAttachment = createAttachment(Instant.ofEpochMilli(1_000L));
        Post post = createPost("<img src=\"" + bodyAttachment.getId() + "\" />");
        post.setThumbnailImage(thumbnailAttachment.getId());

        // when
        Attachment resolved = postThumbnailResolver.resolve(post, List.of(thumbnailAttachment, bodyAttachment));

        // then
        assertThat(resolved).isSameAs(thumbnailAttachment);
    }

    @Test
    @DisplayName("썸네일 지정이 없으면 업로드 순서가 아니라 본문에 먼저 등장한 첨부를 사용한다")
    void resolve_withoutExplicitThumbnail_usesFirstAttachmentReferencedInContent() {
        // given: 나중에 업로드된 첨부가 본문에서는 먼저 등장한다
        Attachment earlierUploadedAttachment = createAttachment(Instant.ofEpochMilli(1_000L));
        Attachment laterUploadedAttachment = createAttachment(Instant.ofEpochMilli(9_000L));
        Post post = createPost("<img src=\"" + laterUploadedAttachment.getId() + "\" /><img src=\""
                + earlierUploadedAttachment.getId() + "\" />");

        // when
        Attachment resolved =
                postThumbnailResolver.resolve(post, List.of(earlierUploadedAttachment, laterUploadedAttachment));

        // then
        assertThat(resolved).isSameAs(laterUploadedAttachment);
    }

    @Test
    @DisplayName("지정한 썸네일이 확정 첨부에 없으면 본문 첫 첨부로 대체한다")
    void resolve_withMissingThumbnailAttachment_fallsBackToContent() {
        // given
        Attachment bodyAttachment = createAttachment(Instant.ofEpochMilli(1_000L));
        Post post = createPost("<img src=\"" + bodyAttachment.getId() + "\" />");
        post.setThumbnailImage(UUID.randomUUID());

        // when
        Attachment resolved = postThumbnailResolver.resolve(post, List.of(bodyAttachment));

        // then
        assertThat(resolved).isSameAs(bodyAttachment);
    }

    @Test
    @DisplayName("본문이 참조하는 첨부가 없으면 null을 반환해 호출부가 기본 썸네일을 쓰게 한다")
    void resolve_withoutReferencedAttachment_returnsNull() {
        // given
        Attachment unreferencedAttachment = createAttachment(Instant.ofEpochMilli(1_000L));
        Post post = createPost("<p>첨부 참조가 없는 본문</p>");

        // when
        Attachment resolved = postThumbnailResolver.resolve(post, List.of(unreferencedAttachment));

        // then
        assertThat(resolved).isNull();
    }

    private Post createPost(String content) {
        Post post = Post.builder().title("게시물").content(content).author(author).build();
        post.setId(UUID.randomUUID());
        return post;
    }

    private Attachment createAttachment(Instant createdAt) {
        Attachment attachment = Attachment.builder()
                .referenceId(UUID.randomUUID())
                .referenceType(AttachmentReferenceType.POST)
                .objectKey("posts/image.jpg")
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

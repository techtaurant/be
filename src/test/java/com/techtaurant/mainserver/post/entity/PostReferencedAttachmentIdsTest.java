package com.techtaurant.mainserver.post.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PostReferencedAttachmentIdsTest {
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
    @DisplayName("본문에 등장한 순서대로 첨부 ID를 반환한다")
    void referencedAttachmentIds_returnsIdsInContentOrder() {
        // given
        UUID firstAttachmentId = UUID.randomUUID();
        UUID secondAttachmentId = UUID.randomUUID();
        Post post = createPost(
                "<img src=\"" + firstAttachmentId + "\" /><p>본문</p><img src=\"" + secondAttachmentId + "\" />");

        // when & then
        assertThat(post.referencedAttachmentIds()).containsExactly(firstAttachmentId, secondAttachmentId);
    }

    @Test
    @DisplayName("같은 첨부가 여러 번 등장해도 한 번만 반환한다")
    void referencedAttachmentIds_deduplicatesRepeatedReference() {
        // given
        UUID attachmentId = UUID.randomUUID();
        Post post = createPost("<img src=\"" + attachmentId + "\" /><img src=\"" + attachmentId + "\" />");

        // when & then
        assertThat(post.referencedAttachmentIds()).containsExactly(attachmentId);
    }

    @Test
    @DisplayName("본문에 첨부 참조가 없으면 빈 목록을 반환한다")
    void referencedAttachmentIds_withoutReference_returnsEmpty() {
        // given
        Post post = createPost("<p>첨부가 없는 본문</p>");

        // when & then
        assertThat(post.referencedAttachmentIds()).isEmpty();
    }

    @Test
    @DisplayName("대문자 UUID 표기도 첨부 참조로 인식한다")
    void referencedAttachmentIds_recognizesUppercaseUuid() {
        // given
        UUID attachmentId = UUID.randomUUID();
        Post post = createPost("<img src=\"" + attachmentId.toString().toUpperCase(Locale.ROOT) + "\" />");

        // when & then
        assertThat(post.referencedAttachmentIds()).containsExactly(attachmentId);
    }

    private Post createPost(String content) {
        Post post = Post.builder().title("게시물").content(content).author(author).build();
        post.setId(UUID.randomUUID());
        return post;
    }
}

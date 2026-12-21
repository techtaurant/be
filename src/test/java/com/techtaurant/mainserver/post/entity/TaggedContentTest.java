package com.techtaurant.mainserver.post.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.enums.TagStatus;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("TaggedContent 테스트")
class TaggedContentTest {
    @Test
    @DisplayName("게시물은 태그를 10개까지만 가질 수 있다")
    void postTags_cannotExceedTenTags() {
        User author = createUser();

        ApiException exception = assertThrows(ApiException.class, () -> Post.builder()
                .title("게시물")
                .content("본문")
                .author(author)
                .tags(new LinkedHashSet<>(createTags(11)))
                .status(PostStatusEnum.PUBLISHED)
                .build());

        assertThat(exception.getStatus()).isEqualTo(TagStatus.TAG_COUNT_EXCEEDED);
    }

    @Test
    @DisplayName("링크는 태그를 10개까지만 가질 수 있다")
    void linkTags_cannotExceedTenTags() {
        ApiException exception = assertThrows(ApiException.class, () -> Link.builder()
                .title("링크")
                .url("https://example.com/link")
                .summary("요약")
                .tags(new LinkedHashSet<>(createTags(11)))
                .build());

        assertThat(exception.getStatus()).isEqualTo(TagStatus.TAG_COUNT_EXCEEDED);
    }

    @Test
    @DisplayName("공통 태그 교체 메서드는 10개 이하 태그만 반영한다")
    void replaceTags_allowsUpToTenTags() {
        Post post =
                Post.builder().title("게시물").content("본문").author(createUser()).build();

        post.replaceTags(createTags(10));

        assertThat(post.getTags()).hasSize(10);
    }

    private List<Tag> createTags(int count) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(index -> Tag.builder().name("tag-" + index).build())
                .toList();
    }

    private User createUser() {
        return User.builder()
                .name("작성자-" + UUID.randomUUID())
                .email(UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier(UUID.randomUUID().toString())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.jpg")
                .build();
    }
}

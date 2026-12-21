package com.techtaurant.mainserver.post.infrastructure.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.Tag;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@DisplayName("TagRepository 테스트")
class TagRepositoryTest extends IntegrationTest {
    @Autowired
    private TagRepository tagRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private LinkRepository linkRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    @DisplayName("태그 이름은 중복 저장할 수 없다")
    void tagNameMustBeUnique() {
        // Given
        Tag tag = tagRepository.saveAndFlush(Tag.builder().name("kotlin").build());

        // When & Then
        assertThat(tag.getId()).isNotNull();

        assertThrows(
                DataIntegrityViolationException.class,
                () -> tagRepository.saveAndFlush(Tag.builder().name("kotlin").build()));
    }

    @Test
    @DisplayName("게시물에 연결되지 않은 링크 전용 태그는 게시물 태그 목록에서 제외된다")
    void findAllWithPostCount_excludesLinkOnlyTags() {
        // Given
        User author = userRepository.save(createUser());
        Tag postTag = tagRepository.saveAndFlush(
                Tag.builder().name("post-tag-" + UUID.randomUUID()).build());
        Tag linkOnlyTag = tagRepository.saveAndFlush(
                Tag.builder().name("link-only-tag-" + UUID.randomUUID()).build());
        Post post = Post.builder()
                .title("게시물")
                .content("본문")
                .author(author)
                .status(PostStatusEnum.PUBLISHED)
                .build();
        post.replaceTags(new LinkedHashSet<>(List.of(postTag)));
        postRepository.saveAndFlush(post);
        Link link = Link.builder()
                .title("링크")
                .url("https://example.com/" + UUID.randomUUID())
                .summary("요약")
                .build();
        link.replaceTags(new LinkedHashSet<>(List.of(linkOnlyTag)));
        linkRepository.saveAndFlush(link);

        // When
        List<String> firstPageTagNames = tagRepository.findAllWithPostCount(null, 10).stream()
                .map(TagWithPostCountProjection::getName)
                .toList();
        List<TagWithPostCountProjection> linkOnlySearchResults =
                tagRepository.findAllWithPostCount(linkOnlyTag.getName(), 10);
        List<String> cursorPageTagNames =
                tagRepository
                        .findAllWithPostCountAfterCursor(null, 1L, Objects.requireNonNull(postTag.getId()), 10)
                        .stream()
                        .map(TagWithPostCountProjection::getName)
                        .toList();

        // Then
        assertThat(firstPageTagNames).contains(postTag.getName());
        assertThat(firstPageTagNames).doesNotContain(linkOnlyTag.getName());
        assertThat(linkOnlySearchResults).isEmpty();
        assertThat(cursorPageTagNames).doesNotContain(linkOnlyTag.getName());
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

package com.techtaurant.mainserver.post.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.post.dto.PostViewerStateResponse;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostLikeLog;
import com.techtaurant.mainserver.post.entity.PostReadLog;
import com.techtaurant.mainserver.post.infrastructure.out.PostLikeLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostReadLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.application.UserBanService;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PostViewerStateReadServiceTest {
    private final PostRepository postRepository = strictMock(PostRepository.class);
    private final PostReadLogRepository postReadLogRepository = strictMock(PostReadLogRepository.class);
    private final PostLikeLogRepository postLikeLogRepository = strictMock(PostLikeLogRepository.class);
    private final UserBanService userBanService = strictMock(UserBanService.class);

    private final PostViewerStateReadService postViewerStateReadService = new PostViewerStateReadService(
            postRepository, postReadLogRepository, postLikeLogRepository, userBanService);

    @Test
    @DisplayName("로그인 사용자별 읽음, 좋아요, 차단 상태를 게시물 ID 순서대로 반환한다")
    void getPostViewerStates_returnsReadLikeAndBanStatesInRequestOrder() {
        // given
        User viewer = createUser("조회자");
        User visibleAuthor = createUser("일반 작성자");
        User bannedAuthor = createUser("차단 작성자");
        Post readPost = createPost(visibleAuthor);
        Post bannedPost = createPost(bannedAuthor);
        PostLikeLog likeLog =
                PostLikeLog.builder().post(readPost).user(viewer).isLiked(true).build();

        doReturn(List.of(readPost, bannedPost))
                .when(postRepository)
                .findPublishedPostsByIdIn(
                        List.of(Objects.requireNonNull(bannedPost.getId()), Objects.requireNonNull(readPost.getId())));
        doReturn(List.of(PostReadLog.builder()
                        .postId(Objects.requireNonNull(readPost.getId()))
                        .user(viewer)
                        .build()))
                .when(postReadLogRepository)
                .findByUserIdAndPostIdIn(
                        Objects.requireNonNull(viewer.getId()),
                        List.of(Objects.requireNonNull(bannedPost.getId()), Objects.requireNonNull(readPost.getId())));
        doReturn(List.of(likeLog))
                .when(postLikeLogRepository)
                .findByUserIdAndPostIdIn(
                        Objects.requireNonNull(viewer.getId()),
                        List.of(Objects.requireNonNull(bannedPost.getId()), Objects.requireNonNull(readPost.getId())));
        doReturn(new LinkedHashSet<>(List.of(Objects.requireNonNull(bannedAuthor.getId()))))
                .when(userBanService)
                .getBannedUserIds(Objects.requireNonNull(viewer.getId()));

        // when
        List<PostViewerStateResponse> result = postViewerStateReadService.getPostViewerStates(
                Objects.requireNonNull(viewer.getId()),
                List.of(Objects.requireNonNull(bannedPost.getId()), Objects.requireNonNull(readPost.getId())));

        // then
        assertThat(result.stream().map(PostViewerStateResponse::getPostId).toList())
                .containsExactly(bannedPost.getId(), readPost.getId());
        assertThat(result.get(0).getIsRead()).isFalse();
        assertThat(result.get(0).getLikeStatus()).isEqualTo(LikeStatus.NONE);
        assertThat(result.get(0).getIsBanned()).isTrue();
        assertThat(result.get(1).getIsRead()).isTrue();
        assertThat(result.get(1).getLikeStatus()).isEqualTo(LikeStatus.LIKE);
        assertThat(result.get(1).getIsBanned()).isFalse();
    }

    private User createUser(String name) {
        User user = User.builder()
                .name(name)
                .email(UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier(UUID.randomUUID().toString())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.jpg")
                .build();
        user.setId(UUID.randomUUID());
        return user;
    }

    private Post createPost(User author) {
        Post post = Post.builder().title("게시물").content("본문").author(author).build();
        post.setId(UUID.randomUUID());
        return post;
    }
}

package com.techtaurant.mainserver.comment.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

import com.techtaurant.mainserver.comment.dto.CommentViewerStateResponse;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.entity.CommentLikeLog;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentLikeLogRepository;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepositoryCustom;
import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.post.entity.Post;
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

class CommentViewerStateReadServiceTest {
    private final CommentRepositoryCustom commentRepository = strictMock(CommentRepositoryCustom.class);
    private final CommentLikeLogRepository commentLikeLogRepository = strictMock(CommentLikeLogRepository.class);
    private final UserBanService userBanService = strictMock(UserBanService.class);
    private final CommentViewerStateReadService commentViewerStateReadService =
            new CommentViewerStateReadService(commentRepository, commentLikeLogRepository, userBanService);

    @Test
    @DisplayName("로그인 사용자별 좋아요와 차단 상태를 댓글 ID 순서대로 반환한다")
    void getCommentViewerStates_returnsLikeAndBanStatesInRequestOrder() {
        // given
        User viewer = createUser("조회자");
        User author = createUser("일반 작성자");
        User bannedAuthor = createUser("차단 작성자");
        Post post = createPost(author);
        Comment likedComment = createComment(post, author);
        Comment bannedComment = createComment(post, bannedAuthor);

        doReturn(List.of(likedComment, bannedComment))
                .when(commentRepository)
                .findCommentsByIdsIncludingDeleted(List.of(
                        Objects.requireNonNull(bannedComment.getId()), Objects.requireNonNull(likedComment.getId())));
        doReturn(List.of(CommentLikeLog.builder()
                        .comment(likedComment)
                        .user(viewer)
                        .isLiked(true)
                        .build()))
                .when(commentLikeLogRepository)
                .findByCommentIdInAndUserId(
                        List.of(
                                Objects.requireNonNull(bannedComment.getId()),
                                Objects.requireNonNull(likedComment.getId())),
                        Objects.requireNonNull(viewer.getId()));
        doReturn(new LinkedHashSet<>(List.of(Objects.requireNonNull(bannedAuthor.getId()))))
                .when(userBanService)
                .getBannedUserIds(Objects.requireNonNull(viewer.getId()));

        // when
        List<CommentViewerStateResponse> result = commentViewerStateReadService.getCommentViewerStates(
                Objects.requireNonNull(viewer.getId()),
                List.of(Objects.requireNonNull(bannedComment.getId()), Objects.requireNonNull(likedComment.getId())));

        // then
        assertThat(result.stream().map(CommentViewerStateResponse::getCommentId).toList())
                .containsExactly(bannedComment.getId(), likedComment.getId());
        assertThat(result.get(0).getLikeStatus()).isEqualTo(LikeStatus.NONE);
        assertThat(result.get(0).getIsBanned()).isTrue();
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

    private Comment createComment(Post post, User author) {
        Comment comment =
                Comment.builder().content("댓글").post(post).author(author).build();
        comment.setId(UUID.randomUUID());
        return comment;
    }
}

package com.techtaurant.mainserver.comment.infrastructure.out;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@DisplayName("CommentRepositoryCustomImpl 통합 테스트")
class CommentRepositoryCustomImplTest extends IntegrationTest {
    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private UserRepository userRepository;

    private User author;
    private Post post;

    @BeforeEach
    void setUpTestData() {
        author = userRepository.save(User.builder()
                .name("작성자")
                .email("comment-author-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("comment-author-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/author.jpg")
                .build());

        post = postRepository.save(Post.builder()
                .title("댓글 카운터 테스트 게시물")
                .content("본문입니다.")
                .author(author)
                .build());
    }

    @Test
    @DisplayName("save는 조회 이후 원자적으로 증가한 좋아요수/대댓글수를 덮어쓰지 않는다")
    void save_doesNotOverwriteAtomicallyIncrementedCounters() {
        // given
        UUID commentId = Objects.requireNonNull(createComment().getId());
        Comment staleComment = commentRepository.findById(commentId).orElseThrow();

        commentRepository.incrementLikeCount(commentId);
        commentRepository.incrementReplyCount(commentId);

        // when
        staleComment.setContent("수정된 댓글");
        commentRepository.save(staleComment);

        // then
        Comment reloadedComment = commentRepository.findById(commentId).orElseThrow();
        assertThat(reloadedComment.getContent()).isEqualTo("수정된 댓글");
        assertThat(reloadedComment.getLikeCount()).isEqualTo(1L);
        assertThat(reloadedComment.getReplyCount()).isEqualTo(1L);
    }

    @Test
    @DisplayName("소프트 삭제 저장도 원자적으로 증가한 좋아요수를 덮어쓰지 않는다")
    void save_softDeleteDoesNotOverwriteAtomicallyIncrementedLikeCount() {
        // given
        UUID commentId = Objects.requireNonNull(createComment().getId());
        Comment staleComment = commentRepository.findById(commentId).orElseThrow();

        commentRepository.incrementLikeCount(commentId);

        // when
        staleComment.setDeletedAt(Instant.now());
        commentRepository.save(staleComment);

        // then
        Comment reloadedComment = commentRepository.findById(commentId).orElseThrow();
        assertThat(reloadedComment.getDeletedAt()).isNotNull();
        assertThat(reloadedComment.getLikeCount()).isEqualTo(1L);
    }

    private Comment createComment() {
        return commentRepository.save(
                Comment.builder().content("원본 댓글").post(post).author(author).build());
    }
}

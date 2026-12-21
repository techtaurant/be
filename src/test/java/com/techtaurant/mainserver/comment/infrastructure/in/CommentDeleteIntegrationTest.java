package com.techtaurant.mainserver.comment.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository;
import com.techtaurant.mainserver.common.util.DateUtils;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostDailyStats;
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostDailyStatsRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

@DisplayName("댓글 삭제 API 통합 테스트")
class CommentDeleteIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private PostDailyStatsRepository postDailyStatsRepository;

    private User author;
    private User otherUser;
    private Post post;
    private String authorAccessToken;
    private String otherUserAccessToken;

    @BeforeEach
    void setUpTestData() {
        author = createUser("author");
        otherUser = createUser("other");

        Category category = categoryRepository.save(Category.builder()
                .user(author)
                .name("댓글테스트카테고리")
                .path("댓글테스트카테고리-" + UUID.randomUUID())
                .depth(1)
                .build());

        post = postRepository.save(Post.builder()
                .title("댓글 삭제 테스트 게시물")
                .content("테스트 게시물 내용")
                .author(author)
                .category(category)
                .commentCount(1L)
                .build());

        authorAccessToken =
                jwtTokenProvider.createAccessToken(Objects.requireNonNull(author.getId()), author.getRole());
        otherUserAccessToken =
                jwtTokenProvider.createAccessToken(Objects.requireNonNull(otherUser.getId()), otherUser.getRole());
    }

    @Test
    @DisplayName("댓글 삭제 성공 - 작성자가 삭제하면 내용이 SHA-256 해시로 치환된다")
    void deleteComment_withAuthor_shouldSoftDeleteAndHashContent() throws Exception {
        // given
        String originalContent = "삭제될 댓글 원문입니다";
        Comment comment = createComment(author, originalContent);

        // when
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, authorAccessToken)
                .when()
                .delete("/api/comments/" + comment.getId())
                .then()
                .statusCode(HttpStatus.NO_CONTENT.value());

        // then
        Comment deletedComment = commentRepository
                .findById(Objects.requireNonNull(comment.getId()))
                .orElseThrow();
        Post updatedPost =
                postRepository.findById(Objects.requireNonNull(post.getId())).orElseThrow();
        assertThat(deletedComment.getDeletedAt()).isNotNull();
        assertThat(deletedComment.getContent()).isEqualTo(sha256(originalContent));
        assertThat(updatedPost.getCommentCount()).isZero();
        assertThat(commentRepository.findByPostIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                        Objects.requireNonNull(post.getId())))
                .isEmpty();
    }

    @Test
    @DisplayName("대댓글 삭제 성공 - 부모 댓글 replyCount와 게시물 댓글수 및 일별 댓글 통계가 함께 감소한다")
    void deleteReply_shouldDecreaseParentReplyCountAndDailyCommentCount() {
        // given
        Comment parentComment = createComment(author, "부모 댓글", null, 1L);
        Comment replyComment = createComment(author, "대댓글", parentComment, 0L);
        LocalDate statDate = DateUtils.toUtcDate(replyComment.getCreatedAt());
        // 게시물 댓글수는 원자적 증감 SQL이 소유하므로 엔티티 대입이 아니라 increment로 시딩한다.
        postRepository.incrementCommentCount(Objects.requireNonNull(post.getId()));

        // when
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, authorAccessToken)
                .when()
                .delete("/api/comments/" + replyComment.getId())
                .then()
                .statusCode(HttpStatus.NO_CONTENT.value());

        // then
        Comment updatedParent = commentRepository
                .findById(Objects.requireNonNull(parentComment.getId()))
                .orElseThrow();
        Post updatedPost =
                postRepository.findById(Objects.requireNonNull(post.getId())).orElseThrow();
        PostDailyStats dailyStats = singleElement(postDailyStatsRepository.findAll().stream()
                .filter(stats -> Objects.equals(stats.getPost().getId(), post.getId())
                        && stats.getStatDate().toString().equals(statDate.toString()))
                .toList());
        assertThat(updatedParent.getReplyCount()).isZero();
        assertThat(updatedPost.getCommentCount()).isEqualTo(1L);
        assertThat(dailyStats.getCommentCount()).isEqualTo(-1L);
    }

    @Test
    @DisplayName("대댓글 삭제 시 드리프트가 있어도 부모 replyCount와 게시물 commentCount는 0 미만으로 내려가지 않는다")
    void deleteReply_shouldNotMakePublicCountersNegative() {
        // given
        Comment parentComment = createComment(author, "부모 댓글", null, 0L);
        Comment replyComment = createComment(author, "대댓글", parentComment, 0L);
        LocalDate statDate = DateUtils.toUtcDate(replyComment.getCreatedAt());
        // 삭제 대상 대댓글보다 게시물 댓글수가 적은 드리프트 상황을 원자적 감소로 만든다.
        postRepository.decrementCommentCount(Objects.requireNonNull(post.getId()));

        // when
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, authorAccessToken)
                .when()
                .delete("/api/comments/" + replyComment.getId())
                .then()
                .statusCode(HttpStatus.NO_CONTENT.value());

        // then
        Comment updatedParent = commentRepository
                .findById(Objects.requireNonNull(parentComment.getId()))
                .orElseThrow();
        Post updatedPost =
                postRepository.findById(Objects.requireNonNull(post.getId())).orElseThrow();
        PostDailyStats dailyStats = singleElement(postDailyStatsRepository.findAll().stream()
                .filter(stats -> Objects.equals(stats.getPost().getId(), post.getId())
                        && stats.getStatDate().toString().equals(statDate.toString()))
                .toList());
        assertThat(updatedParent.getReplyCount()).isZero();
        assertThat(updatedPost.getCommentCount()).isZero();
        assertThat(dailyStats.getCommentCount()).isEqualTo(-1L);
    }

    @Test
    @DisplayName("댓글 삭제 실패 - 작성자가 아니면 403과 COMMENT_AUTHOR_MISMATCH를 반환한다")
    void deleteComment_withAnotherUser_shouldReturnForbidden() {
        // given
        Comment comment = createComment(author, "작성자만 삭제할 수 있는 댓글");

        // when
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, otherUserAccessToken)
                .when()
                .delete("/api/comments/" + comment.getId())
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value())
                .body("status", equalTo(7004))
                .body("message", equalTo("Only the comment author can perform this action"));

        // then
        Comment persistedComment = commentRepository
                .findById(Objects.requireNonNull(comment.getId()))
                .orElseThrow();
        assertThat(persistedComment.getDeletedAt()).isNull();
        assertThat(persistedComment.getContent()).isEqualTo("작성자만 삭제할 수 있는 댓글");
    }

    @Test
    @DisplayName("댓글 삭제 실패 - 이미 삭제된 댓글이면 410과 COMMENT_ALREADY_DELETED를 반환한다")
    void deleteComment_withAlreadyDeletedComment_shouldReturnGone() {
        // given
        Comment comment = createComment(author, "이미 삭제될 댓글");

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, authorAccessToken)
                .when()
                .delete("/api/comments/" + comment.getId())
                .then()
                .statusCode(HttpStatus.NO_CONTENT.value());

        // when
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, authorAccessToken)
                .when()
                .delete("/api/comments/" + comment.getId())
                .then()
                .statusCode(HttpStatus.GONE.value())
                .body("status", equalTo(7005))
                .body("message", equalTo("The comment has already been deleted"));
    }

    @Test
    @DisplayName("댓글 삭제 실패 - 존재하지 않는 댓글이면 404와 COMMENT_NOT_FOUND를 반환한다")
    void deleteComment_withNonExistentComment_shouldReturnNotFound() {
        // given
        UUID nonExistentCommentId = UUID.randomUUID();

        // when
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, authorAccessToken)
                .when()
                .delete("/api/comments/" + nonExistentCommentId)
                .then()
                .statusCode(HttpStatus.NOT_FOUND.value())
                .body("status", equalTo(7001))
                .body("message", equalTo("Comment not found"));
    }

    private User createUser(String identifierPrefix) {
        return userRepository.save(User.builder()
                .name(identifierPrefix + "사용자")
                .email(identifierPrefix + "-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier(identifierPrefix + "-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/" + identifierPrefix + "-profile.jpg")
                .build());
    }

    private Comment createComment(User author, String content) {
        return createComment(author, content, null, 0L);
    }

    private Comment createComment(User author, String content, Comment parent, long replyCount) {
        return commentRepository.save(Comment.builder()
                .content(content)
                .post(post)
                .author(author)
                .parent(parent)
                .depth(parent == null ? 0 : 1)
                .replyCount(replyCount)
                .build());
    }

    private String sha256(String content) throws NoSuchAlgorithmException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
        StringBuilder hexDigest = new StringBuilder();
        for (byte digestByte : digest) {
            hexDigest.append(String.format("%02x", digestByte));
        }
        return hexDigest.toString();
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
}

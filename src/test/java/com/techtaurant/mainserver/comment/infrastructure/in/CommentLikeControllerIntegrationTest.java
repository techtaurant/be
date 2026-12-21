package com.techtaurant.mainserver.comment.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.comment.application.CommentLikeLogService;
import com.techtaurant.mainserver.comment.dto.RecordCommentLikeRequest;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.entity.CommentLikeLog;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentLikeLogRepository;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository;
import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

/**
 * CommentLikeController 통합 테스트
 *
 * Testcontainers를 활용하여 실제 PostgreSQL 데이터베이스 환경에서 테스트합니다.
 */
@DisplayName("CommentLikeController 통합 테스트")
class CommentLikeControllerIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private CommentLikeLogRepository commentLikeLogRepository;

    @Autowired
    private CommentLikeLogService commentLikeLogService;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User testUser;
    private Post testPost;
    private Comment testComment;
    private String accessToken;

    @BeforeEach
    void setUpTestData() {
        // Given - 테스트 사용자 생성
        testUser = userRepository.save(User.builder()
                .name("테스트사용자")
                .email("test@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("test-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.jpg")
                .build());

        // Given - 테스트 카테고리 생성
        Category testCategory = categoryRepository.save(Category.builder()
                .user(testUser)
                .name("테스트카테고리")
                .path("테스트카테고리")
                .depth(1)
                .build());

        // Given - 테스트 게시물 생성
        testPost = postRepository.save(Post.builder()
                .title("테스트 게시물")
                .content("테스트 게시물 내용입니다")
                .author(testUser)
                .category(testCategory)
                .build());

        // Given - 테스트 댓글 생성
        testComment = commentRepository.save(Comment.builder()
                .content("테스트 댓글입니다")
                .post(testPost)
                .author(testUser)
                .parent(null)
                .depth(0)
                .build());

        // Given - JWT 토큰 생성
        accessToken = jwtTokenProvider.createAccessToken(Objects.requireNonNull(testUser.getId()), testUser.getRole());
    }

    @Test
    @DisplayName("댓글 좋아요 성공 - 유효한 요청으로 좋아요 기록")
    void recordLike_withValidRequest_shouldRecordLike() {
        // Given - 좋아요 요청 데이터
        RecordCommentLikeRequest request =
                RecordCommentLikeRequest.builder().likeStatus(LikeStatus.LIKE).build();

        // When - 좋아요 요청
        Response response = given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .contentType(ContentType.JSON)
                .body(request)
                .when()
                .post("/api/comments/" + testComment.getId() + "/like");

        // Then - 200 OK 응답
        response.then().statusCode(HttpStatus.OK.value());

        // Then - 댓글의 likeCount 증가 확인
        Comment updatedComment = commentRepository
                .findById(Objects.requireNonNull(testComment.getId()))
                .get();
        assertThat(updatedComment.getLikeCount()).isEqualTo(1L);

        // Then - 좋아요 로그 생성 확인
        CommentLikeLog log = commentLikeLogRepository.findByCommentIdAndUserId(
                Objects.requireNonNull(testComment.getId()), Objects.requireNonNull(testUser.getId()));
        assertThat(log).isNotNull();
        Boolean isLiked = log == null ? null : log.getIsLiked();
        assertThat(isLiked).isTrue();
    }

    @Test
    @DisplayName("댓글 좋아요 성공 - 싫어요로 변경")
    void recordLike_withDislikeRequest_shouldChangeToDislike() {
        // Given - 이미 좋아요한 상태 (likeCount = 1)
        commentLikeLogService.recordLike(
                Objects.requireNonNull(testComment.getId()), Objects.requireNonNull(testUser.getId()), LikeStatus.LIKE);
        RecordCommentLikeRequest request = RecordCommentLikeRequest.builder()
                .likeStatus(LikeStatus.DISLIKE)
                .build();

        // When - 싫어요로 변경 요청
        Response response = given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .contentType(ContentType.JSON)
                .body(request)
                .when()
                .post("/api/comments/" + testComment.getId() + "/like");

        // Then - 200 OK 응답
        response.then().statusCode(HttpStatus.OK.value());

        // Then - 댓글의 likeCount 확인 (좋아요 취소 -1 + 싫어요 적용 -1 = -2)
        Comment updatedComment = commentRepository
                .findById(Objects.requireNonNull(testComment.getId()))
                .get();
        assertThat(updatedComment.getLikeCount()).isEqualTo(-1L);

        // Then - 싫어요 로그 업데이트 확인
        CommentLikeLog log = commentLikeLogRepository.findByCommentIdAndUserId(
                Objects.requireNonNull(testComment.getId()), Objects.requireNonNull(testUser.getId()));
        assertThat(log).isNotNull();
        Boolean isLiked = log == null ? null : log.getIsLiked();
        assertThat(isLiked).isFalse();
    }

    @Test
    @DisplayName("댓글 좋아요 성공 - 중복 좋아요 무시")
    void recordLike_withDuplicateRequest_shouldIgnore() {
        // Given - 이미 좋아요한 상태
        commentLikeLogService.recordLike(
                Objects.requireNonNull(testComment.getId()), Objects.requireNonNull(testUser.getId()), LikeStatus.LIKE);
        long initialLikeCount = commentRepository
                .findById(Objects.requireNonNull(testComment.getId()))
                .get()
                .getLikeCount();
        RecordCommentLikeRequest request =
                RecordCommentLikeRequest.builder().likeStatus(LikeStatus.LIKE).build();

        // When - 다시 좋아요 요청
        Response response = given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .contentType(ContentType.JSON)
                .body(request)
                .when()
                .post("/api/comments/" + testComment.getId() + "/like");

        // Then - 200 OK 응답
        response.then().statusCode(HttpStatus.OK.value());

        // Then - likeCount 변화 없음
        Comment updatedComment = commentRepository
                .findById(Objects.requireNonNull(testComment.getId()))
                .get();
        assertThat(updatedComment.getLikeCount()).isEqualTo(initialLikeCount);
    }

    @Test
    @DisplayName("댓글 좋아요 실패 - 인증되지 않은 사용자")
    void recordLike_withoutAuthentication_shouldReturnUnauthorized() {
        // Given - 좋아요 요청 데이터
        RecordCommentLikeRequest request =
                RecordCommentLikeRequest.builder().likeStatus(LikeStatus.LIKE).build();

        // When - 인증 헤더 없이 요청
        Response response = given().contentType(ContentType.JSON)
                .body(request)
                .when()
                .post("/api/comments/" + testComment.getId() + "/like");

        // Then - 401 Unauthorized 응답
        response.then().statusCode(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    @DisplayName("댓글 좋아요 실패 - 존재하지 않는 댓글")
    void recordLike_withNonExistentComment_shouldReturnNotFound() {
        // Given - 존재하지 않는 댓글 ID
        UUID nonExistentCommentId = UUID.randomUUID();
        RecordCommentLikeRequest request =
                RecordCommentLikeRequest.builder().likeStatus(LikeStatus.LIKE).build();

        // When - 좋아요 요청
        Response response = given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .contentType(ContentType.JSON)
                .body(request)
                .when()
                .post("/api/comments/" + nonExistentCommentId + "/like");

        // Then - 404 Not Found 응답
        response.then().statusCode(HttpStatus.NOT_FOUND.value());
    }
}

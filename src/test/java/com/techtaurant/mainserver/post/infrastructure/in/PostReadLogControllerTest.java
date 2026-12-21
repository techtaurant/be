package com.techtaurant.mainserver.post.infrastructure.in;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.Unit;
import com.techtaurant.mainserver.post.dto.RecordPostReadRequest;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostReadLog;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostReadLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import io.restassured.RestAssured;
import io.restassured.common.mapper.TypeRef;
import io.restassured.http.ContentType;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("게시물 읽음 표시 API")
class PostReadLogControllerTest extends IntegrationTest {
    @Autowired
    private PostReadLogRepository postReadLogRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User testUser;
    private Post testPost;
    private String accessToken;

    @BeforeEach
    void setup() {
        // Cleanup in correct order (foreign key constraints)
        postReadLogRepository.deleteAllInBatch();
        postRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();

        // Create test user
        testUser = userRepository.save(User.builder()
                .name("Test User")
                .email("test@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("test-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.jpg")
                .build());

        // Create test category
        Category testCategory = categoryRepository.save(Category.builder()
                .user(testUser)
                .name("테스트 카테고리")
                .path("테스트 카테고리")
                .depth(1)
                .build());

        // Create test post
        testPost = postRepository.save(Post.builder()
                .title("테스트 게시물")
                .content("테스트 내용")
                .author(testUser)
                .category(testCategory)
                .status(PostStatusEnum.PUBLISHED)
                .build());

        // Generate JWT token
        accessToken = jwtTokenProvider.createAccessToken(Objects.requireNonNull(testUser.getId()), testUser.getRole());
    }

    @Test
    @DisplayName("읽음 표시 성공 - isRead=true로 요청하면 읽음 기록이 생성된다")
    void toggleReadStatus_markAsRead_shouldCreateReadLog() {
        // Given: 읽음 기록이 없는 상태
        RecordPostReadRequest request =
                RecordPostReadRequest.builder().isRead(true).build();

        // When: POST /api/posts/{postId}/read-logs 호출
        ApiResponse<Unit> response = RestAssured.given()
                .contentType(ContentType.JSON)
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .body(request)
                .when()
                .post("/api/posts/" + testPost.getId() + "/read-logs")
                .then()
                .statusCode(200)
                .extract()
                .as(new TypeRef<ApiResponse<Unit>>() {});

        // Then: 응답 성공 확인
        assertNotNull(response);
        assertEquals(200, response.getStatus());

        // Then: DB에 읽음 기록 생성 확인
        PostReadLog readLog = postReadLogRepository.findByPostIdAndUserId(
                Objects.requireNonNull(testPost.getId()), Objects.requireNonNull(testUser.getId()));
        assertNotNull(readLog, "읽음 기록이 DB에 생성되어야 함");
    }

    @Test
    @DisplayName("안읽음 표시 성공 - isRead=false로 요청하면 읽음 기록이 삭제된다")
    void toggleReadStatus_markAsUnread_shouldDeleteReadLog() {
        // Given: 사용자가 게시물을 읽음 표시한 상태
        PostReadLog readLog = postReadLogRepository.save(PostReadLog.builder()
                .postId(Objects.requireNonNull(testPost.getId()))
                .user(testUser)
                .build());
        UUID readLogId = Objects.requireNonNull(readLog.getId());
        RecordPostReadRequest request =
                RecordPostReadRequest.builder().isRead(false).build();

        // When: POST /api/posts/{postId}/read-logs 호출 (isRead=false)
        ApiResponse<Unit> response = RestAssured.given()
                .contentType(ContentType.JSON)
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .body(request)
                .when()
                .post("/api/posts/" + testPost.getId() + "/read-logs")
                .then()
                .statusCode(200)
                .extract()
                .as(new TypeRef<ApiResponse<Unit>>() {});

        // Then: 응답 성공 확인
        assertNotNull(response);
        assertEquals(200, response.getStatus());

        // Then: DB에서 읽음 기록이 삭제되었는지 확인
        Optional<PostReadLog> deletedLog = postReadLogRepository.findById(readLogId);
        assertFalse(deletedLog.isPresent(), "읽음 기록이 DB에서 삭제되어야 함");
    }

    @Test
    @DisplayName("읽음 표시 실패 - 존재하지 않는 게시물 ID로 요청하면 404 반환")
    void toggleReadStatus_withNonExistentPost_shouldReturn404() {
        // Given: 존재하지 않는 게시물 ID
        UUID nonExistentPostId = UUID.randomUUID();
        RecordPostReadRequest request =
                RecordPostReadRequest.builder().isRead(true).build();

        // When: POST 요청
        ApiResponse<Unit> response = RestAssured.given()
                .contentType(ContentType.JSON)
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .body(request)
                .when()
                .post("/api/posts/" + nonExistentPostId + "/read-logs")
                .then()
                .statusCode(404)
                .extract()
                .as(new TypeRef<ApiResponse<Unit>>() {});

        // Then: 에러 응답 확인
        assertNotNull(response);
        assertEquals(2001, response.getStatus(), "POST_NOT_FOUND 에러 코드 (2001)가 반환되어야 함");
        assertNotNull(response.getMessage());
    }

    @Test
    @DisplayName("읽음 표시 실패 - JWT 토큰 없이 요청하면 401 반환")
    void toggleReadStatus_withoutAuthentication_shouldReturn401() {
        // Given: 읽음 요청
        RecordPostReadRequest request =
                RecordPostReadRequest.builder().isRead(true).build();

        // When: 인증 헤더 없이 POST 요청
        RestAssured.given()
                .contentType(ContentType.JSON)
                .body(request)
                .when()
                .post("/api/posts/" + testPost.getId() + "/read-logs")
                .then()
                .statusCode(401);
    }

    @Test
    @DisplayName("멱등성 보장 - 이미 읽음 상태에서 다시 읽음 요청 시 정상 처리")
    void toggleReadStatus_duplicateRead_shouldSucceed() {
        // Given: 이미 읽음 표시한 상태
        postReadLogRepository.save(PostReadLog.builder()
                .postId(Objects.requireNonNull(testPost.getId()))
                .user(testUser)
                .build());
        RecordPostReadRequest request =
                RecordPostReadRequest.builder().isRead(true).build();

        // When: 다시 읽음 표시 요청
        ApiResponse<Unit> response = RestAssured.given()
                .contentType(ContentType.JSON)
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .body(request)
                .when()
                .post("/api/posts/" + testPost.getId() + "/read-logs")
                .then()
                .statusCode(200)
                .extract()
                .as(new TypeRef<ApiResponse<Unit>>() {});

        // Then: 정상 응답
        assertNotNull(response);
        assertEquals(200, response.getStatus());

        // Then: 읽음 기록은 여전히 1개
        boolean exists = postReadLogRepository.existsByPostIdAndUserId(
                Objects.requireNonNull(testPost.getId()), Objects.requireNonNull(testUser.getId()));
        assertTrue(exists, "읽음 기록이 유지되어야 함");
    }
}

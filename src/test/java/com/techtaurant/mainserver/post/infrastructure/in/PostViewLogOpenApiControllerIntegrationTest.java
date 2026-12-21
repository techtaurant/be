package com.techtaurant.mainserver.post.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

@DisplayName("PostViewLogOpenApiController 통합 테스트")
class PostViewLogOpenApiControllerIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User author;
    private String accessToken;

    @BeforeEach
    void setUpTestData() {
        postRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();

        author = userRepository.save(User.builder()
                .name("작성자")
                .email("writer-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("writer-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.jpg")
                .build());
        accessToken = jwtTokenProvider.createAccessToken(Objects.requireNonNull(author.getId()), author.getRole());
    }

    @Test
    @DisplayName("비로그인 사용자도 조회 로그를 기록하고 조회수를 증가시킬 수 있다")
    void recordPostView_anonymous_incrementsViewCount() {
        // given
        Post post = createPost();

        // when & then
        given().header("X-Forwarded-For", "203.0.113.10")
                .header("User-Agent", "JUnit")
                .when()
                .post("/open-api/posts/" + post.getId() + "/view-logs")
                .then()
                .statusCode(HttpStatus.OK.value());

        Post updatedPost =
                postRepository.findById(Objects.requireNonNull(post.getId())).orElseThrow();
        assertThat(updatedPost.getViewCount()).isEqualTo(1L);
    }

    @Test
    @DisplayName("로그인 사용자가 조회 로그를 기록하면 조회수가 증가한다")
    void recordPostView_authenticated_incrementsViewCount() {
        // given
        Post post = createPost();

        // when & then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .post("/open-api/posts/" + post.getId() + "/view-logs")
                .then()
                .statusCode(HttpStatus.OK.value());

        Post updatedPost =
                postRepository.findById(Objects.requireNonNull(post.getId())).orElseThrow();
        assertThat(updatedPost.getViewCount()).isEqualTo(1L);
    }

    @Test
    @DisplayName("존재하지 않는 게시물 조회 로그 기록 요청은 404를 반환한다")
    void recordPostView_notFound_returnsNotFound() {
        // given
        UUID postId = UUID.randomUUID();

        // when & then
        given().when().post("/open-api/posts/" + postId + "/view-logs").then().statusCode(HttpStatus.NOT_FOUND.value());
    }

    @Test
    @DisplayName("비로그인 사용자는 비공개 게시물 조회 로그를 기록할 수 없다")
    void recordPostView_anonymousPrivatePost_returnsNotFound() {
        // given
        Post post = createPost(PostStatusEnum.PRIVATE);

        // when & then
        given().when()
                .post("/open-api/posts/" + post.getId() + "/view-logs")
                .then()
                .statusCode(HttpStatus.NOT_FOUND.value());

        Post updatedPost =
                postRepository.findById(Objects.requireNonNull(post.getId())).orElseThrow();
        assertThat(updatedPost.getViewCount()).isZero();
    }

    private Post createPost() {
        return createPost(PostStatusEnum.PUBLISHED);
    }

    private Post createPost(PostStatusEnum status) {
        return postRepository.save(Post.builder()
                .title("조회 로그 게시물")
                .content("본문")
                .author(author)
                .status(status)
                .build());
    }
}

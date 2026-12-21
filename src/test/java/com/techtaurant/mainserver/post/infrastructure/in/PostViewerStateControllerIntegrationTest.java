package com.techtaurant.mainserver.post.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostLikeLog;
import com.techtaurant.mainserver.post.entity.PostReadLog;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.PostLikeLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostReadLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserBan;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

@DisplayName("PostViewerStateController 통합 테스트")
class PostViewerStateControllerIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserBanRepository userBanRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private PostReadLogRepository postReadLogRepository;

    @Autowired
    private PostLikeLogRepository postLikeLogRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User viewer;
    private User author;
    private User bannedAuthor;
    private String accessToken;

    @BeforeEach
    void setUpTestData() {
        userBanRepository.deleteAllInBatch();
        postLikeLogRepository.deleteAllInBatch();
        postReadLogRepository.deleteAllInBatch();
        postRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();

        viewer = createUser("조회자");
        author = createUser("작성자");
        bannedAuthor = createUser("차단 작성자");
        accessToken = jwtTokenProvider.createAccessToken(Objects.requireNonNull(viewer.getId()), viewer.getRole());
    }

    @Test
    @DisplayName("비로그인 사용자는 게시물 사용자 상태를 조회할 수 없다")
    void getPostViewerStates_anonymous_returnsUnauthorized() {
        // given
        Post post = createPost(author);

        // when & then
        given().queryParam("postIds", post.getId())
                .when()
                .get("/api/posts/me/states")
                .then()
                .statusCode(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    @DisplayName("로그인 사용자는 게시물별 읽음, 좋아요, 차단 상태를 조회한다")
    void getPostViewerStates_authenticated_returnsViewerStates() {
        // given
        Post readPost = createPost(author);
        Post bannedPost = createPost(bannedAuthor);
        postReadLogRepository.save(PostReadLog.builder()
                .postId(Objects.requireNonNull(readPost.getId()))
                .user(viewer)
                .build());
        postLikeLogRepository.save(
                PostLikeLog.builder().post(readPost).user(viewer).isLiked(true).build());
        userBanRepository.save(
                UserBan.builder().user(viewer).bannedUser(bannedAuthor).build());

        // when & then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .queryParam("postIds", bannedPost.getId(), readPost.getId())
                .when()
                .get("/api/posts/me/states")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.find { it.postId == '" + bannedPost.getId() + "' }.isBanned", equalTo(true))
                .body("data.find { it.postId == '" + bannedPost.getId() + "' }.isRead", equalTo(false))
                .body("data.find { it.postId == '" + bannedPost.getId() + "' }.likeStatus", equalTo("NONE"))
                .body("data.find { it.postId == '" + readPost.getId() + "' }.isBanned", equalTo(false))
                .body("data.find { it.postId == '" + readPost.getId() + "' }.isRead", equalTo(true))
                .body("data.find { it.postId == '" + readPost.getId() + "' }.likeStatus", equalTo("LIKE"));
    }

    private User createUser(String name) {
        return userRepository.save(User.builder()
                .name(name)
                .email(UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("google-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.jpg")
                .build());
    }

    private Post createPost(User author) {
        return postRepository.save(Post.builder()
                .title("게시물")
                .content("본문")
                .author(author)
                .status(PostStatusEnum.PUBLISHED)
                .build());
    }
}

package com.techtaurant.mainserver.user.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;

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

@DisplayName("UserPostController 통합 테스트")
class UserPostControllerIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User author;
    private User otherUser;
    private String authorAccessToken;

    @BeforeEach
    void setUpTestData() {
        author = createUser("작성자");
        otherUser = createUser("다른 사용자");
        authorAccessToken =
                jwtTokenProvider.createAccessToken(Objects.requireNonNull(author.getId()), author.getRole());
    }

    @Test
    @DisplayName("비로그인 사용자는 내 게시물 목록을 조회할 수 없다")
    void getMyPosts_anonymous_returnsUnauthorized() {
        // when & then
        given().when().get("/api/users/me/posts").then().statusCode(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    @DisplayName("내 게시물 목록은 내 PUBLISHED/PRIVATE 게시물만 반환한다")
    void getMyPosts_returnsOwnPublishedAndPrivatePostsOnly() {
        // given
        Post publishedPost = createPost(author, "공개 게시물", PostStatusEnum.PUBLISHED);
        Post privatePost = createPost(author, "비공개 게시물", PostStatusEnum.PRIVATE);
        Post draftPost = createPost(author, "임시 저장 게시물", PostStatusEnum.DRAFT);
        Post otherPost = createPost(otherUser, "다른 사용자 게시물", PostStatusEnum.PUBLISHED);

        // when & then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, authorAccessToken)
                .when()
                .get("/api/users/me/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body(
                        "data.content.id",
                        hasItems(String.valueOf(publishedPost.getId()), String.valueOf(privatePost.getId())))
                .body("data.content.id", not(hasItem(String.valueOf(draftPost.getId()))))
                .body("data.content.id", not(hasItem(String.valueOf(otherPost.getId()))))
                .body("data.content.find { it.id == '" + publishedPost.getId() + "' }.status", equalTo("PUBLISHED"))
                .body("data.content.find { it.id == '" + privatePost.getId() + "' }.status", equalTo("PRIVATE"))
                .body(
                        "data.content.find { it.id == '" + privatePost.getId() + "' }.authorName",
                        equalTo(author.getName()))
                .body("data.content.find { it.id == '" + privatePost.getId() + "' }.viewCount", equalTo(0));
    }

    @Test
    @DisplayName("내 게시물 상세는 PRIVATE 게시물을 반환하고 조회수를 증가시키지 않는다")
    void getMyPostDetail_privatePost_returnsDetailWithoutIncrementingViewCount() {
        // given
        Post privatePost = postRepository.save(Post.builder()
                .title("비공개 게시물")
                .content("비공개 본문")
                .author(author)
                .status(PostStatusEnum.PRIVATE)
                .viewCount(7L)
                .build());

        // when & then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, authorAccessToken)
                .when()
                .get("/api/users/me/posts/" + privatePost.getId())
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.id", equalTo(String.valueOf(privatePost.getId())))
                .body("data.content", equalTo("비공개 본문"))
                .body("data.status", equalTo("PRIVATE"))
                .body("data.author.id", equalTo(String.valueOf(author.getId())))
                .body("data.author.name", equalTo(author.getName()))
                .body("data.viewCount", equalTo(7))
                .body("data.attachmentPresignedUrls", hasSize(0));

        Post updatedPost = postRepository
                .findById(Objects.requireNonNull(privatePost.getId()))
                .orElseThrow();
        assertThat(updatedPost.getViewCount()).isEqualTo(7L);
    }

    @Test
    @DisplayName("다른 사용자의 게시물은 내 게시물 상세에서 조회할 수 없다")
    void getMyPostDetail_otherUserPost_returnsNotFound() {
        // given
        Post otherPost = createPost(otherUser, "다른 사용자 게시물", PostStatusEnum.PUBLISHED);

        // when & then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, authorAccessToken)
                .when()
                .get("/api/users/me/posts/" + otherPost.getId())
                .then()
                .statusCode(HttpStatus.NOT_FOUND.value());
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

    private Post createPost(User author, String title, PostStatusEnum status) {
        return postRepository.save(Post.builder()
                .title(title)
                .content("본문")
                .author(author)
                .status(status)
                .build());
    }
}

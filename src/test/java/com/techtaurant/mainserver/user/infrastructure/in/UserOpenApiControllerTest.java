package com.techtaurant.mainserver.user.infrastructure.in;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.post.dto.CategoryResponse;
import com.techtaurant.mainserver.post.dto.PostListItemResponse;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.dto.UserResponse;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import io.restassured.RestAssured;
import io.restassured.common.mapper.TypeRef;
import io.restassured.response.Response;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("사용자 검색 API")
class UserOpenApiControllerTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @BeforeEach
    void setup() {
        postRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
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

    private Category createCategory(User user, String name, String path, int depth) {
        return createCategory(user, name, path, depth, null);
    }

    private Category createCategory(User user, String name, String path, int depth, Category parent) {
        return categoryRepository.save(Category.builder()
                .user(user)
                .name(name)
                .path(path)
                .depth(depth)
                .parent(parent)
                .build());
    }

    private Post createPost(User author, String title, Category category) {
        return postRepository.save(Post.builder()
                .title(title)
                .content("게시물 내용")
                .author(author)
                .category(category)
                .status(PostStatusEnum.PUBLISHED)
                .build());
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

    @Nested
    @DisplayName("입력값 검증")
    class ValidationTest {
        @Test
        @DisplayName("빈 문자열로 검색하면 400을 반환한다")
        void whenNameIsEmpty_thenReturn400() {
            // given
            // 검색어 없이 빈 문자열 전달

            // when
            int statusCode = RestAssured.given()
                    .queryParam("name", "")
                    .when()
                    .get("/open-api/users/search")
                    .then()
                    .extract()
                    .statusCode();

            // then
            assertEquals(400, statusCode, "빈 문자열 검색은 400을 반환해야 한다");
        }

        @Test
        @DisplayName("공백만 있는 문자열로 검색하면 400을 반환한다")
        void whenNameIsBlank_thenReturn400() {
            // given
            // 공백 문자만으로 구성된 검색어 전달

            // when
            int statusCode = RestAssured.given()
                    .queryParam("name", "   ")
                    .when()
                    .get("/open-api/users/search")
                    .then()
                    .extract()
                    .statusCode();

            // then
            assertEquals(400, statusCode, "공백만 있는 검색어는 400을 반환해야 한다");
        }
    }

    @Nested
    @DisplayName("정상 검색")
    class SearchTest {
        @Test
        @DisplayName("유효한 이름으로 검색하면 매칭되는 사용자 목록을 반환한다")
        void whenNameIsValid_thenReturnMatchingUsers() {
            // given
            userRepository.save(User.builder()
                    .name("김테크")
                    .email("kim@example.com")
                    .provider(OAuthProvider.GOOGLE)
                    .identifier("google-" + UUID.randomUUID())
                    .role(UserRole.USER)
                    .profileImageUrl("https://example.com/profile.jpg")
                    .build());
            userRepository.save(User.builder()
                    .name("이개발")
                    .email("lee@example.com")
                    .provider(OAuthProvider.GOOGLE)
                    .identifier("google-" + UUID.randomUUID())
                    .role(UserRole.USER)
                    .profileImageUrl("https://example.com/profile.jpg")
                    .build());

            // when
            ApiResponse<List<UserResponse>> response = RestAssured.given()
                    .queryParam("name", "테크")
                    .when()
                    .get("/open-api/users/search")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<List<UserResponse>>>() {});

            // then
            List<UserResponse> users = Objects.requireNonNull(response.getData());
            assertEquals(1, users.size(), "검색어와 매칭되는 사용자 1명이 반환되어야 한다");
            assertEquals("김테크", users.get(0).getName());
        }

        @Test
        @DisplayName("존재하지 않는 이름으로 검색하면 빈 목록을 반환한다")
        void whenNameDoesNotMatch_thenReturnEmptyList() {
            // given
            userRepository.save(User.builder()
                    .name("김테크")
                    .email("kim@example.com")
                    .provider(OAuthProvider.GOOGLE)
                    .identifier("google-" + UUID.randomUUID())
                    .role(UserRole.USER)
                    .profileImageUrl("https://example.com/profile.jpg")
                    .build());

            // when
            ApiResponse<List<UserResponse>> response = RestAssured.given()
                    .queryParam("name", "존재하지않는이름xyz")
                    .when()
                    .get("/open-api/users/search")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<List<UserResponse>>>() {});

            // then
            assertTrue(Objects.requireNonNull(response.getData()).isEmpty(), "매칭되는 사용자가 없으면 빈 목록이 반환되어야 한다");
        }
    }

    @Test
    @DisplayName("사용자 프로필 표시 데이터를 사용자 ID 순서대로 조회한다")
    void getUserProfileImages_returnsProfileImageUrlsInRequestOrder() {
        // given
        User firstUser = createUser("첫 번째 사용자");
        User secondUser = createUser("두 번째 사용자");

        // when
        Response response = RestAssured.given()
                .queryParam("userIds", secondUser.getId(), firstUser.getId(), UUID.randomUUID())
                .when()
                .get("/open-api/users/profile-images")
                .then()
                .statusCode(200)
                .extract()
                .response();

        // then
        assertEquals(
                List.of(String.valueOf(secondUser.getId()), String.valueOf(firstUser.getId())),
                response.jsonPath().<String>getList("data.userId"));
        assertEquals(secondUser.getName(), response.jsonPath().getString("data[0].authorName"));
        assertEquals(firstUser.getName(), response.jsonPath().getString("data[1].authorName"));
        assertEquals(secondUser.getProfileImageUrl(), response.jsonPath().getString("data[0].profileImageUrl"));
        assertEquals(firstUser.getProfileImageUrl(), response.jsonPath().getString("data[1].profileImageUrl"));
    }

    @Nested
    @DisplayName("사용자 게시물 목록 조회")
    class UserPostsTest {
        @Test
        @DisplayName("카테고리가 있는 게시물 조회 시 category 정보가 함께 반환된다")
        void getPostsByUserId_withCategory_returnsCategoryInResponse() {
            // given
            User author = createUser("김테크");
            Category rootCategory = createCategory(author, "백엔드", "backend", 1);
            Category childCategory = createCategory(author, "Kotlin", "backend/kotlin", 2, rootCategory);
            Post post = createPost(author, "카테고리 포함 게시물", childCategory);

            // when
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .when()
                    .get("/open-api/users/" + author.getId() + "/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // then
            PostListItemResponse returnedPost =
                    singleElement(Objects.requireNonNull(response.getData()).getContent().stream()
                            .filter(listedPost -> Objects.equals(listedPost.getId(), post.getId()))
                            .toList());
            CategoryResponse returnedCategory = returnedPost.getCategory();
            assertEquals(childCategory.getId(), returnedCategory == null ? null : returnedCategory.getId());
            assertEquals(childCategory.getName(), returnedCategory == null ? null : returnedCategory.getName());
            assertEquals(childCategory.getPath(), returnedCategory == null ? null : returnedCategory.getPath());
            // int와 null이 섞인 조건식을 인자로 바로 넘기면 assertEquals 오버로드가 모호해질 수 있어 Integer 변수로 받는다.
            Integer returnedCategoryDepth = returnedCategory == null ? null : returnedCategory.getDepth();
            assertEquals(childCategory.getDepth(), returnedCategoryDepth);
            assertEquals(rootCategory.getId(), returnedCategory == null ? null : returnedCategory.getParentId());
        }
    }
}

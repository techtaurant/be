package com.techtaurant.mainserver.post.infrastructure.in;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.post.dto.PostListItemResponse;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostDailyStats;
import com.techtaurant.mainserver.post.entity.Tag;
import com.techtaurant.mainserver.post.infrastructure.out.PostDailyStatsRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import io.restassured.RestAssured;
import io.restassured.common.mapper.TypeRef;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("게시물 목록 조회 API")
class PostControllerTest extends IntegrationTest {
    @Autowired
    private PostRepository postRepository;

    @Autowired
    private PostDailyStatsRepository postDailyStatsRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TagRepository tagRepository;

    private User testUser;
    private List<Post> testPosts;

    @BeforeEach
    void setup() {
        postDailyStatsRepository.deleteAllInBatch();
        postRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();

        // Given: 테스트 사용자 생성
        testUser = userRepository.save(User.builder()
                .name("Test User")
                .email("test@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("test-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.jpg")
                .build());

        // Given: 다양한 통계를 가진 테스트 게시물 생성
        testPosts = createTestPosts();
    }

    @Nested
    @DisplayName("정렬 기준별 게시물 로딩 검증")
    class SortTypeTest {
        @Test
        @DisplayName("LATEST - 최신순으로 정렬된 게시물이 로딩되어야 한다")
        void whenSortByLatest_thenPostsOrderedByCreatedAtDesc() {
            // When: 최신순 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("sort", "LATEST")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 최신 게시물부터 순서대로 정렬되어 있어야 함
            List<PostListItemResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size());

            // 가장 최신 게시물이 먼저 와야 함
            assertEquals(testPosts.get(2).getId(), content.get(0).getId(), "가장 최신 게시물이 첫 번째여야 함");
            assertEquals(testPosts.get(1).getId(), content.get(1).getId());
            assertEquals(testPosts.get(0).getId(), content.get(2).getId(), "가장 오래된 게시물이 마지막이어야 함");
        }

        @Test
        @DisplayName("UPDATED - 최근 수정순으로 정렬된 게시물이 로딩되어야 한다")
        void whenSortByUpdated_thenPostsOrderedByUpdatedAtDesc() {
            // Given: 가장 오래된 게시물을 다시 저장해 수정일만 가장 최신으로 만든다
            postRepository.saveAndFlush(testPosts.get(0));

            // When: 최근 수정순 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("sort", "UPDATED")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 방금 수정한 게시물이 작성일과 무관하게 첫 번째여야 함
            List<PostListItemResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size());
            assertEquals(testPosts.get(0).getId(), content.get(0).getId(), "방금 수정한 게시물이 첫 번째여야 함");
            assertEquals(testPosts.get(2).getId(), content.get(1).getId());
            assertEquals(testPosts.get(1).getId(), content.get(2).getId());
        }

        @Test
        @DisplayName("VIEW - 조회수 기준으로 정렬된 게시물이 로딩되어야 한다")
        void whenSortByView_thenPostsOrderedByViewCountDesc() {
            // When: 조회수 기준 정렬 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("sort", "VIEW")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 조회수가 높은 순서대로 정렬되어 있어야 함
            List<PostListItemResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size());

            // 조회수가 100인 게시물이 가장 먼저 와야 함
            assertEquals(100L, content.get(0).getViewCount(), "조회수 100인 게시물이 첫 번째여야 함");
            assertEquals(50L, content.get(1).getViewCount());
            assertEquals(10L, content.get(2).getViewCount());

            // 조회수가 같은 경우 최신순으로 정렬되어야 함
            assertTrue(content.get(0).getViewCount() >= content.get(1).getViewCount());
            assertTrue(content.get(1).getViewCount() >= content.get(2).getViewCount());
        }

        @Test
        @DisplayName("LIKE - 좋아요수 기준으로 정렬된 게시물이 로딩되어야 한다")
        void whenSortByLike_thenPostsOrderedByLikeCountDesc() {
            // When: 좋아요수 기준 정렬 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("sort", "LIKE")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 좋아요수가 높은 순서대로 정렬되어 있어야 함
            List<PostListItemResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size());

            // 좋아요수가 내림차순으로 정렬되어야 함
            assertTrue(content.get(0).getLikeCount() >= content.get(1).getLikeCount());
            assertTrue(content.get(1).getLikeCount() >= content.get(2).getLikeCount());
        }

        @Test
        @DisplayName("COMMENT - 댓글수 기준으로 정렬된 게시물이 로딩되어야 한다")
        void whenSortByComment_thenPostsOrderedByCommentCountDesc() {
            // When: 댓글수 기준 정렬 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("sort", "COMMENT")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 댓글수가 높은 순서대로 정렬되어 있어야 함
            List<PostListItemResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size());

            // 댓글수가 내림차순으로 정렬되어야 함
            assertTrue(content.get(0).getCommentCount() >= content.get(1).getCommentCount());
            assertTrue(content.get(1).getCommentCount() >= content.get(2).getCommentCount());
        }
    }

    @Nested
    @DisplayName("기간 필터별 게시물 로딩 검증")
    class PeriodFilterTest {
        @Test
        @DisplayName("WEEK - 최근 7일 내의 게시물만 로딩되어야 한다")
        void whenPeriodIsWeek_thenOnlyLastSevenDaysPostsLoaded() {
            // When: 1주일 기간 필터로 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("period", "WEEK")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 최근 7일 이내의 게시물만 로드되어야 함
            List<PostListItemResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(2, content.size(), "최근 7일 내 게시물은 2개여야 함");
        }

        @Test
        @DisplayName("MONTH - 최근 30일 내의 게시물만 로딩되어야 한다")
        void whenPeriodIsMonth_thenOnlyLastThirtyDaysPostsLoaded() {
            // When: 1개월 기간 필터로 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("period", "MONTH")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 최근 30일 이내의 게시물만 로드되어야 함
            List<PostListItemResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(2, content.size(), "최근 30일 내 게시물은 2개여야 함");
        }

        @Test
        @DisplayName("YEAR - 최근 365일 내의 게시물만 로딩되어야 한다")
        void whenPeriodIsYear_thenOnlyLastYearPostsLoaded() {
            // When: 1년 기간 필터로 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("period", "YEAR")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 최근 365일 이내의 모든 게시물이 로드되어야 함
            List<PostListItemResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size(), "최근 365일 내 게시물은 3개여야 함");
        }

        @Test
        @DisplayName("ALL - 모든 게시물이 로딩되어야 한다")
        void whenPeriodIsAll_thenAllPostsLoaded() {
            // When: 기간 필터 없이 조회 (기본값 ALL)
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 모든 게시물이 로드되어야 함
            List<PostListItemResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size(), "총 3개의 게시물이 로드되어야 함");
        }
    }

    @Nested
    @DisplayName("기본 게시물 조회 검증")
    class BasicPostLoadingTest {
        @Test
        @DisplayName("게시물 기본 정보가 올바르게 로딩되어야 한다")
        void whenGetPosts_thenPostDataLoadedCorrectly() {
            // When: 게시물 목록 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 게시물의 기본 정보가 올바르게 로드되어야 함
            List<PostListItemResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            PostListItemResponse firstPost = content.get(0);

            assertNotNull(firstPost.getId());
            assertNotNull(firstPost.getTitle());
            assertNotNull(firstPost.getAuthorName());
            assertNotNull(firstPost.getCreatedAt());
            assertEquals("Test User", firstPost.getAuthorName(), "작성자 이름이 올바르게 로드되어야 함");
        }

        @Test
        @DisplayName("태그 정보가 올바르게 로딩되어야 한다")
        void whenGetPosts_thenTagDataLoadedCorrectly() {
            // When: 게시물 목록 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 태그 정보가 올바르게 로드되어야 함
            List<PostListItemResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            PostListItemResponse firstPost = content.get(0);

            assertNotNull(firstPost.getTags());
            assertTrue(!firstPost.getTags().isEmpty(), "태그가 로드되어야 함");
            assertTrue(firstPost.getTags().stream().allMatch(tag -> tag.getId() != null), "태그 ID가 모두 로드되어야 함");
            assertTrue(
                    firstPost.getTags().stream().allMatch(tag -> !UnicodeWhitespace.isBlank(tag.getName())),
                    "태그 이름이 모두 로드되어야 함");
        }

        @Test
        @DisplayName("통계 정보(조회수, 좋아요, 댓글)가 올바르게 로딩되어야 한다")
        void whenGetPosts_thenStatsDataLoadedCorrectly() {
            // When: 게시물 목록 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 통계 정보가 올바르게 로드되어야 함
            List<PostListItemResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            for (PostListItemResponse post : content) {
                assertTrue(post.getViewCount() >= 0, "조회수는 음수가 아니어야 함");
                assertTrue(post.getLikeCount() >= 0, "좋아요수는 음수가 아니어야 함");
                assertTrue(post.getCommentCount() >= 0, "댓글수는 음수가 아니어야 함");
            }
        }

        @Test
        @DisplayName("게시물 내용이 최대 2000자로 함께 로딩되어야 한다")
        void whenGetPosts_thenContentLoadedWithMaxLength2000() {
            // Given - 길이가 다른 게시물 본문이 준비되어 있음

            // When - 게시물 목록 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then - 짧은 본문은 원문 그대로, 긴 본문은 2000자로 잘려야 함
            Map<UUID, PostListItemResponse> contentById = new LinkedHashMap<>();
            for (PostListItemResponse listedPost :
                    Objects.requireNonNull(response.getData()).getContent()) {
                contentById.put(listedPost.getId(), listedPost);
            }
            PostListItemResponse shortContentPost =
                    contentById.get(testPosts.get(1).getId());
            PostListItemResponse longContentPost =
                    contentById.get(testPosts.get(2).getId());

            assertNotNull(shortContentPost);
            assertEquals("짧은 본문", shortContentPost.getContent());

            assertNotNull(longContentPost);
            assertEquals(2000, longContentPost.getContent().length());
            assertEquals("가".repeat(2000), longContentPost.getContent());
        }
    }

    @Nested
    @DisplayName("페이지네이션 검증")
    class PaginationTest {
        @Test
        @DisplayName("첫 페이지 조회 시 nextCursor가 반환되어야 한다")
        void whenGetFirstPage_thenNextCursorReturned() {
            // When: 첫 페이지 조회 (size=1로 다음 페이지가 있도록 설정)
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("size", 1)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 다음 페이지가 있으면 nextCursor가 반환되어야 함
            assertTrue(Objects.requireNonNull(response.getData()).getHasNext(), "다음 페이지가 있어야 함");
            assertNotNull(Objects.requireNonNull(response.getData()).getNextCursor(), "nextCursor가 반환되어야 함");
            assertEquals(1, Objects.requireNonNull(response.getData()).getSize());
        }

        @Test
        @DisplayName("마지막 페이지 조회 시 nextCursor가 null이어야 한다")
        void whenGetLastPage_thenNextCursorIsNull() {
            // When: 충분한 크기로 모든 데이터를 한 번에 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("size", 100)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 마지막 페이지이므로 nextCursor가 null이어야 함
            assertTrue(!Objects.requireNonNull(response.getData()).getHasNext(), "다음 페이지가 없어야 함");
            assertEquals(null, Objects.requireNonNull(response.getData()).getNextCursor(), "nextCursor가 null이어야 함");
            assertEquals(3, Objects.requireNonNull(response.getData()).getSize());
        }

        @Test
        @DisplayName("커서를 이용한 다음 페이지 조회가 정확해야 한다")
        void whenGetPostsWithCursor_thenNextPageLoaded() {
            // When: 첫 페이지 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> firstPageResponse = RestAssured.given()
                    .queryParam("size", 1)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            UUID firstPagePostId = Objects.requireNonNull(firstPageResponse.getData())
                    .getContent()
                    .get(0)
                    .getId();
            String cursor = Objects.requireNonNull(firstPageResponse.getData()).getNextCursor();

            // When: 커서를 이용해 다음 페이지 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> secondPageResponse = RestAssured.given()
                    .queryParam("cursor", cursor)
                    .queryParam("size", 1)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 다음 페이지의 게시물이 첫 번째와 달라야 함
            UUID secondPagePostId = Objects.requireNonNull(secondPageResponse.getData())
                    .getContent()
                    .get(0)
                    .getId();
            assertEquals(1, Objects.requireNonNull(secondPageResponse.getData()).getSize());
            assertTrue(!Objects.equals(firstPagePostId, secondPagePostId), "다음 페이지의 게시물이 달라야 함");
        }
    }

    @Nested
    @DisplayName("필터 조합 검증")
    class CombinedFilterTest {
        @Test
        @DisplayName("태그 ID를 여러 개 전달하면 OR 조건으로 게시물이 조회되어야 한다")
        void whenFilterByMultipleTagIds_thenPostsMatchingAnyTagLoaded() {
            // Given: 각 게시물은 서로 다른 태그를 가진다
            UUID firstTagId = testPosts.get(0).getTags().iterator().next().getId();
            UUID thirdTagId = testPosts.get(2).getTags().iterator().next().getId();

            // When: 두 태그 ID를 함께 전달해 목록 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("tagIds", firstTagId, thirdTagId)
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 두 태그 중 하나라도 가진 게시물만 반환되어야 함
            Set<UUID> returnedIds = Objects.requireNonNull(response.getData()).getContent().stream()
                    .map(PostListItemResponse::getId)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            assertEquals(
                    new LinkedHashSet<>(Arrays.asList(
                            testPosts.get(0).getId(), testPosts.get(2).getId())),
                    returnedIds);
            assertTrue(Objects.requireNonNull(response.getData()).getContent().stream()
                    .noneMatch(listedPost ->
                            Objects.equals(listedPost.getId(), testPosts.get(1).getId())));
        }

        @Test
        @DisplayName("기간 필터와 정렬을 함께 적용하면 올바르게 로딩되어야 한다")
        void whenApplyBothPeriodAndSort_thenCorrectPostsLoaded() {
            // When: 최근 7일 내 일별 집계가 있는 게시물을 조회수 기준으로 정렬해서 조회
            ApiResponse<CursorPageResponse<PostListItemResponse>> response = RestAssured.given()
                    .queryParam("period", "WEEK")
                    .queryParam("sort", "VIEW")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<PostListItemResponse>>>() {});

            // Then: 게시물 작성일이 아니라 최근 일별 집계 데이터를 기준으로 필터링/정렬되어야 함
            List<PostListItemResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size(), "최근 7일 내 일별 집계가 있는 게시물은 3개여야 함");
            assertTrue(content.get(0).getViewCount() >= content.get(1).getViewCount(), "조회수 기준 내림차순 정렬되어야 함");
        }
    }

    /**
     * 테스트용 게시물 생성 헬퍼 메서드
     *
     * 3개의 게시물을 생성하되, 각각 다른 통계값과 생성 시간을 가짐
     * - 게시물 1: 10일 전, 조회수 10, 좋아요 5, 댓글 2
     * - 게시물 2: 5일 전, 조회수 50, 좋아요 25, 댓글 10
     * - 게시물 3: 1일 전, 조회수 100, 좋아요 50, 댓글 20
     */
    private List<Post> createTestPosts() {
        // 테스트용 태그 생성 (UUID로 고유성 보장)
        Tag tag1 = tagRepository.save(
                Tag.builder().name("kotlin-" + UUID.randomUUID()).build());
        Tag tag2 = tagRepository.save(
                Tag.builder().name("spring-" + UUID.randomUUID()).build());
        Tag tag3 = tagRepository.save(
                Tag.builder().name("test-" + UUID.randomUUID()).build());

        // 게시물 1: 50일 전 (YEAR 범위 내, WEEK/MONTH 범위 밖)
        Calendar post1Calendar = Calendar.getInstance();
        post1Calendar.add(Calendar.DAY_OF_YEAR, -50);
        post1Calendar.set(Calendar.HOUR_OF_DAY, 0);
        post1Calendar.set(Calendar.MINUTE, 0);
        post1Calendar.set(Calendar.SECOND, 0);
        post1Calendar.set(Calendar.MILLISECOND, 0);
        Instant post1CreatedAt = post1Calendar.toInstant();
        Post post1 = Post.builder()
                .title("Post 1 - 50 days ago")
                .content("Content 1")
                .author(testUser)
                .viewCount(10L)
                .likeCount(5L)
                .commentCount(2L)
                .build();
        post1.setCreatedAt(post1CreatedAt);

        // 게시물 2: 5일 전 (WEEK/MONTH/YEAR 범위 내)
        Calendar post2Calendar = Calendar.getInstance();
        post2Calendar.add(Calendar.DAY_OF_YEAR, -5);
        post2Calendar.set(Calendar.HOUR_OF_DAY, 0);
        post2Calendar.set(Calendar.MINUTE, 0);
        post2Calendar.set(Calendar.SECOND, 0);
        post2Calendar.set(Calendar.MILLISECOND, 0);
        Instant post2CreatedAt = post2Calendar.toInstant();
        Post post2 = Post.builder()
                .title("Post 2 - 5 days ago")
                .content("짧은 본문")
                .author(testUser)
                .viewCount(50L)
                .likeCount(25L)
                .commentCount(10L)
                .build();
        post2.setCreatedAt(post2CreatedAt);

        // 게시물 3: 1일 전 (WEEK/MONTH/YEAR 범위 내)
        Calendar post3Calendar = Calendar.getInstance();
        post3Calendar.add(Calendar.DAY_OF_YEAR, -1);
        post3Calendar.set(Calendar.HOUR_OF_DAY, 0);
        post3Calendar.set(Calendar.MINUTE, 0);
        post3Calendar.set(Calendar.SECOND, 0);
        post3Calendar.set(Calendar.MILLISECOND, 0);
        Instant post3CreatedAt = post3Calendar.toInstant();
        Post post3 = Post.builder()
                .title("Post 3 - 1 day ago")
                .content("가".repeat(2105))
                .author(testUser)
                .viewCount(100L)
                .likeCount(50L)
                .commentCount(20L)
                .build();
        post3.setCreatedAt(post3CreatedAt);

        List<Post> savedPosts = postRepository.saveAll(List.of(post1, post2, post3));

        // 저장 후 태그 추가
        savedPosts.get(0).getTags().add(tag1);
        savedPosts.get(1).getTags().add(tag2);
        savedPosts.get(2).getTags().add(tag3);

        List<Post> savedPostsWithTags = postRepository.saveAll(savedPosts);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        postDailyStatsRepository.saveAll(savedPostsWithTags.stream()
                .map(post -> PostDailyStats.builder()
                        .post(post)
                        .statDate(today)
                        .viewCount(post.getViewCount())
                        .likeCount(post.getLikeCount())
                        .commentCount(post.getCommentCount())
                        .build())
                .toList());

        return savedPostsWithTags;
    }
}

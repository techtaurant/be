package com.techtaurant.mainserver.post.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostDailyStats;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.PostDailyStatsRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserBan;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

@DisplayName("PostReadOpenApiController 통합 테스트")
class PostReadOpenApiControllerIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private PostDailyStatsRepository postDailyStatsRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private UserBanRepository userBanRepository;

    private User testUser;
    private User otherUser;
    private String accessToken;

    @BeforeEach
    void setUpTestData() {
        userBanRepository.deleteAllInBatch();
        postDailyStatsRepository.deleteAllInBatch();
        postRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
        testUser = userRepository.save(User.builder()
                .name("테스트사용자")
                .email("test@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("test-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.jpg")
                .build());

        otherUser = userRepository.save(User.builder()
                .name("다른사용자")
                .email("other@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("other-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/other-profile.jpg")
                .build());

        accessToken = jwtTokenProvider.createAccessToken(Objects.requireNonNull(testUser.getId()), testUser.getRole());
    }

    @Test
    @DisplayName("로그인 사용자가 게시물 목록 조회 시 본인의 PRIVATE 게시물이 포함된다")
    void getPosts_loggedInUser_includesOwnPrivatePost() {
        // given
        Post myPrivatePost = postRepository.save(Post.builder()
                .title("내 비공개 게시물")
                .content("비공개 내용")
                .author(testUser)
                .status(PostStatusEnum.PRIVATE)
                .build());
        Post myPublishedPost = postRepository.save(Post.builder()
                .title("내 공개 게시물")
                .content("공개 내용")
                .author(testUser)
                .status(PostStatusEnum.PUBLISHED)
                .build());
        Post otherPrivatePost = postRepository.save(Post.builder()
                .title("타인 비공개 게시물")
                .content("타인 비공개 내용")
                .author(otherUser)
                .status(PostStatusEnum.PRIVATE)
                .build());

        // when & then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content.id", hasItem(String.valueOf(myPrivatePost.getId())))
                .body("data.content.id", hasItem(String.valueOf(myPublishedPost.getId())))
                .body("data.content.id", not(hasItem(String.valueOf(otherPrivatePost.getId()))));
    }

    @Test
    @DisplayName("로그인 사용자가 게시물 목록 조회 시 본인의 DRAFT 게시물은 포함되지 않는다")
    void getPosts_loggedInUser_excludesOwnDraftPost() {
        // given
        Post myDraftPost = postRepository.save(Post.builder()
                .title("내 임시 저장 게시물")
                .content("임시 저장 내용")
                .author(testUser)
                .status(PostStatusEnum.DRAFT)
                .build());
        Post myPrivatePost = postRepository.save(Post.builder()
                .title("내 비공개 게시물")
                .content("비공개 내용")
                .author(testUser)
                .status(PostStatusEnum.PRIVATE)
                .build());
        Post myPublishedPost = postRepository.save(Post.builder()
                .title("내 공개 게시물")
                .content("공개 내용")
                .author(testUser)
                .status(PostStatusEnum.PUBLISHED)
                .build());

        // when & then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content.id", not(hasItem(String.valueOf(myDraftPost.getId()))))
                .body("data.content.id", hasItem(String.valueOf(myPrivatePost.getId())))
                .body("data.content.id", hasItem(String.valueOf(myPublishedPost.getId())));
    }

    @Test
    @DisplayName("로그인 사용자가 차단한 작성자의 게시물은 목록에서 제외된다")
    void getPosts_excludesBannedAuthorPosts() {
        // given
        Post visiblePost = postRepository.save(Post.builder()
                .title("보이는 게시물")
                .content("보이는 내용")
                .author(testUser)
                .status(PostStatusEnum.PUBLISHED)
                .build());
        Post bannedPost = postRepository.save(Post.builder()
                .title("숨겨질 게시물")
                .content("숨겨질 내용")
                .author(otherUser)
                .status(PostStatusEnum.PUBLISHED)
                .build());
        userBanRepository.save(
                UserBan.builder().user(testUser).bannedUser(otherUser).build());

        // when & then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content.id", hasItem(String.valueOf(visiblePost.getId())))
                .body("data.content.id", not(hasItem(String.valueOf(bannedPost.getId()))));
    }

    @Test
    @DisplayName("댓글순 30일 랭킹은 게시물 작성일이 아니라 기간 내 일별 댓글 집계 합계로 정렬하고 필터링한다")
    void getPosts_monthCommentRanking_usesRecentDailyStatsInsteadOfPostCreatedAt() {
        // given
        Post oldPostWithMoreRecentComments = createPublishedPost("오래됐지만 최근 댓글이 많은 게시물", 500L, 0L, 0L, 1L, "본문");
        createDailyStats(oldPostWithMoreRecentComments, 0L, 0L, 0L, 6L);
        createDailyStats(oldPostWithMoreRecentComments, 3L, 0L, 0L, 4L);

        Post oldPostWithFewerRecentComments = createPublishedPost("오래됐지만 최근 댓글이 있는 게시물", 400L, 0L, 0L, 999L, "본문");
        createDailyStats(oldPostWithFewerRecentComments, 2L, 0L, 0L, 5L);

        Post recentPostWithoutStats = createPublishedPost("최근 작성됐지만 집계가 없는 게시물", 1L, 0L, 0L, 2_000L, "본문");
        Post oldPostWithStaleStats = createPublishedPost("오래된 집계만 있는 게시물", 300L, 0L, 0L, 3_000L, "본문");
        createDailyStats(oldPostWithStaleStats, 31L, 0L, 0L, 100L);

        // when & then
        given().queryParam("period", "MONTH")
                .queryParam("sort", "COMMENT")
                .queryParam("size", 10)
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body(
                        "data.content.id",
                        contains(
                                String.valueOf(oldPostWithMoreRecentComments.getId()),
                                String.valueOf(oldPostWithFewerRecentComments.getId())))
                .body("data.content.id", not(hasItem(String.valueOf(recentPostWithoutStats.getId()))))
                .body("data.content.id", not(hasItem(String.valueOf(oldPostWithStaleStats.getId()))));
    }

    @Test
    @DisplayName("조회순 전체 랭킹은 post 누적 조회수가 아니라 일별 집계 전체 합계로 정렬한다")
    void getPosts_allViewRanking_usesDailyStatsTotalSum() {
        // given
        Post postWithMoreDailyStats = createPublishedPost("누적 조회수는 낮지만 전체 집계 조회수가 높은 게시물", 500L, 1L, 0L, 0L, "본문");
        createDailyStats(postWithMoreDailyStats, 100L, 7L, 0L, 0L);

        Post postWithFewerDailyStats = createPublishedPost("누적 조회수는 높지만 전체 집계 조회수가 낮은 게시물", 400L, 100L, 0L, 0L, "본문");
        createDailyStats(postWithFewerDailyStats, 1L, 3L, 0L, 0L);

        // when & then
        given().queryParam("period", "ALL")
                .queryParam("sort", "VIEW")
                .queryParam("size", 10)
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body(
                        "data.content.id",
                        contains(
                                String.valueOf(postWithMoreDailyStats.getId()),
                                String.valueOf(postWithFewerDailyStats.getId())));
    }

    @Test
    @DisplayName("댓글순 30일 랭킹 커서는 전체 누적 댓글수가 아니라 기간 내 일별 댓글 집계 합계로 다음 페이지를 조회한다")
    void getPosts_monthCommentRankingCursor_usesRecentDailyStatsSortValue() {
        // given
        Post firstPost = createPublishedPost("첫 페이지 게시물", 500L, 0L, 0L, 1L, "본문");
        createDailyStats(firstPost, 0L, 0L, 0L, 10L);

        Post secondPost = createPublishedPost("두 번째 페이지 첫 게시물", 400L, 0L, 0L, 999L, "본문");
        createDailyStats(secondPost, 0L, 0L, 0L, 5L);

        Post thirdPost = createPublishedPost("두 번째 페이지 둘째 게시물", 300L, 0L, 0L, 998L, "본문");
        createDailyStats(thirdPost, 0L, 0L, 0L, 1L);

        // when
        ExtractableResponse<Response> firstPageResponse = given().queryParam("period", "MONTH")
                .queryParam("sort", "COMMENT")
                .queryParam("size", 1)
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract();

        String cursor = firstPageResponse.path("data.nextCursor");

        ExtractableResponse<Response> secondPageResponse = given().queryParam("period", "MONTH")
                .queryParam("sort", "COMMENT")
                .queryParam("size", 2)
                .queryParam("cursor", cursor)
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract();

        // then
        assertThat(firstPageResponse.<List<String>>path("data.content.id"))
                .containsExactly(String.valueOf(firstPost.getId()));
        assertThat(cursor).isNotBlank();
        assertThat(secondPageResponse.<List<String>>path("data.content.id"))
                .containsExactly(String.valueOf(secondPost.getId()), String.valueOf(thirdPost.getId()));
    }

    @Test
    @DisplayName("로그인 사용자가 차단한 작성자의 게시물 상세 조회 시 404를 반환한다")
    void getPostDetail_bannedAuthor_returnsNotFound() {
        // given
        Post bannedPost = postRepository.save(Post.builder()
                .title("차단된 사용자의 게시물")
                .content("숨겨질 내용")
                .author(otherUser)
                .status(PostStatusEnum.PUBLISHED)
                .build());
        userBanRepository.save(
                UserBan.builder().user(testUser).bannedUser(otherUser).build());

        // when & then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .get("/open-api/posts/" + bannedPost.getId())
                .then()
                .statusCode(HttpStatus.NOT_FOUND.value());
    }

    @Test
    @DisplayName("게시물 상세 조회는 조회수를 증가시키지 않는다")
    void getPostDetail_doesNotIncrementViewCount() {
        // given
        Post post = postRepository.save(Post.builder()
                .title("조회수 분리 게시물")
                .content("조회 로그 기록은 view-logs API가 담당한다")
                .author(testUser)
                .viewCount(0L)
                .status(PostStatusEnum.PUBLISHED)
                .build());

        // when & then
        given().when().get("/open-api/posts/" + post.getId()).then().statusCode(HttpStatus.OK.value());

        Post updatedPost =
                postRepository.findById(Objects.requireNonNull(post.getId())).orElseThrow();
        assertThat(updatedPost.getViewCount()).isEqualTo(0L);
    }

    @Test
    @DisplayName("게시물 목록은 제목과 본문에 포함된 검색어로 필터링한다")
    void getPosts_withKeyword_filtersByTitleAndContent() {
        // given
        Post titleMatch = createPublishedPost("전문검색엔진 구축기", 3L);
        Post contentMatch = createPublishedPost("캐시 전략", 2L, 0L, 0L, 0L, "본문에서 검색 성능을 다룬다");
        Post unrelatedPost = createPublishedPost("인덱스 튜닝", 1L, 0L, 0L, 0L, "무관한 본문");

        // when
        List<String> matchedIds = given().queryParam("keyword", "검색")
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract()
                .path("data.content.id");

        // then
        assertThat(matchedIds)
                .containsExactlyInAnyOrder(String.valueOf(titleMatch.getId()), String.valueOf(contentMatch.getId()));
        assertThat(matchedIds).doesNotContain(String.valueOf(unrelatedPost.getId()));
    }

    @Test
    @DisplayName("게시물 목록의 한 글자 검색어는 400을 반환한다")
    void getPosts_withSingleCharacterKeyword_returnsBadRequest() {
        given().queryParam("keyword", "검")
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.BAD_REQUEST.value());
    }

    @Test
    @DisplayName("게시물 목록의 101자 검색어는 400을 반환한다")
    void getPosts_withTooLongKeyword_returnsBadRequest() {
        given().queryParam("keyword", "가".repeat(101))
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.BAD_REQUEST.value());
    }

    @Test
    @DisplayName("게시물 목록 검색은 대소문자를 구분하지 않는다")
    void getPosts_withKeyword_ignoresCase() {
        // given
        Post matchingPost = createPublishedPost("spring boot 입문", 1L);

        // when & then
        given().queryParam("keyword", "SPRING")
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content.id", hasItem(String.valueOf(matchingPost.getId())));
    }

    @Test
    @DisplayName("게시물 목록 검색은 퍼센트 기호를 일반 문자로 취급한다")
    void getPosts_withPercentInKeyword_treatsItAsLiteral() {
        // given
        Post literalMatch = createPublishedPost("100% 할인 정보", 2L);
        Post wildcardOnlyMatch = createPublishedPost("1000원 할인 정보", 1L);

        // when
        List<String> matchedIds = given().queryParam("keyword", "100%")
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract()
                .path("data.content.id");

        // then
        assertThat(matchedIds).containsExactly(String.valueOf(literalMatch.getId()));
        assertThat(matchedIds).doesNotContain(String.valueOf(wildcardOnlyMatch.getId()));
    }

    @Test
    @DisplayName("비로그인 게시물 목록 검색은 PUBLISHED 게시물만 반환한다")
    void getPosts_withKeyword_returnsPublishedPostsOnlyForAnonymousUser() {
        // given
        Post publishedPost = createPublishedPost("검색 대상 공개글", 1L);
        Post privatePost = postRepository.saveAndFlush(Post.builder()
                .title("검색 대상 비공개글")
                .content("본문")
                .author(testUser)
                .status(PostStatusEnum.PRIVATE)
                .build());
        Post draftPost = postRepository.saveAndFlush(Post.builder()
                .title("검색 대상 임시저장글")
                .content("본문")
                .author(testUser)
                .status(PostStatusEnum.DRAFT)
                .build());

        // when
        List<String> matchedIds = given().queryParam("keyword", "검색")
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract()
                .path("data.content.id");

        // then
        assertThat(matchedIds).containsExactly(String.valueOf(publishedPost.getId()));
        assertThat(matchedIds).doesNotContain(String.valueOf(privatePost.getId()), String.valueOf(draftPost.getId()));
    }

    @Test
    @DisplayName("게시물 목록 검색은 커서로 다음 페이지를 중복 없이 조회한다")
    void getPosts_withKeyword_paginatesWithoutDuplication() {
        // given
        Post oldestPost = createPublishedPost("검색 결과 1", 3L);
        Post middlePost = createPublishedPost("검색 결과 2", 2L);
        Post newestPost = createPublishedPost("검색 결과 3", 1L);

        // when
        ExtractableResponse<Response> firstPage = given().queryParam("keyword", "검색")
                .queryParam("size", 2)
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract();
        String cursor = firstPage.path("data.nextCursor");
        ExtractableResponse<Response> secondPage = given().queryParam("keyword", "검색")
                .queryParam("size", 2)
                .queryParam("cursor", cursor)
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract();

        // then
        assertThat(firstPage.<Boolean>path("data.hasNext")).isTrue();
        assertThat(cursor).isNotBlank();
        assertThat(firstPage.<List<String>>path("data.content.id"))
                .containsExactly(String.valueOf(newestPost.getId()), String.valueOf(middlePost.getId()));
        assertThat(secondPage.<List<String>>path("data.content.id"))
                .containsExactly(String.valueOf(oldestPost.getId()));
        assertThat(secondPage.<Boolean>path("data.hasNext")).isFalse();
    }

    @Test
    @DisplayName("게시물 목록 검색 결과가 없으면 빈 페이지를 반환한다")
    void getPosts_withUnmatchedKeyword_returnsEmptyPage() {
        // given
        createPublishedPost("인덱스 튜닝", 1L);

        // when
        ExtractableResponse<Response> response = given().queryParam("keyword", "존재하지않는키워드")
                .when()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract();

        // then
        assertThat(response.<List<String>>path("data.content")).isEmpty();
        assertThat(response.<Boolean>path("data.hasNext")).isFalse();
        assertThat(response.<String>path("data.nextCursor")).isNull();
    }

    private Post createPublishedPost(String title, long daysAgo) {
        return createPublishedPost(title, daysAgo, 0L, 0L, 0L, "본문");
    }

    private Post createPublishedPost(
            String title, long daysAgo, long viewCount, long likeCount, long commentCount, String content) {
        Instant createdAt = Instant.now().minus(daysAgo, ChronoUnit.DAYS);
        Post post = postRepository.saveAndFlush(Post.builder()
                .title(title)
                .content(content)
                .author(testUser)
                .viewCount(viewCount)
                .likeCount(likeCount)
                .commentCount(commentCount)
                .status(PostStatusEnum.PUBLISHED)
                .build());

        post.setCreatedAt(createdAt);
        post.setUpdatedAt(createdAt);
        return postRepository.saveAndFlush(post);
    }

    private PostDailyStats createDailyStats(
            Post post, long daysAgo, long viewCount, long likeCount, long commentCount) {
        return postDailyStatsRepository.save(PostDailyStats.builder()
                .post(post)
                .statDate(statDateDaysAgo(daysAgo))
                .viewCount(viewCount)
                .likeCount(likeCount)
                .commentCount(commentCount)
                .build());
    }

    private LocalDate statDateDaysAgo(long daysAgo) {
        return LocalDate.now(ZoneOffset.UTC).minusDays(daysAgo);
    }
}

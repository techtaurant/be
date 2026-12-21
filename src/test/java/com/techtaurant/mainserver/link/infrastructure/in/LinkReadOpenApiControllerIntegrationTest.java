package com.techtaurant.mainserver.link.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.LinkDailyStats;
import com.techtaurant.mainserver.link.entity.UserLink;
import com.techtaurant.mainserver.link.infrastructure.out.LinkDailyStatsRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository;
import com.techtaurant.mainserver.post.entity.Tag;
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@DisplayName("LinkReadOpenApiController 통합 테스트")
class LinkReadOpenApiControllerIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private LinkRepository linkRepository;

    @Autowired
    private UserLinkRepository userLinkRepository;

    @Autowired
    private TagRepository tagRepository;

    @Autowired
    private LinkDailyStatsRepository linkDailyStatsRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private User firstCompany;
    private User secondCompany;

    @BeforeEach
    void setUpTestData() {
        firstCompany = userRepository.save(User.builder()
                .name("토스")
                .email("contact-" + UUID.randomUUID() + "@toss.im")
                .provider(OAuthProvider.SYSTEM)
                .identifier("company-toss-" + UUID.randomUUID())
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/toss.png")
                .build());

        secondCompany = userRepository.save(User.builder()
                .name("당근")
                .email("contact-" + UUID.randomUUID() + "@daangn.com")
                .provider(OAuthProvider.SYSTEM)
                .identifier("company-daangn-" + UUID.randomUUID())
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/daangn.png")
                .build());
    }

    @Test
    @DisplayName("공개 링크 목록은 정적 링크 필드와 누적 통계를 ApiResponse와 CursorPageResponse 형태로 반환한다")
    void getLinkContents_returnsStaticFieldsWithStats() {
        Tag linkTag = tagRepository.save(Tag.builder().name("Spring").build());
        Tag anotherLinkTag = tagRepository.save(Tag.builder().name("Kotlin").build());
        Instant createdAt = Instant.parse("2026-04-25T10:15:30Z");
        Link link = saveLink(
                "Public Link",
                "https://example.com/public-link",
                firstCompany,
                1_000L,
                createdAt,
                new LinkedHashSet<>(List.of(linkTag, anotherLinkTag)));
        userLinkRepository.saveAndFlush(
                UserLink.builder().user(secondCompany).link(link).build());

        given().queryParam("size", 1)
                .when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("status", equalTo(HttpStatus.OK.value()))
                .body("message", equalTo("OK"))
                .body("data.keySet()", containsInAnyOrder("content", "nextCursor", "hasNext", "size"))
                .body("data.content", hasSize(1))
                .body(
                        "data.content[0].keySet()",
                        containsInAnyOrder(
                                "id",
                                "title",
                                "url",
                                "summary",
                                "sourceCompanyUserId",
                                "tags",
                                "createdAt",
                                "updatedAt",
                                "viewCount",
                                "likeCount",
                                "saveCount"))
                .body("data.content[0].id", equalTo(String.valueOf(link.getId())))
                .body("data.content[0].title", equalTo("Public Link"))
                .body("data.content[0].url", equalTo("https://example.com/public-link"))
                .body("data.content[0].summary", equalTo("Public Link summary"))
                .body("data.content[0].sourceCompanyUserId", equalTo(String.valueOf(firstCompany.getId())))
                .body("data.content[0].tags", containsInAnyOrder("Kotlin", "Spring"))
                .body("data.content[0].createdAt", equalTo("2026-04-25T10:15:30Z"))
                .body("data.content[0].updatedAt", notNullValue())
                .body("data.content[0].viewCount", equalTo(0))
                .body("data.content[0].likeCount", equalTo(0))
                .body("data.content[0].saveCount", equalTo(0))
                .body("data.content[0].isSaved", nullValue())
                .body("data.content[0].isRead", nullValue())
                .body("data.nextCursor", nullValue())
                .body("data.hasNext", equalTo(false))
                .body("data.size", equalTo(1));
    }

    @Test
    @DisplayName("공개 링크 목록은 인증 없이 cursor와 size로 생성일 최신순 페이지네이션한다")
    void getLinkContents_paginatesByCursorWithoutAuthentication() {
        Link oldest = saveLink(
                "Oldest",
                "https://example.com/oldest",
                firstCompany,
                4_000L,
                Instant.parse("2026-04-01T00:00:00Z"),
                new LinkedHashSet<>());
        Link older = saveLink(
                "Older",
                "https://example.com/older",
                firstCompany,
                5_000L,
                Instant.parse("2026-03-31T00:00:00Z"),
                new LinkedHashSet<>());
        Link middle = saveLink(
                "Middle",
                "https://example.com/middle",
                firstCompany,
                1_000L,
                Instant.parse("2026-04-02T00:00:00Z"),
                new LinkedHashSet<>());
        Link newest = saveLink(
                "Newest",
                "https://example.com/newest",
                firstCompany,
                2_000L,
                Instant.parse("2026-04-03T00:00:00Z"),
                new LinkedHashSet<>());

        String nextCursor = given().queryParam("size", 2)
                .when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content", hasSize(2))
                .body("data.content[0].id", equalTo(String.valueOf(newest.getId())))
                .body("data.content[1].id", equalTo(String.valueOf(middle.getId())))
                .body("data.nextCursor", notNullValue())
                .body("data.hasNext", equalTo(true))
                .body("data.size", equalTo(2))
                .extract()
                .path("data.nextCursor");

        String lastCursor = given().queryParam("cursor", nextCursor)
                .queryParam("size", 1)
                .when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content", hasSize(1))
                .body("data.content[0].id", equalTo(String.valueOf(oldest.getId())))
                .body("data.nextCursor", notNullValue())
                .body("data.hasNext", equalTo(true))
                .body("data.size", equalTo(1))
                .extract()
                .path("data.nextCursor");
        given().queryParam("cursor", lastCursor)
                .queryParam("size", 2)
                .when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content", hasSize(1))
                .body("data.content[0].id", equalTo(String.valueOf(older.getId())))
                .body("data.nextCursor", nullValue())
                .body("data.hasNext", equalTo(false))
                .body("data.size", equalTo(1));
    }

    @Test
    @DisplayName("공개 링크 목록은 size 기본값 20을 사용한다")
    void getLinkContents_usesDefaultSizeTwenty() {
        for (int index = 0; index < 21; index++) {
            saveLink("Link " + index, "https://example.com/default-size-" + index, firstCompany, (long) index);
        }

        given().when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content", hasSize(20))
                .body("data.hasNext", equalTo(true))
                .body("data.size", equalTo(20));
    }

    @Test
    @DisplayName("공개 링크 목록은 sourceCompanyUserId와 tag로 필터링한다")
    void getLinkContents_filtersBySourceCompanyUserIdAndTag() {
        Tag springTag = tagRepository.save(Tag.builder().name("Spring").build());
        Tag kotlinTag = tagRepository.save(Tag.builder().name("Kotlin").build());
        Link firstCompanySpringLink = saveLink(
                "First Company Spring",
                "https://example.com/first-company-spring",
                firstCompany,
                1_000L,
                Instant.ofEpochMilli(1_000L),
                new LinkedHashSet<>(List.of(springTag)));
        Link firstCompanyKotlinLink = saveLink(
                "First Company Kotlin",
                "https://example.com/first-company-kotlin",
                firstCompany,
                2_000L,
                Instant.ofEpochMilli(2_000L),
                new LinkedHashSet<>(List.of(kotlinTag)));
        Link secondCompanySpringLink = saveLink(
                "Second Company Spring",
                "https://example.com/second-company-spring",
                secondCompany,
                3_000L,
                Instant.ofEpochMilli(3_000L),
                new LinkedHashSet<>(List.of(springTag)));

        given().queryParam("sourceCompanyUserId", String.valueOf(firstCompany.getId()))
                .when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content", hasSize(2))
                .body("data.content.id", hasItem(String.valueOf(firstCompanySpringLink.getId())))
                .body("data.content.id", hasItem(String.valueOf(firstCompanyKotlinLink.getId())))
                .body("data.content.id", not(hasItem(String.valueOf(secondCompanySpringLink.getId()))));

        given().queryParam("tag", "Spring")
                .when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content", hasSize(2))
                .body("data.content.id", hasItem(String.valueOf(firstCompanySpringLink.getId())))
                .body("data.content.id", hasItem(String.valueOf(secondCompanySpringLink.getId())))
                .body("data.content.id", not(hasItem(String.valueOf(firstCompanyKotlinLink.getId()))));
    }

    @Test
    @DisplayName("공개 회사 링크 목록은 인증 없이 회사별 링크를 커서 기반으로 조회한다")
    void getCompanyLinkContents_paginatesCompanyLinksWithoutAuthentication() {
        Link oldest = saveLink(
                "Oldest Company Link",
                "https://example.com/company-oldest",
                firstCompany,
                3_000L,
                Instant.parse("2026-04-01T00:00:00Z"),
                new LinkedHashSet<>());
        Link middle = saveLink(
                "Middle Company Link",
                "https://example.com/company-middle",
                firstCompany,
                1_000L,
                Instant.parse("2026-04-02T00:00:00Z"),
                new LinkedHashSet<>());
        Link newest = saveLink(
                "Newest Company Link",
                "https://example.com/company-newest",
                firstCompany,
                2_000L,
                Instant.parse("2026-04-03T00:00:00Z"),
                new LinkedHashSet<>());
        Link otherCompanyLink = saveLink(
                "Other Company Link",
                "https://example.com/company-other",
                secondCompany,
                4_000L,
                Instant.parse("2026-04-04T00:00:00Z"),
                new LinkedHashSet<>());

        String nextCursor = given().queryParam("size", 2)
                .when()
                .get("/open-api/companies/" + firstCompany.getId() + "/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content", hasSize(2))
                .body("data.content[0].id", equalTo(String.valueOf(newest.getId())))
                .body("data.content[1].id", equalTo(String.valueOf(middle.getId())))
                .body("data.content.id", not(hasItem(String.valueOf(otherCompanyLink.getId()))))
                .body("data.nextCursor", notNullValue())
                .body("data.hasNext", equalTo(true))
                .body("data.size", equalTo(2))
                .extract()
                .path("data.nextCursor");

        given().queryParam("cursor", nextCursor)
                .queryParam("size", 2)
                .when()
                .get("/open-api/companies/" + firstCompany.getId() + "/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content", hasSize(1))
                .body("data.content[0].id", equalTo(String.valueOf(oldest.getId())))
                .body("data.nextCursor", nullValue())
                .body("data.hasNext", equalTo(false))
                .body("data.size", equalTo(1));
    }

    @Test
    @DisplayName("공개 회사 링크 목록은 없는 회사 ID면 COMPANY_NOT_FOUND를 반환한다")
    void getCompanyLinkContents_missingCompany_returnsCompanyNotFound() {
        given().when()
                .get("/open-api/companies/" + UUID.randomUUID() + "/links")
                .then()
                .statusCode(HttpStatus.NOT_FOUND.value())
                .body("status", equalTo(1010))
                .body("message", equalTo("Company not found"));
    }

    @Test
    @DisplayName("공개 링크 목록은 결과가 없으면 빈 커서 페이지를 반환한다")
    void getLinkContents_returnsEmptyPageForNoMatches() {
        saveLink("Valid Link", "https://example.com/valid-link", firstCompany, 1_000L);

        given().queryParam("tag", "Unknown")
                .when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content", hasSize(0))
                .body("data.nextCursor", nullValue())
                .body("data.hasNext", equalTo(false))
                .body("data.size", equalTo(0));
    }

    @Test
    @DisplayName("공개 링크 목록은 size 범위와 cursor 형식을 검증한다")
    void getLinkContents_validatesSizeAndCursor() {
        given().queryParam("size", 0).when().get("/open-api/links").then().statusCode(HttpStatus.BAD_REQUEST.value());

        given().queryParam("size", 101).when().get("/open-api/links").then().statusCode(HttpStatus.BAD_REQUEST.value());

        given().queryParam("cursor", "not-a-cursor")
                .when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.BAD_REQUEST.value())
                .body("status", equalTo(6005))
                .body("message", equalTo("Invalid link cursor"));
    }

    @Test
    @DisplayName("공개 링크 상세 조회는 정적 링크 필드와 누적 통계를 반환한다")
    void getLinkContentDetail_returnsStaticFieldsWithStats() {
        Tag linkTag = tagRepository.save(Tag.builder().name("Architecture").build());
        Tag anotherLinkTag = tagRepository.save(Tag.builder().name("Kotlin").build());
        Instant createdAt = Instant.parse("2026-04-26T11:20:30Z");
        Link link = saveLink(
                "Detail Link",
                "https://example.com/detail-link",
                firstCompany,
                4_000L,
                createdAt,
                new LinkedHashSet<>(List.of(linkTag, anotherLinkTag)));
        userLinkRepository.saveAndFlush(
                UserLink.builder().user(secondCompany).link(link).build());
        createDailyStats(link, 1L, 12L, 4L, 2L);

        given().when()
                .get("/open-api/links/" + link.getId())
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("status", equalTo(HttpStatus.OK.value()))
                .body(
                        "data.keySet()",
                        containsInAnyOrder(
                                "id",
                                "title",
                                "url",
                                "summary",
                                "sourceCompanyUserId",
                                "tags",
                                "createdAt",
                                "updatedAt",
                                "viewCount",
                                "likeCount",
                                "saveCount"))
                .body("data.id", equalTo(String.valueOf(link.getId())))
                .body("data.title", equalTo("Detail Link"))
                .body("data.url", equalTo("https://example.com/detail-link"))
                .body("data.summary", equalTo("Detail Link summary"))
                .body("data.sourceCompanyUserId", equalTo(String.valueOf(firstCompany.getId())))
                .body("data.tags", containsInAnyOrder("Architecture", "Kotlin"))
                .body("data.createdAt", equalTo("2026-04-26T11:20:30Z"))
                .body("data.updatedAt", notNullValue())
                .body("data.viewCount", equalTo(12))
                .body("data.likeCount", equalTo(4))
                .body("data.saveCount", equalTo(2))
                .body("data.isSaved", nullValue())
                .body("data.isRead", nullValue());
    }

    @Test
    @DisplayName("공개 링크 상세 조회는 없는 링크 ID면 LINK_NOT_FOUND를 반환한다")
    void getLinkContentDetail_missingLink_returnsLinkNotFound() {
        given().when()
                .get("/open-api/links/" + UUID.randomUUID())
                .then()
                .statusCode(HttpStatus.NOT_FOUND.value())
                .body("status", equalTo(6001))
                .body("data", nullValue())
                .body("message", equalTo("Link not found"));
    }

    @Test
    @DisplayName("공개 링크 목록은 PUBLISHED 정렬에서 period 기준 생성일 필터를 적용한다")
    void getLinkContents_published_filtersByPeriod() {
        Link recent = saveLink(
                "Recent",
                "https://example.com/" + UUID.randomUUID(),
                firstCompany,
                1_000L,
                Instant.now().minus(1, ChronoUnit.DAYS),
                new LinkedHashSet<>());
        saveLink(
                "Stale",
                "https://example.com/" + UUID.randomUUID(),
                firstCompany,
                2_000L,
                Instant.now().minus(8, ChronoUnit.DAYS),
                new LinkedHashSet<>());

        given().queryParam("sort", "PUBLISHED")
                .queryParam("period", "WEEK")
                .queryParam("size", 10)
                .when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content", hasSize(1))
                .body("data.content[0].id", equalTo(String.valueOf(recent.getId())));
    }

    @Test
    @DisplayName("공개 링크 목록은 LIKE 정렬에서 기간 내 일별 좋아요 집계 합 기준으로 정렬한다")
    void getLinkContents_like_ranksByPeriodDailyStats() {
        Link mostLiked = saveLinkForRanking("Most Liked", 1_000L);
        Link lessLiked = saveLinkForRanking("Less Liked", 2_000L);
        Link notLikedInPeriod = saveLinkForRanking("Stale", 3_000L);
        createDailyStats(mostLiked, 0L, 0L, 5L, 0L);
        createDailyStats(lessLiked, 2L, 0L, 2L, 0L);
        createDailyStats(notLikedInPeriod, 40L, 0L, 99L, 0L);

        given().queryParam("sort", "LIKE")
                .queryParam("period", "MONTH")
                .queryParam("size", 10)
                .when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content", hasSize(2))
                .body("data.content[0].id", equalTo(String.valueOf(mostLiked.getId())))
                .body("data.content[0].likeCount", equalTo(5))
                .body("data.content[1].id", equalTo(String.valueOf(lessLiked.getId())))
                .body("data.content[1].likeCount", equalTo(2));
    }

    @Test
    @DisplayName("공개 링크 목록은 SAVE 정렬에서 기간 내 일별 저장 집계 합 기준으로 정렬한다")
    void getLinkContents_save_ranksByPeriodDailyStats() {
        Link mostSaved = saveLinkForRanking("Most Saved", 1_000L);
        Link lessSaved = saveLinkForRanking("Less Saved", 2_000L);
        createDailyStats(mostSaved, 1L, 0L, 0L, 7L);
        createDailyStats(lessSaved, 2L, 0L, 0L, 3L);

        given().queryParam("sort", "SAVE")
                .queryParam("period", "MONTH")
                .queryParam("size", 10)
                .when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.content", hasSize(2))
                .body("data.content[0].id", equalTo(String.valueOf(mostSaved.getId())))
                .body("data.content[0].saveCount", equalTo(7))
                .body("data.content[1].id", equalTo(String.valueOf(lessSaved.getId())))
                .body("data.content[1].saveCount", equalTo(3));
    }

    @Test
    @DisplayName("공개 링크 커서는 발급된 정렬과 다른 정렬로 요청하면 INVALID_LINK_CURSOR를 반환한다")
    void getLinkContents_rejectsCursorFromDifferentSort() {
        saveLinkForRanking("First", 1_000L, Instant.parse("2026-04-02T00:00:00Z"));
        saveLinkForRanking("Second", 2_000L, Instant.parse("2026-04-01T00:00:00Z"));

        String publishedCursor = given().queryParam("size", 1)
                .when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.nextCursor", notNullValue())
                .extract()
                .path("data.nextCursor");

        given().queryParam("sort", "LIKE")
                .queryParam("cursor", publishedCursor)
                .when()
                .get("/open-api/links")
                .then()
                .statusCode(HttpStatus.BAD_REQUEST.value())
                .body("status", equalTo(6005))
                .body("message", equalTo("Invalid link cursor"));
    }

    private Link saveLink(String title, String url, User sourceCompanyUser, long createdAtMillis) {
        return saveLink(
                title,
                url,
                sourceCompanyUser,
                createdAtMillis,
                Instant.ofEpochMilli(createdAtMillis),
                new LinkedHashSet<>());
    }

    private Link saveLink(
            String title, String url, User sourceCompanyUser, long createdAtMillis, Instant createdAt, Set<Tag> tags) {
        Link savedLink = new TransactionTemplate(transactionManager).execute(status -> {
            UUID sourceCompanyUserId = sourceCompanyUser.getId();
            if (sourceCompanyUserId == null) {
                throw new IllegalStateException("회사 사용자 ID가 없습니다");
            }
            User managedSourceCompanyUser =
                    userRepository.findById(sourceCompanyUserId).orElseThrow();
            Set<Tag> managedTags = new LinkedHashSet<>();
            for (Tag tag : tags) {
                UUID tagId = tag.getId();
                if (tagId == null) {
                    throw new IllegalStateException("태그 ID가 없습니다");
                }
                managedTags.add(tagRepository.findById(tagId).orElseThrow());
            }
            Link link = linkRepository.save(Link.builder()
                    .title(title)
                    .url(url)
                    .summary(title + " summary")
                    .tags(managedTags)
                    .createdAt(createdAt)
                    .build());
            userLinkRepository.save(
                    UserLink.builder().user(managedSourceCompanyUser).link(link).build());
            link.setCreatedAt(createdAt);
            link.setUpdatedAt(createdAt);
            return linkRepository.saveAndFlush(link);
        });
        if (savedLink == null) {
            throw new IllegalStateException("링크 저장에 실패했습니다");
        }
        return savedLink;
    }

    private Link saveLinkForRanking(String title, long createdAtMillis) {
        return saveLinkForRanking(title, createdAtMillis, Instant.ofEpochMilli(createdAtMillis));
    }

    private Link saveLinkForRanking(String title, long createdAtMillis, Instant createdAt) {
        return saveLink(
                title,
                "https://example.com/" + UUID.randomUUID(),
                firstCompany,
                createdAtMillis,
                createdAt,
                new LinkedHashSet<>());
    }

    private void createDailyStats(Link link, long daysAgo, long viewCount, long likeCount, long saveCount) {
        new TransactionTemplate(transactionManager).execute(status -> {
            Link managedLink = linkRepository
                    .findById(Objects.requireNonNull(link.getId()))
                    .orElseThrow();
            return linkDailyStatsRepository.saveAndFlush(LinkDailyStats.builder()
                    .link(managedLink)
                    .statDate(LocalDate.now(ZoneOffset.UTC).minusDays(daysAgo))
                    .viewCount(viewCount)
                    .likeCount(likeCount)
                    .saveCount(saveCount)
                    .build());
        });
    }
}

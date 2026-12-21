package com.techtaurant.mainserver.link.infrastructure.out;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.link.dto.LinkCursor;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.LinkDailyStats;
import com.techtaurant.mainserver.link.entity.UserLink;
import com.techtaurant.mainserver.link.enums.LinkPeriod;
import com.techtaurant.mainserver.link.enums.LinkSortType;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@ActiveProfiles("test")
@DisplayName("LinkRepositoryCustomImpl 통합 테스트")
class LinkRepositoryCustomImplTest extends IntegrationTest {
    @Autowired
    private LinkRepository linkRepository;

    @Autowired
    private LinkDailyStatsRepository linkDailyStatsRepository;

    @Autowired
    private UserLinkRepository userLinkRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TagRepository tagRepository;

    private User company;

    @BeforeEach
    void setUpTestData() {
        linkDailyStatsRepository.deleteAllInBatch();
        userLinkRepository.deleteAllInBatch();
        linkRepository.deleteAll();

        company = userRepository.save(User.builder()
                .name("토스")
                .email("company-" + UUID.randomUUID() + "@toss.im")
                .provider(OAuthProvider.SYSTEM)
                .identifier("company-" + UUID.randomUUID())
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/toss.png")
                .build());
    }

    @Test
    @DisplayName("PUBLISHED 정렬은 생성일 내림차순으로 정렬한다")
    void findPublicLinkIds_published_ordersByCreatedAtDesc() {
        Link newest = createLink(Instant.parse("2026-04-03T00:00:00Z"), null, new LinkedHashSet<>());
        Link middle = createLink(Instant.parse("2026-04-02T00:00:00Z"), null, new LinkedHashSet<>());
        Link oldest = createLink(Instant.parse("2026-04-01T00:00:00Z"), null, new LinkedHashSet<>());

        List<RankedLinkId> result =
                linkRepository.findPublicLinkIds(null, 10, LinkSortType.PUBLISHED, LinkPeriod.ALL, null, null);

        assertThat(result.stream().map(RankedLinkId::getLinkId).toList())
                .containsExactly(newest.getId(), middle.getId(), oldest.getId());
    }

    @Test
    @DisplayName("PUBLISHED 정렬은 period 기준 생성일 필터를 적용한다")
    void findPublicLinkIds_published_filtersByCreatedAtPeriod() {
        Link recent = createLink(1L);
        Link stale = createLink(8L);

        List<RankedLinkId> result =
                linkRepository.findPublicLinkIds(null, 10, LinkSortType.PUBLISHED, LinkPeriod.WEEK, null, null);

        assertThat(result.stream().map(RankedLinkId::getLinkId).toList()).containsExactly(recent.getId());
        assertThat(result.stream().map(RankedLinkId::getLinkId).toList()).doesNotContain(stale.getId());
    }

    @Test
    @DisplayName("PUBLISHED 정렬 커서는 생성일 기준으로 다음 페이지를 이어 조회한다")
    void findPublicLinkIds_published_paginatesByCursor() {
        Link newest = createLink(Instant.parse("2026-04-03T00:00:00Z"), null, new LinkedHashSet<>());
        Link middle = createLink(Instant.parse("2026-04-02T00:00:00Z"), null, new LinkedHashSet<>());
        Link oldest = createLink(Instant.parse("2026-04-01T00:00:00Z"), null, new LinkedHashSet<>());

        LinkCursor cursor = LinkCursor.builder()
                .sortType(LinkSortType.PUBLISHED)
                .sortValue(0L)
                .sortInstant(middle.getCreatedAt())
                .id(Objects.requireNonNull(middle.getId()))
                .build();

        List<RankedLinkId> result =
                linkRepository.findPublicLinkIds(cursor, 10, LinkSortType.PUBLISHED, LinkPeriod.ALL, null, null);

        assertThat(result.stream().map(RankedLinkId::getLinkId).toList()).containsExactly(oldest.getId());
        assertThat(result.stream().map(RankedLinkId::getLinkId).toList())
                .doesNotContain(newest.getId(), middle.getId());
    }

    @Test
    @DisplayName("LIKE 정렬은 생성일이 아니라 기간 내 일별 좋아요 집계 합으로 정렬하고 필터링한다")
    void findPublicLinkIds_like_usesPeriodDailyStats() {
        Link recentTopLikes = createLink(500L);
        createDailyStats(recentTopLikes, 0L, 5L, 0L);

        Link recentFewerLikes = createLink(400L);
        createDailyStats(recentFewerLikes, 3L, 2L, 0L);

        Link noStats = createLink(1L);

        Link staleLikes = createLink(300L);
        createDailyStats(staleLikes, 31L, 99L, 0L);

        List<RankedLinkId> result =
                linkRepository.findPublicLinkIds(null, 10, LinkSortType.LIKE, LinkPeriod.MONTH, null, null);

        assertThat(result.stream().map(RankedLinkId::getLinkId).toList())
                .containsExactly(recentTopLikes.getId(), recentFewerLikes.getId());
        assertThat(result.stream().map(RankedLinkId::getSortValue).toList()).containsExactly(5L, 2L);
        assertThat(result.stream().map(RankedLinkId::getLinkId).toList())
                .doesNotContain(noStats.getId(), staleLikes.getId());
    }

    @Test
    @DisplayName("LIKE 정렬 커서는 전체 누적이 아니라 기간 집계 합으로 다음 페이지를 조회한다")
    void findPublicLinkIds_like_cursorUsesPeriodSortValue() {
        Link firstPageLast = createLink(500L);
        createDailyStats(firstPageLast, 0L, 10L, 0L);

        Link secondPageFirst = createLink(400L);
        createDailyStats(secondPageFirst, 0L, 5L, 0L);

        Link secondPageSecond = createLink(300L);
        createDailyStats(secondPageSecond, 0L, 1L, 0L);

        LinkCursor cursor = LinkCursor.builder()
                .sortType(LinkSortType.LIKE)
                .sortValue(10L)
                .sortInstant(firstPageLast.getCreatedAt())
                .id(Objects.requireNonNull(firstPageLast.getId()))
                .build();

        List<RankedLinkId> result =
                linkRepository.findPublicLinkIds(cursor, 10, LinkSortType.LIKE, LinkPeriod.MONTH, null, null);

        assertThat(result.stream().map(RankedLinkId::getLinkId).toList())
                .containsExactly(secondPageFirst.getId(), secondPageSecond.getId());
    }

    @Test
    @DisplayName("SAVE 정렬은 기간 내 일별 저장 집계 합으로 정렬한다")
    void findPublicLinkIds_save_usesPeriodDailyStats() {
        Link mostSaved = createLink(10L);
        createDailyStats(mostSaved, 1L, 0L, 7L);

        Link fewerSaved = createLink(10L);
        createDailyStats(fewerSaved, 2L, 0L, 3L);

        List<RankedLinkId> result =
                linkRepository.findPublicLinkIds(null, 10, LinkSortType.SAVE, LinkPeriod.MONTH, null, null);

        assertThat(result.stream().map(RankedLinkId::getLinkId).toList())
                .containsExactly(mostSaved.getId(), fewerSaved.getId());
        assertThat(result.stream().map(RankedLinkId::getSortValue).toList()).containsExactly(7L, 3L);
    }

    @Test
    @DisplayName("sourceCompanyUserId와 tag 필터를 적용한다")
    void findPublicLinkIds_filtersBySourceCompanyUserIdAndTag() {
        Tag springTag = tagRepository.save(Tag.builder().name("Spring").build());
        Link companySpringLink =
                createLink(Instant.parse("2026-04-03T00:00:00Z"), company, new LinkedHashSet<>(List.of(springTag)));
        createLink(Instant.parse("2026-04-02T00:00:00Z"), company, new LinkedHashSet<>());
        createLink(Instant.parse("2026-04-01T00:00:00Z"), null, new LinkedHashSet<>());

        List<RankedLinkId> bySource = linkRepository.findPublicLinkIds(
                null, 10, LinkSortType.PUBLISHED, LinkPeriod.ALL, company.getId(), null);
        assertThat(bySource).hasSize(2);

        List<RankedLinkId> byTag =
                linkRepository.findPublicLinkIds(null, 10, LinkSortType.PUBLISHED, LinkPeriod.ALL, null, "Spring");
        assertThat(byTag.stream().map(RankedLinkId::getLinkId).toList()).containsExactly(companySpringLink.getId());
    }

    @Test
    @DisplayName("save는 조회 이후 원자적으로 증가한 조회수/추천수를 덮어쓰지 않는다")
    void save_doesNotOverwriteAtomicallyIncrementedCounters() {
        // given
        UUID linkId = Objects.requireNonNull(createLink().getId());
        Link staleLink = linkRepository.findById(linkId).orElseThrow();

        linkRepository.incrementViewCount(linkId);
        linkRepository.incrementLikeCount(linkId);

        // when
        staleLink.setTitle("크롤로 갱신된 제목");
        linkRepository.save(staleLink);

        // then
        Link reloadedLink = linkRepository.findById(linkId).orElseThrow();
        assertThat(reloadedLink.getTitle()).isEqualTo("크롤로 갱신된 제목");
        assertThat(reloadedLink.getViewCount()).isEqualTo(1L);
        assertThat(reloadedLink.getLikeCount()).isEqualTo(1L);
    }

    private Link createLink() {
        return createLink(0L);
    }

    private Link createLink(long createdAtDaysAgo) {
        return createLink(Instant.now().minus(createdAtDaysAgo, ChronoUnit.DAYS), null, new LinkedHashSet<>());
    }

    private Link createLink(Instant createdAt, User sourceCompany, Set<Tag> tags) {
        Link link = linkRepository.save(Link.builder()
                .title("링크")
                .url("https://example.com/" + UUID.randomUUID())
                .summary("요약")
                .tags(tags)
                .createdAt(createdAt)
                .build());
        if (sourceCompany != null) {
            userLinkRepository.save(
                    UserLink.builder().user(sourceCompany).link(link).build());
        }
        link.setCreatedAt(createdAt);
        link.setUpdatedAt(createdAt);
        return linkRepository.saveAndFlush(link);
    }

    private LinkDailyStats createDailyStats(Link link, long daysAgo, long likeCount, long saveCount) {
        return linkDailyStatsRepository.save(LinkDailyStats.builder()
                .link(link)
                .statDate(LocalDate.now(ZoneOffset.UTC).minusDays(daysAgo))
                .likeCount(likeCount)
                .saveCount(saveCount)
                .build());
    }
}

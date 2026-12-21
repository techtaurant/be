package com.techtaurant.mainserver.link.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.common.util.DateUtils;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.LinkDailyStats;
import com.techtaurant.mainserver.link.entity.LinkLikeLog;
import com.techtaurant.mainserver.link.entity.UserLink;
import com.techtaurant.mainserver.link.infrastructure.out.LinkDailyStatsRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkLikeLogRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("링크 상호작용 동시성 통합 테스트")
class LinkInteractionConcurrencyTest extends IntegrationTest {
    @Autowired
    private LinkViewLogService linkViewLogService;

    @Autowired
    private LinkLikeLogService linkLikeLogService;

    @Autowired
    private LinkSaveService linkSaveService;

    @Autowired
    private LinkRepository linkRepository;

    @Autowired
    private LinkLikeLogRepository linkLikeLogRepository;

    @Autowired
    private UserLinkRepository userLinkRepository;

    @Autowired
    private LinkDailyStatsRepository linkDailyStatsRepository;

    @Autowired
    private UserRepository userRepository;

    private User companyUser;
    private User normalUser;
    private Link testLink;

    @BeforeEach
    void setUpTestData() {
        companyUser = userRepository.saveAndFlush(User.builder()
                .name("토스")
                .email("company-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.SYSTEM)
                .identifier("company-" + UUID.randomUUID())
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/company.png")
                .build());

        normalUser = userRepository.saveAndFlush(User.builder()
                .name("일반사용자")
                .email("user-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("user-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/user.png")
                .build());

        testLink = linkRepository.saveAndFlush(Link.builder()
                .title("테스트 링크")
                .url("https://toss.tech/article/" + UUID.randomUUID())
                .summary("테스트 링크 요약입니다.")
                .build());
    }

    @Test
    @DisplayName("동시 최초 조회는 일별 통계 레코드를 하나만 만들고 모든 조회를 집계한다")
    void recordView_whenConcurrentFirstViews_shouldCreateOneDailyStatsAndCountBoth() throws Exception {
        runConcurrently(() -> linkViewLogService.recordView(
                Objects.requireNonNull(testLink.getId()), null, "127.0.0.1", "test-agent"));

        Link updatedLink = linkRepository
                .findById(Objects.requireNonNull(testLink.getId()))
                .orElseThrow();
        LinkDailyStats dailyStats = findDailyStats();

        Long dailyStatsViewCount = dailyStats == null ? null : dailyStats.getViewCount();
        assertThat(updatedLink.getViewCount()).isEqualTo(2L);
        assertThat(dailyStatsViewCount).isEqualTo(2L);
        assertThat(linkDailyStatsRepository.findAll()).hasSize(1);
    }

    @Test
    @DisplayName("동시 좋아요 전이는 한 번만 집계된다")
    void recordLike_whenConcurrentTransitions_shouldApplyAggregateDeltaOnce() throws Exception {
        linkLikeLogService.recordLike(
                Objects.requireNonNull(testLink.getId()),
                Objects.requireNonNull(normalUser.getId()),
                LikeStatus.DISLIKE);

        runConcurrently(() -> linkLikeLogService.recordLike(
                Objects.requireNonNull(testLink.getId()), Objects.requireNonNull(normalUser.getId()), LikeStatus.LIKE));

        Link updatedLink = linkRepository
                .findById(Objects.requireNonNull(testLink.getId()))
                .orElseThrow();
        LinkLikeLog likeLog = linkLikeLogRepository.findByLinkIdAndUserId(
                Objects.requireNonNull(testLink.getId()), Objects.requireNonNull(normalUser.getId()));
        LinkDailyStats dailyStats = findDailyStats();

        Boolean likeLogIsLiked = likeLog == null ? null : likeLog.getIsLiked();
        Long dailyStatsLikeCount = dailyStats == null ? null : dailyStats.getLikeCount();
        assertThat(updatedLink.getLikeCount()).isEqualTo(1L);
        assertThat(likeLogIsLiked).isTrue();
        assertThat(dailyStatsLikeCount).isEqualTo(1L);
    }

    @Test
    @DisplayName("동시 최초 좋아요는 한 번만 생성하고 집계한다")
    void recordLike_whenConcurrentFirstLikes_shouldInsertAndCountOnce() throws Exception {
        runConcurrently(() -> linkLikeLogService.recordLike(
                Objects.requireNonNull(testLink.getId()), Objects.requireNonNull(normalUser.getId()), LikeStatus.LIKE));

        Link updatedLink = linkRepository
                .findById(Objects.requireNonNull(testLink.getId()))
                .orElseThrow();
        LinkLikeLog likeLog = linkLikeLogRepository.findByLinkIdAndUserId(
                Objects.requireNonNull(testLink.getId()), Objects.requireNonNull(normalUser.getId()));
        LinkDailyStats dailyStats = findDailyStats();

        Boolean likeLogIsLiked = likeLog == null ? null : likeLog.getIsLiked();
        Long dailyStatsLikeCount = dailyStats == null ? null : dailyStats.getLikeCount();
        assertThat(updatedLink.getLikeCount()).isEqualTo(1L);
        assertThat(likeLogIsLiked).isTrue();
        assertThat(dailyStatsLikeCount).isEqualTo(1L);
        assertThat(linkLikeLogRepository.findByUserIdAndLinkIdIn(
                        Objects.requireNonNull(normalUser.getId()), List.of(Objects.requireNonNull(testLink.getId()))))
                .hasSize(1);
    }

    @Test
    @DisplayName("동시 최초 싫어요는 한 번만 생성하고 집계한다")
    void recordLike_whenConcurrentFirstDislikes_shouldInsertAndCountOnce() throws Exception {
        runConcurrently(() -> linkLikeLogService.recordLike(
                Objects.requireNonNull(testLink.getId()),
                Objects.requireNonNull(normalUser.getId()),
                LikeStatus.DISLIKE));

        Link updatedLink = linkRepository
                .findById(Objects.requireNonNull(testLink.getId()))
                .orElseThrow();
        LinkLikeLog likeLog = linkLikeLogRepository.findByLinkIdAndUserId(
                Objects.requireNonNull(testLink.getId()), Objects.requireNonNull(normalUser.getId()));
        LinkDailyStats dailyStats = findDailyStats();

        Boolean likeLogIsLiked = likeLog == null ? null : likeLog.getIsLiked();
        Long dailyStatsLikeCount = dailyStats == null ? null : dailyStats.getLikeCount();
        assertThat(updatedLink.getLikeCount()).isEqualTo(-1L);
        assertThat(likeLogIsLiked).isFalse();
        assertThat(dailyStatsLikeCount).isEqualTo(-1L);
        assertThat(linkLikeLogRepository.findByUserIdAndLinkIdIn(
                        Objects.requireNonNull(normalUser.getId()), List.of(Objects.requireNonNull(testLink.getId()))))
                .hasSize(1);
    }

    @Test
    @DisplayName("동시 최초 저장은 한 번만 생성하고 저장수를 집계한다")
    void save_whenConcurrentFirstRequests_shouldInsertAndCountOnce() throws Exception {
        runConcurrently(() -> linkSaveService.save(
                Objects.requireNonNull(testLink.getId()), Objects.requireNonNull(normalUser.getId())));

        UserLink userLink = userLinkRepository.findByUserIdAndLinkId(
                Objects.requireNonNull(normalUser.getId()), Objects.requireNonNull(testLink.getId()));
        LinkDailyStats dailyStats = findDailyStats();

        Long dailyStatsSaveCount = dailyStats == null ? null : dailyStats.getSaveCount();
        assertThat(userLink).isNotNull();
        assertThat(userLinkRepository.findByUserIdAndLinkIdIn(
                        Objects.requireNonNull(normalUser.getId()), List.of(Objects.requireNonNull(testLink.getId()))))
                .hasSize(1);
        assertThat(dailyStatsSaveCount).isEqualTo(1L);
    }

    @Test
    @DisplayName("동시 저장 취소는 한 번만 저장수를 감소시킨다")
    void unsave_whenConcurrentRequests_shouldDecrementDailySaveCountOnce() throws Exception {
        linkSaveService.save(Objects.requireNonNull(testLink.getId()), Objects.requireNonNull(normalUser.getId()));

        runConcurrently(() -> linkSaveService.unsave(
                Objects.requireNonNull(testLink.getId()), Objects.requireNonNull(normalUser.getId())));

        UserLink userLink = userLinkRepository.findByUserIdAndLinkId(
                Objects.requireNonNull(normalUser.getId()), Objects.requireNonNull(testLink.getId()));
        LinkDailyStats dailyStats = findDailyStats();

        Long dailyStatsSaveCount = dailyStats == null ? null : dailyStats.getSaveCount();
        assertThat(userLink).isNull();
        assertThat(dailyStatsSaveCount).isEqualTo(0L);
    }

    private LinkDailyStats findDailyStats() {
        return findDailyStats(DateUtils.today());
    }

    private LinkDailyStats findDailyStats(LocalDate statDate) {
        return linkDailyStatsRepository.findAll().stream()
                .filter(stats -> Objects.equals(stats.getLink().getId(), testLink.getId())
                        && stats.getStatDate().toString().equals(statDate.toString()))
                .findFirst()
                .orElse(null);
    }

    private void runConcurrently(Runnable operation) throws InterruptedException {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);
        ConcurrentLinkedQueue<Throwable> failures = new ConcurrentLinkedQueue<>();

        for (int index = 0; index < 2; index++) {
            executor.execute(() -> {
                try {
                    ready.countDown();
                    start.await();
                    operation.run();
                } catch (Throwable throwable) {
                    failures.add(throwable);
                } finally {
                    done.countDown();
                }
            });
        }

        try {
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
            assertThat(failures).isEmpty();
        } finally {
            executor.shutdownNow();
        }
    }
}

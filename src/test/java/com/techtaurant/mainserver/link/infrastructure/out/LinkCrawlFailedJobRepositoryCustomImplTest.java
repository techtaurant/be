package com.techtaurant.mainserver.link.infrastructure.out;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob;
import com.techtaurant.mainserver.link.entity.LinkCrawlRun;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunStatus;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunTriggerType;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@ActiveProfiles("test")
@DisplayName("LinkCrawlFailedJobRepositoryCustomImpl 통합 테스트")
class LinkCrawlFailedJobRepositoryCustomImplTest extends IntegrationTest {
    private static final String ARTICLE_URL = "https://example.com/article/missing-date";
    private static final String INITIAL_ERROR_MESSAGE = "생성일 없음";

    @Autowired
    private LinkCrawlFailedJobRepository linkCrawlFailedJobRepository;

    @Autowired
    private LinkCrawlRunRepository linkCrawlRunRepository;

    @Autowired
    private LinkCrawlBatchRepository linkCrawlBatchRepository;

    @Autowired
    private UserRepository userRepository;

    private LinkCrawlBatch batch;
    private LinkCrawlRun run;

    @BeforeEach
    void setUpTestData() {
        User company = userRepository.save(User.builder()
                .name("토스")
                .email("company-" + UUID.randomUUID() + "@toss.im")
                .provider(OAuthProvider.SYSTEM)
                .identifier("company-" + UUID.randomUUID())
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/toss.png")
                .build());
        batch = linkCrawlBatchRepository.save(LinkCrawlBatch.builder()
                .companyUser(company)
                .name("실패 잡 저장소 테스트 배치")
                .baseUrl("https://example.com")
                .pageUriTemplate("/articles?page={page}")
                .itemSelector(".article-card")
                .articleLinkSelector("a")
                .titleSelector(".title")
                .cronExpression("0 0 * * * *")
                .build());
        run = saveRun();
    }

    @Test
    @DisplayName("해소됐던 URL이 다시 실패로 기록되면 재시도 횟수를 1로 초기화하고 미해소로 되돌린다")
    void recordFailureRestartsFailureCountWhenResolvedArticleUrlFailsAgain() {
        // given
        recordFailure(Objects.requireNonNull(run.getId()));
        recordFailure(Objects.requireNonNull(run.getId()));
        linkCrawlFailedJobRepository.markResolvedIfUnresolved(
                Objects.requireNonNull(batch.getId()), ARTICLE_URL, Instant.parse("2026-07-02T00:00:00Z"));
        LinkCrawlRun nextRun = saveRun();

        // when
        recordFailure(Objects.requireNonNull(nextRun.getId()));

        // then
        LinkCrawlFailedJob failedJob = Objects.requireNonNull(linkCrawlFailedJobRepository.findByBatchIdAndArticleUrl(
                Objects.requireNonNull(batch.getId()), ARTICLE_URL));
        assertThat(failedJob.getFailureCount()).isEqualTo(1);
        assertThat(failedJob.getResolvedAt()).isNull();
        LinkCrawlRun lastRun = failedJob.getLastRun();
        assertThat(lastRun == null ? null : lastRun.getId()).isEqualTo(nextRun.getId());
    }

    @Test
    @DisplayName("미해소 URL이 다시 실패로 기록되면 같은 행의 재시도 횟수를 누적한다")
    void recordFailureAccumulatesFailureCountOnSameRowWhenArticleUrlIsUnresolved() {
        // given
        recordFailure(Objects.requireNonNull(run.getId()));
        UUID failedJobId = Objects.requireNonNull(linkCrawlFailedJobRepository.findByBatchIdAndArticleUrl(
                        Objects.requireNonNull(batch.getId()), ARTICLE_URL))
                .getId();

        // when
        recordFailure(Objects.requireNonNull(run.getId()));

        // then
        LinkCrawlFailedJob failedJob = Objects.requireNonNull(linkCrawlFailedJobRepository.findByBatchIdAndArticleUrl(
                Objects.requireNonNull(batch.getId()), ARTICLE_URL));
        assertThat(failedJob.getId()).isEqualTo(failedJobId);
        assertThat(failedJob.getFailureCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("이미 해소된 실패 잡을 다시 해소하면 false를 돌려주고 처음 해소 시각을 유지한다")
    void markResolvedIfUnresolvedKeepsFirstResolutionWhenAlreadyResolved() {
        // given
        recordFailure(Objects.requireNonNull(run.getId()));
        Instant firstResolvedAt = Instant.parse("2026-07-02T00:00:00Z");
        boolean isFirstResolved = linkCrawlFailedJobRepository.markResolvedIfUnresolved(
                Objects.requireNonNull(batch.getId()), ARTICLE_URL, firstResolvedAt);

        // when
        boolean isSecondResolved = linkCrawlFailedJobRepository.markResolvedIfUnresolved(
                Objects.requireNonNull(batch.getId()), ARTICLE_URL, Instant.parse("2026-07-03T00:00:00Z"));

        // then
        assertThat(isFirstResolved).isTrue();
        assertThat(isSecondResolved).isFalse();
        assertThat(Objects.requireNonNull(linkCrawlFailedJobRepository.findByBatchIdAndArticleUrl(
                                Objects.requireNonNull(batch.getId()), ARTICLE_URL))
                        .getResolvedAt())
                .isEqualTo(firstResolvedAt);
    }

    @Test
    @DisplayName("재시도 도중 다른 경로가 해소한 실패 잡에는 재시도 실패를 덮어쓰지 않는다")
    void recordRetryFailureIfUnresolvedDoesNotOverwriteResolvedFailedJob() {
        // given
        recordFailure(Objects.requireNonNull(run.getId()));
        UUID failedJobId =
                Objects.requireNonNull(Objects.requireNonNull(linkCrawlFailedJobRepository.findByBatchIdAndArticleUrl(
                                Objects.requireNonNull(batch.getId()), ARTICLE_URL))
                        .getId());
        linkCrawlFailedJobRepository.markResolvedIfUnresolved(
                Objects.requireNonNull(batch.getId()), ARTICLE_URL, Instant.parse("2026-07-02T00:00:00Z"));

        // when
        linkCrawlFailedJobRepository.recordRetryFailureIfUnresolved(
                failedJobId, 500, "재시도 실패", Instant.parse("2026-07-03T00:00:00Z"));

        // then
        LinkCrawlFailedJob failedJob =
                linkCrawlFailedJobRepository.findById(failedJobId).get();
        assertThat(failedJob.getResolvedAt()).isNotNull();
        assertThat(failedJob.getFailureCount()).isEqualTo(1);
        assertThat(failedJob.getErrorMessage()).isEqualTo(INITIAL_ERROR_MESSAGE);
    }

    @Test
    @DisplayName("미해소 실패 잡의 재시도 실패는 재시도 횟수와 오류를 갱신한다")
    void recordRetryFailureIfUnresolvedUpdatesUnresolvedFailedJob() {
        // given
        recordFailure(Objects.requireNonNull(run.getId()));
        UUID failedJobId =
                Objects.requireNonNull(Objects.requireNonNull(linkCrawlFailedJobRepository.findByBatchIdAndArticleUrl(
                                Objects.requireNonNull(batch.getId()), ARTICLE_URL))
                        .getId());

        // when
        linkCrawlFailedJobRepository.recordRetryFailureIfUnresolved(
                failedJobId, 500, "재시도 실패", Instant.parse("2026-07-03T00:00:00Z"));

        // then
        LinkCrawlFailedJob failedJob =
                linkCrawlFailedJobRepository.findById(failedJobId).get();
        assertThat(failedJob.getFailureCount()).isEqualTo(2);
        assertThat(failedJob.getErrorStatusCode()).isEqualTo(500);
        assertThat(failedJob.getErrorMessage()).isEqualTo("재시도 실패");
    }

    private void recordFailure(UUID lastRunId) {
        linkCrawlFailedJobRepository.recordFailure(
                Objects.requireNonNull(batch.getId()),
                ARTICLE_URL,
                lastRunId,
                6006,
                INITIAL_ERROR_MESSAGE,
                Instant.parse("2026-07-01T00:00:00Z"));
    }

    private LinkCrawlRun saveRun() {
        return linkCrawlRunRepository.save(LinkCrawlRun.builder()
                .batch(batch)
                .triggerType(LinkCrawlRunTriggerType.MANUAL)
                .status(LinkCrawlRunStatus.UNRESOLVED)
                .failedJobCount(1)
                .startedAt(Instant.parse("2026-07-01T00:00:00Z"))
                .finishedAt(Instant.parse("2026-07-01T00:00:00Z"))
                .build());
    }
}

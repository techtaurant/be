package com.techtaurant.mainserver.link.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.link.dto.LinkBatchRunResponse;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunTriggerType;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlBatchRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("LinkBatchScheduler 테스트")
class LinkBatchSchedulerTest {
    private final LinkCrawlBatchRepository linkCrawlBatchRepository = strictMock(LinkCrawlBatchRepository.class);
    private final LinkBatchRunService linkBatchRunService = strictMock(LinkBatchRunService.class);
    private final Instant fixedNow = Instant.parse("2026-04-25T08:00:30Z");

    private final LinkBatchScheduler scheduler = new LinkBatchScheduler(linkCrawlBatchRepository, linkBatchRunService);

    @Test
    @DisplayName("현재 시각 이전에 실행되어야 하는 활성 배치를 자동 실행한다")
    void runDueBatchesRunsEligibleBatches() {
        LinkCrawlBatch dueBatch = createBatch("0 * * * * *");
        doReturn(List.of(dueBatch)).when(linkCrawlBatchRepository).findAllByActiveTrue();
        doReturn(strictMock(LinkBatchRunResponse.class))
                .when(linkBatchRunService)
                .run(Objects.requireNonNull(dueBatch.getId()), LinkCrawlRunTriggerType.SCHEDULED);

        scheduler.runDueBatches(fixedNow);

        verify(linkBatchRunService, times(1))
                .run(Objects.requireNonNull(dueBatch.getId()), LinkCrawlRunTriggerType.SCHEDULED);
    }

    @Test
    @DisplayName("같은 주기에 이미 실행된 배치는 다시 실행하지 않는다")
    void runDueBatchesSkipsAlreadyTriggeredBatch() {
        LinkCrawlBatch alreadyTriggeredBatch = createBatch("0 * * * * *", Instant.parse("2026-04-25T08:00:05Z"));
        doReturn(List.of(alreadyTriggeredBatch)).when(linkCrawlBatchRepository).findAllByActiveTrue();
        doReturn(LinkBatchRunResponse.builder()
                        .collectedCount(0)
                        .newLinkCount(0)
                        .existingLinkCount(0)
                        .skippedCount(0)
                        .build())
                .when(linkBatchRunService)
                .run(any(), any());

        scheduler.runDueBatches(fixedNow);

        verify(linkBatchRunService, never()).run(any(), any());
    }

    private LinkCrawlBatch createBatch(String cronExpression) {
        return createBatch(cronExpression, null);
    }

    private LinkCrawlBatch createBatch(String cronExpression, Instant lastTriggeredAt) {
        User companyUser = User.builder()
                .name("토스")
                .email("toss@example.com")
                .provider(OAuthProvider.SYSTEM)
                .identifier("company-" + UUID.randomUUID())
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/toss.png")
                .build();

        LinkCrawlBatch batch = LinkCrawlBatch.builder()
                .companyUser(companyUser)
                .name("토스 엔지니어링")
                .baseUrl("https://toss.tech")
                .pageUriTemplate("/category/engineering?page={page}")
                .itemSelector("a[href^='/article/']")
                .articleLinkSelector(":self")
                .titleSelector("div.title")
                .cronExpression(cronExpression)
                .lastTriggeredAt(lastTriggeredAt)
                .build();
        batch.setId(UUID.randomUUID());
        return batch;
    }
}

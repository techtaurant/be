package com.techtaurant.mainserver.link.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;

import com.techtaurant.mainserver.link.dto.CreateLinkCrawlBatchRequest;
import com.techtaurant.mainserver.link.dto.LinkBatchRunResponse;
import com.techtaurant.mainserver.link.dto.LinkCrawlBatchResponse;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunTriggerType;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlBatchRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

@DisplayName("LinkCrawlBatchAdminService 테스트")
class LinkCrawlBatchAdminServiceTest {
    private final LinkCrawlBatchRepository linkCrawlBatchRepository = strictMock(LinkCrawlBatchRepository.class);
    private final UserRepository userRepository = strictMock(UserRepository.class);
    private final LinkBatchRunService linkBatchRunService = strictMock(LinkBatchRunService.class);
    private final LinkCrawlBatchAdminService linkCrawlBatchAdminService =
            new LinkCrawlBatchAdminService(linkCrawlBatchRepository, userRepository, linkBatchRunService);

    @Test
    @DisplayName("배치 등록 전 크롤링 가능 여부를 검증한다")
    void createBatchValidatesCrawlableBatch() {
        User companyUser = createCompanyUser();
        UUID batchId = UUID.randomUUID();
        // Kotlin의 lateinit var savedBatch를 대신한다. 람다 안에서 지역 변수에 대입할 수 없어 참조 상자에 담는다.
        AtomicReference<LinkCrawlBatch> savedBatchReference = new AtomicReference<>();
        doReturn(Optional.of(companyUser)).when(userRepository).findById(Objects.requireNonNull(companyUser.getId()));
        doNothing().when(linkBatchRunService).validateCrawlable(any());
        doReturn(strictMock(LinkBatchRunResponse.class))
                .when(linkBatchRunService)
                .run(eq(batchId), any());
        doAnswer(invocation -> {
                    LinkCrawlBatch batch = invocation.getArgument(0);
                    batch.setId(batchId);
                    savedBatchReference.set(batch);
                    return batch;
                })
                .when(linkCrawlBatchRepository)
                .save(any());
        doAnswer(invocation -> Optional.of(savedBatchReference.get()))
                .when(linkCrawlBatchRepository)
                .findById(batchId);

        LinkCrawlBatchResponse response =
                linkCrawlBatchAdminService.createBatch(Objects.requireNonNull(companyUser.getId()), createRequest());

        assertEquals(batchId, response.getId());
        assertEquals("토스 링크 수집", response.getName());
        assertEquals(2, response.getEndPage());
        InOrder inOrder = inOrder(linkBatchRunService, linkCrawlBatchRepository);
        inOrder.verify(linkBatchRunService, calls(1)).validateCrawlable(any());
        inOrder.verify(linkCrawlBatchRepository, calls(1)).save(any());
        inOrder.verify(linkBatchRunService, calls(1)).run(batchId, LinkCrawlRunTriggerType.CREATED);
    }

    @Test
    @DisplayName("최초 수집 실행이 갱신한 lastTriggeredAt을 응답에 반영한다")
    void createBatchReturnsBatchStateUpdatedByInitialRun() {
        User companyUser = createCompanyUser();
        UUID batchId = UUID.randomUUID();
        Instant initialRunTriggeredAt = Instant.parse("2026-08-01T00:00:00Z");
        LinkCrawlBatch batchAfterInitialRun = createBatch();
        batchAfterInitialRun.setId(batchId);
        batchAfterInitialRun.setLastTriggeredAt(initialRunTriggeredAt);
        doReturn(Optional.of(companyUser)).when(userRepository).findById(Objects.requireNonNull(companyUser.getId()));
        doNothing().when(linkBatchRunService).validateCrawlable(any());
        doReturn(strictMock(LinkBatchRunResponse.class))
                .when(linkBatchRunService)
                .run(eq(batchId), any());
        doAnswer(invocation -> {
                    LinkCrawlBatch batch = invocation.getArgument(0);
                    batch.setId(batchId);
                    return batch;
                })
                .when(linkCrawlBatchRepository)
                .save(any());
        doReturn(Optional.of(batchAfterInitialRun))
                .when(linkCrawlBatchRepository)
                .findById(batchId);

        LinkCrawlBatchResponse response =
                linkCrawlBatchAdminService.createBatch(Objects.requireNonNull(companyUser.getId()), createRequest());

        assertEquals(initialRunTriggeredAt, response.getLastTriggeredAt());
    }

    private CreateLinkCrawlBatchRequest createRequest() {
        return CreateLinkCrawlBatchRequest.builder()
                .name("토스 링크 수집")
                .baseUrl("https://example.com")
                .pageUriTemplate("/articles?page={page}")
                .itemSelector(".article-card")
                .articleLinkSelector("a.article-link")
                .titleSelector(".title")
                .summarySelector(".summary")
                .createdAtSelectors(List.of(".created-date"))
                .tagNames(List.of("engineering"))
                .cronExpression("0 0 * * * *")
                .startPage(1)
                .endPage(2)
                .active(true)
                .build();
    }

    private LinkCrawlBatch createBatch() {
        return LinkCrawlBatch.builder()
                .companyUser(createCompanyUser())
                .name("토스 링크 수집")
                .baseUrl("https://example.com")
                .pageUriTemplate("/articles?page={page}")
                .itemSelector(".article-card")
                .articleLinkSelector("a.article-link")
                .titleSelector(".title")
                .summarySelector(".summary")
                .createdAtSelectors(".created-date")
                .tagNames("engineering")
                .cronExpression("0 0 * * * *")
                .startPage(1)
                .active(true)
                .build();
    }

    private User createCompanyUser() {
        User companyUser = User.builder()
                .name("토스")
                .email("company@example.com")
                .provider(OAuthProvider.SYSTEM)
                .identifier("company")
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/company.png")
                .build();
        companyUser.setId(UUID.randomUUID());
        return companyUser;
    }
}

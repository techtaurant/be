package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.link.dto.CreateLinkCrawlBatchRequest;
import com.techtaurant.mainserver.link.dto.LinkCrawlBatchListItemResponse;
import com.techtaurant.mainserver.link.dto.LinkCrawlBatchResponse;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunTriggerType;
import com.techtaurant.mainserver.link.enums.LinkStatus;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlBatchRepository;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LinkCrawlBatchAdminService {
    private final LinkCrawlBatchRepository linkCrawlBatchRepository;
    private final UserRepository userRepository;
    private final LinkBatchRunService linkBatchRunService;

    @Transactional
    public LinkCrawlBatchResponse createBatch(UUID companyUserId, CreateLinkCrawlBatchRequest request) {
        User companyUser = getCompanyUser(companyUserId);
        validateCronExpression(request.getCronExpression());

        LinkCrawlBatch batch = CreateLinkCrawlBatchRequest.toEntity(request, companyUser);
        linkBatchRunService.validateCrawlable(batch);
        UUID batchId =
                Objects.requireNonNull(linkCrawlBatchRepository.save(batch).getId());
        linkBatchRunService.run(batchId, LinkCrawlRunTriggerType.CREATED);

        return LinkCrawlBatchResponse.from(findBatchOrThrow(batchId));
    }

    @Transactional(readOnly = true)
    public List<LinkCrawlBatchListItemResponse> getBatches(UUID companyUserId) {
        getCompanyUser(companyUserId);
        return linkCrawlBatchRepository.findAllByCompanyUserId(companyUserId).stream()
                .sorted(Comparator.comparing(LinkCrawlBatch::getName))
                .map(LinkCrawlBatchListItemResponse::from)
                .toList();
    }

    /** 최초 수집 실행이 갱신한 lastTriggeredAt을 응답에 반영하기 위해 실행 이후 배치를 다시 읽는다. */
    private LinkCrawlBatch findBatchOrThrow(UUID batchId) {
        return linkCrawlBatchRepository
                .findById(batchId)
                .orElseThrow(() -> new ApiException(LinkStatus.LINK_CRAWL_BATCH_NOT_FOUND));
    }

    private User getCompanyUser(UUID companyUserId) {
        User user = userRepository
                .findById(companyUserId)
                .orElseThrow(() -> new ApiException(UserStatus.COMPANY_NOT_FOUND));

        if (user.getRole() != UserRole.COMPANY) {
            throw new ApiException(UserStatus.COMPANY_NOT_FOUND);
        }

        return user;
    }

    private void validateCronExpression(String cronExpression) {
        try {
            CronExpression.parse(cronExpression);
        } catch (Throwable exception) {
            throw new ApiException(LinkStatus.INVALID_LINK_CRAWL_BATCH_CRON_EXPRESSION);
        }
    }
}

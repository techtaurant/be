package com.techtaurant.mainserver.link.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunStatus;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunTriggerType;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LinkCrawlRun extends EntityBase {
    @NonNull
    private LinkCrawlBatch batch;

    @NonNull
    private LinkCrawlRunTriggerType triggerType;

    @NonNull
    private LinkCrawlRunStatus status;

    private int collectedCount;

    private int newLinkCount;

    private int existingLinkCount;

    private int skippedCount;

    private int failedJobCount;

    private Integer errorStatusCode;

    private String errorMessage;

    @NonNull
    private Instant startedAt;

    @NonNull
    private Instant finishedAt;

    /**
     * 저장된 status는 실행이 끝났을 때의 결과와 이후 이월 여부만 담는다.
     * 해소는 재시도, 정기 실행, 링크 직접 등록 어디서든 일어나므로 저장하지 않고, 조회할 때 이 실행에 연결된 미해소 실패 잡으로 판단한다.
     */
    public LinkCrawlRunStatus currentStatus(boolean hasUnresolvedFailedJobs) {
        if (hasUnresolvedFailedJobs) {
            return LinkCrawlRunStatus.UNRESOLVED;
        } else if (status == LinkCrawlRunStatus.UNRESOLVED) {
            return LinkCrawlRunStatus.RESOLVED;
        } else {
            return status;
        }
    }
}

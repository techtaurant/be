package com.techtaurant.mainserver.link.dto;

import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob;
import com.techtaurant.mainserver.link.entity.LinkCrawlRun;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "링크 수집 실패 잡 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LinkCrawlFailedJobResponse {
    @Schema(description = "실패 잡 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    @Schema(description = "마지막으로 이 URL을 실패시킨 실행 이력 ID. 실행 이력이 삭제되면 값이 없습니다", nullable = true)
    UUID lastRunId;

    @Schema(description = "배치 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID batchId;

    @Schema(description = "처리에 실패한 아티클 URL", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String articleUrl;

    @Schema(description = "마지막 실패 상태 코드", requiredMode = Schema.RequiredMode.REQUIRED)
    int errorStatusCode;

    @Schema(description = "마지막 실패 메시지", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String errorMessage;

    @Schema(description = "누적 실패 횟수", requiredMode = Schema.RequiredMode.REQUIRED)
    int failureCount;

    @Schema(description = "해소 시각", nullable = true)
    Instant resolvedAt;

    @Schema(description = "마지막 실패 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant lastFailedAt;

    @Schema(description = "실패 잡 생성 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant createdAt;

    @Schema(description = "실패 잡 수정 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant updatedAt;

    public static LinkCrawlFailedJobResponse from(LinkCrawlFailedJob failedJob) {
        UUID failedJobId = Objects.requireNonNull(failedJob.getId());
        LinkCrawlRun lastRun = failedJob.getLastRun();
        UUID lastRunId = lastRun == null ? null : lastRun.getId();
        UUID batchId = Objects.requireNonNull(failedJob.getBatch().getId());

        return LinkCrawlFailedJobResponse.builder()
                .id(failedJobId)
                .lastRunId(lastRunId)
                .batchId(batchId)
                .articleUrl(failedJob.getArticleUrl())
                .errorStatusCode(failedJob.getErrorStatusCode())
                .errorMessage(failedJob.getErrorMessage())
                .failureCount(failedJob.getFailureCount())
                .resolvedAt(failedJob.getResolvedAt())
                .lastFailedAt(failedJob.getLastFailedAt())
                .createdAt(failedJob.getCreatedAt())
                .updatedAt(failedJob.getUpdatedAt())
                .build();
    }
}

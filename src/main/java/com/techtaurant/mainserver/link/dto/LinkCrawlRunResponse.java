package com.techtaurant.mainserver.link.dto;

import com.techtaurant.mainserver.link.entity.LinkCrawlRun;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunStatus;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunTriggerType;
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

@Schema(description = "링크 수집 실행(run) 이력 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LinkCrawlRunResponse {
    @Schema(description = "실행 이력 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    @Schema(description = "배치 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID batchId;

    @Schema(description = "실행 트리거 유형", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    LinkCrawlRunTriggerType triggerType;

    @Schema(
            description = "실행 상태 (COMPLETED: 실패 없음, UNRESOLVED: 이 실행에 미해소 실패 잡 존재, "
                    + "RESOLVED: 실패 잡이 재시도·정기 실행·링크 직접 등록으로 모두 해소, "
                    + "CARRIED_OVER: 미해소 실패 잡이 같은 URL을 다시 실패시킨 이후 실행으로 넘어가 이 실행에서는 처리할 잡이 없음, FAILED: 실행 자체 실패)",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    LinkCrawlRunStatus status;

    @Schema(description = "정상 파싱된 링크 수", requiredMode = Schema.RequiredMode.REQUIRED)
    int collectedCount;

    @Schema(description = "새로 생성된 링크 수", requiredMode = Schema.RequiredMode.REQUIRED)
    int newLinkCount;

    @Schema(description = "기존 링크를 재사용한 수", requiredMode = Schema.RequiredMode.REQUIRED)
    int existingLinkCount;

    @Schema(description = "selector 미일치 등으로 건너뛴 수", requiredMode = Schema.RequiredMode.REQUIRED)
    int skippedCount;

    @Schema(description = "실패 잡으로 기록된 링크 수", requiredMode = Schema.RequiredMode.REQUIRED)
    int failedJobCount;

    @Schema(description = "실행 자체 실패 시 오류 상태 코드")
    Integer errorStatusCode;

    @Schema(description = "실행 자체 실패 시 오류 메시지")
    String errorMessage;

    @Schema(description = "아직 해소되지 않은 실패 잡 존재 여부", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean hasUnresolvedFailedJobs;

    @Schema(description = "실행 시작 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant startedAt;

    @Schema(description = "실행 종료 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant finishedAt;

    @Schema(description = "이력 생성 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant createdAt;

    public static LinkCrawlRunResponse from(LinkCrawlRun run, boolean hasUnresolvedFailedJobs) {
        UUID runId = Objects.requireNonNull(run.getId());
        UUID batchId = Objects.requireNonNull(run.getBatch().getId());

        return LinkCrawlRunResponse.builder()
                .id(runId)
                .batchId(batchId)
                .triggerType(run.getTriggerType())
                .status(run.currentStatus(hasUnresolvedFailedJobs))
                .collectedCount(run.getCollectedCount())
                .newLinkCount(run.getNewLinkCount())
                .existingLinkCount(run.getExistingLinkCount())
                .skippedCount(run.getSkippedCount())
                .failedJobCount(run.getFailedJobCount())
                .errorStatusCode(run.getErrorStatusCode())
                .errorMessage(run.getErrorMessage())
                .hasUnresolvedFailedJobs(hasUnresolvedFailedJobs)
                .startedAt(run.getStartedAt())
                .finishedAt(run.getFinishedAt())
                .createdAt(run.getCreatedAt())
                .build();
    }
}

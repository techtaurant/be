package com.techtaurant.mainserver.link.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "링크 수집 배치 실행 결과")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LinkBatchRunResponse {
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
}

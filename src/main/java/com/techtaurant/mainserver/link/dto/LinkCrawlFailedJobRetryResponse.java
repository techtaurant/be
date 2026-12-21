package com.techtaurant.mainserver.link.dto;

import com.techtaurant.mainserver.link.enums.LinkCrawlRunStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "실행 이력의 미해소 실패 잡 재시도 결과")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LinkCrawlFailedJobRetryResponse {
    @Schema(description = "재시도한 실패 잡 수", requiredMode = Schema.RequiredMode.REQUIRED)
    int retriedCount;

    @Schema(description = "재시도로 해소된 실패 잡 수", requiredMode = Schema.RequiredMode.REQUIRED)
    int resolvedCount;

    @Schema(description = "재시도 후에도 해소되지 않은 실패 잡 수", requiredMode = Schema.RequiredMode.REQUIRED)
    int stillUnresolvedCount;

    @Schema(description = "재시도 후 실행 이력 상태", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    LinkCrawlRunStatus runStatus;
}

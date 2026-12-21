package com.techtaurant.mainserver.link.dto;

import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "링크 수집 배치 목록 조회 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LinkCrawlBatchListItemResponse {
    @Schema(description = "배치 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    @Schema(description = "회사 사용자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID companyUserId;

    @Schema(description = "배치 이름", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    @Schema(description = "기준 base URL", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String baseUrl;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String cronExpression;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    int startPage;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    int endPage;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    boolean active;

    Instant lastTriggeredAt;

    public static LinkCrawlBatchListItemResponse from(LinkCrawlBatch batch) {
        UUID batchId = batch.getId();
        if (batchId == null) {
            throw new IllegalStateException("배치 ID가 없습니다");
        }
        UUID companyUserId = batch.getCompanyUser().getId();
        if (companyUserId == null) {
            throw new IllegalStateException("회사 사용자 ID가 없습니다");
        }

        return LinkCrawlBatchListItemResponse.builder()
                .id(batchId)
                .companyUserId(companyUserId)
                .name(batch.getName())
                .baseUrl(batch.getBaseUrl())
                .cronExpression(batch.getCronExpression())
                .startPage(batch.getStartPage())
                .endPage(batch.getEndPage())
                .active(batch.getActive())
                .lastTriggeredAt(batch.getLastTriggeredAt())
                .build();
    }
}

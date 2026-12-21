package com.techtaurant.mainserver.link.dto;

import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "링크 수집 배치 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LinkCrawlBatchResponse {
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

    @Schema(description = "페이지 URI 템플릿", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String pageUriTemplate;

    @Schema(description = "카드 selector", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String itemSelector;

    @Schema(description = "링크 selector", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String articleLinkSelector;

    @Schema(description = "제목 selector", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String titleSelector;

    @Schema(description = "요약 selector", nullable = true)
    String summarySelector;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    List<String> createdAtSelectors;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    List<String> tagNames;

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

    public static LinkCrawlBatchResponse from(LinkCrawlBatch batch) {
        UUID batchId = batch.getId();
        if (batchId == null) {
            throw new IllegalStateException("배치 ID가 없습니다");
        }
        UUID companyUserId = batch.getCompanyUser().getId();
        if (companyUserId == null) {
            throw new IllegalStateException("회사 사용자 ID가 없습니다");
        }

        return LinkCrawlBatchResponse.builder()
                .id(batchId)
                .companyUserId(companyUserId)
                .name(batch.getName())
                .baseUrl(batch.getBaseUrl())
                .pageUriTemplate(batch.getPageUriTemplate())
                .itemSelector(batch.getItemSelector())
                .articleLinkSelector(batch.getArticleLinkSelector())
                .titleSelector(batch.getTitleSelector())
                .summarySelector(batch.getSummarySelector())
                .createdAtSelectors(toLineList(batch.getCreatedAtSelectors()))
                .tagNames(toLineList(batch.getTagNames()))
                .cronExpression(batch.getCronExpression())
                .startPage(batch.getStartPage())
                .endPage(batch.getEndPage())
                .active(batch.getActive())
                .lastTriggeredAt(batch.getLastTriggeredAt())
                .build();
    }

    private static List<String> toLineList(String lineSeparatedText) {
        if (lineSeparatedText == null) {
            return Collections.emptyList();
        }
        return lineSeparatedText
                .lines()
                .map(UnicodeWhitespace::trim)
                .filter(line -> !line.isEmpty())
                .toList();
    }
}

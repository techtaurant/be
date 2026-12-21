package com.techtaurant.mainserver.link.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.post.entity.TaggedContent;
import com.techtaurant.mainserver.user.entity.User;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Collections;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "링크 수집 배치 등록 요청")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CreateLinkCrawlBatchRequest {
    @NotBlank(message = "배치 이름은 필수입니다")
    @Size(max = 100, message = "배치 이름은 최대 100자까지 가능합니다")
    @Schema(description = "배치 이름", example = "토스 테크 링크 수집", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    @NotBlank(message = "baseUrl은 필수입니다")
    @Schema(description = "크롤링 기준 base URL", example = "https://toss.tech", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String baseUrl;

    @NotBlank(message = "pageUriTemplate은 필수입니다")
    @Schema(
            description = "페이지 URI 템플릿. {page} 치환자를 사용합니다.",
            example = "/?page={page}",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String pageUriTemplate;

    @NotBlank(message = "itemSelector는 필수입니다")
    @Schema(
            description = "목록 페이지에서 각 게시물 카드 전체를 선택하는 selector",
            example =
                    "a[data-log-name='item'][data-log-section_type='new'][data-log-item_type='article'][href^='/article/']",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String itemSelector;

    @NotBlank(message = "articleLinkSelector는 필수입니다")
    @Schema(
            description = "itemSelector로 찾은 카드 내부에서 링크를 선택하는 selector. 카드 자체가 a 태그면 :self 사용 가능",
            example = ":self",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String articleLinkSelector;

    @NotBlank(message = "titleSelector는 필수입니다")
    @Schema(description = "카드 내부 제목 selector", example = "div._13swo3b7", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String titleSelector;

    @Schema(description = "카드 내부 요약 selector", example = "div._13swo3b8", nullable = true)
    String summarySelector;

    @ArraySchema(
            schema =
                    @Schema(
                            description =
                                    "링크 생성일 selector. ISO 날짜/시간, '2023년 6월 20일', '2023. 6. 20', '2023/6/20' 형식의 텍스트를 읽습니다.",
                            example = "div.o6bzluc",
                            requiredMode = Schema.RequiredMode.REQUIRED))
    @Builder.Default
    @NonNull
    List<String> createdAtSelectors = Collections.emptyList();

    @Size(max = TaggedContent.MAX_TAG_COUNT, message = "태그는 최대 10개까지 설정할 수 있습니다")
    @ArraySchema(
            maxItems = TaggedContent.MAX_TAG_COUNT,
            schema =
                    @Schema(
                            description = "수집된 링크에 부여할 태그명",
                            example = "toss-tech",
                            requiredMode = Schema.RequiredMode.REQUIRED))
    @Builder.Default
    @NonNull
    List<String> tagNames = Collections.emptyList();

    @NotBlank(message = "cronExpression은 필수입니다")
    @Schema(description = "cron 표현식", example = "0 0 * * * *", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String cronExpression;

    @Min(value = 1, message = "startPage는 1 이상이어야 합니다")
    @Schema(description = "시작 페이지", example = "2", requiredMode = Schema.RequiredMode.REQUIRED)
    int startPage;

    @Min(value = 1, message = "endPage는 1 이상이어야 합니다")
    @Schema(description = "최초 등록 수집과 이후 실행에서 탐색할 마지막 페이지", example = "20", requiredMode = Schema.RequiredMode.REQUIRED)
    int endPage;

    @Schema(description = "배치 활성화 여부", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    @Builder.Default
    boolean active = true;

    // getter 이름을 getIsPageRangeValid로 바꾸면 검증 오류의 필드 경로가 pageRangeValid에서 isPageRangeValid로 달라지므로 Kotlin이 만들던 이름을 그대로
    // 둔다.
    @JsonIgnore
    @AssertTrue(message = "endPage는 startPage보다 작을 수 없습니다")
    @Schema(hidden = true)
    public boolean isPageRangeValid() {
        return endPage >= startPage;
    }

    public static LinkCrawlBatch toEntity(CreateLinkCrawlBatchRequest request, User companyUser) {
        String summarySelector = request.getSummarySelector();
        String trimmedSummarySelector = summarySelector == null ? null : UnicodeWhitespace.trim(summarySelector);
        if (trimmedSummarySelector != null && trimmedSummarySelector.isEmpty()) {
            trimmedSummarySelector = null;
        }

        return LinkCrawlBatch.builder()
                .companyUser(companyUser)
                .name(UnicodeWhitespace.trim(request.getName()))
                .baseUrl(UnicodeWhitespace.trim(request.getBaseUrl()))
                .pageUriTemplate(UnicodeWhitespace.trim(request.getPageUriTemplate()))
                .itemSelector(UnicodeWhitespace.trim(request.getItemSelector()))
                .articleLinkSelector(UnicodeWhitespace.trim(request.getArticleLinkSelector()))
                .titleSelector(UnicodeWhitespace.trim(request.getTitleSelector()))
                .summarySelector(trimmedSummarySelector)
                .createdAtSelectors(normalizeLines(request.getCreatedAtSelectors()))
                .tagNames(normalizeLines(request.getTagNames()))
                .cronExpression(UnicodeWhitespace.trim(request.getCronExpression()))
                .startPage(request.getStartPage())
                .endPage(request.getEndPage())
                .active(request.getActive())
                .build();
    }

    private static String normalizeLines(List<String> values) {
        List<String> normalizedValues = values.stream()
                .map(UnicodeWhitespace::trim)
                .filter(value -> !value.isEmpty())
                .distinct()
                .toList();
        if (normalizedValues.isEmpty()) {
            return null;
        }
        return String.join("\n", normalizedValues);
    }

    /**
     * Kotlin 원본의 기본값은 startPage = 1, endPage = startPage였다.
     * endPage의 기본값이 다른 필드를 따라가므로 @Builder.Default로는 표현할 수 없어, builder의 해당 부분만 직접 쓴다.
     * 나머지 필드와 메서드는 Lombok이 채운다. 원시 타입을 유지하므로 JSON의 null은 Kotlin 때와 같이 0으로 들어온다.
     */
    public static class CreateLinkCrawlBatchRequestBuilder {
        private int startPage = 1;
        private int endPage = 1;
        private boolean isEndPageSpecified;

        public CreateLinkCrawlBatchRequestBuilder startPage(int startPage) {
            this.startPage = startPage;
            if (!isEndPageSpecified) {
                this.endPage = startPage;
            }
            return this;
        }

        public CreateLinkCrawlBatchRequestBuilder endPage(int endPage) {
            this.endPage = endPage;
            this.isEndPageSpecified = true;
            return this;
        }
    }
}

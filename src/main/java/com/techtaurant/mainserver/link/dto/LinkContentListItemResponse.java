package com.techtaurant.mainserver.link.dto;

import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.post.entity.Tag;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "링크 정적 콘텐츠 목록 아이템")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LinkContentListItemResponse {
    @Schema(description = "링크 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    @Schema(description = "제목", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String title;

    @Schema(description = "원문 URL", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String url;

    @Schema(description = "짧은 설명", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String summary;

    @Schema(description = "최초 출처 사용자 ID", nullable = true)
    UUID sourceCompanyUserId;

    @ArraySchema(
            schema =
                    @Schema(
                            description = "링크 태그명",
                            example = "engineering",
                            requiredMode = Schema.RequiredMode.REQUIRED))
    @NonNull
    List<String> tags;

    @Schema(description = "링크 생성일", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant createdAt;

    @Schema(description = "최종 수정일", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant updatedAt;

    @Schema(description = "조회수 합계", requiredMode = Schema.RequiredMode.REQUIRED)
    long viewCount;

    @Schema(description = "좋아요수 합계", requiredMode = Schema.RequiredMode.REQUIRED)
    long likeCount;

    @Schema(description = "저장수 합계", requiredMode = Schema.RequiredMode.REQUIRED)
    long saveCount;

    public static LinkContentListItemResponse from(Link link, UUID sourceCompanyUserId, LinkStatsResponse stats) {
        UUID linkId = link.getId();
        if (linkId == null) {
            throw new IllegalStateException("링크 ID가 없습니다");
        }
        List<String> sortedTagNames =
                link.getTags().stream().map(Tag::getName).sorted().toList();

        return LinkContentListItemResponse.builder()
                .id(linkId)
                .title(link.getTitle())
                .url(link.getUrl())
                .summary(link.getSummary())
                .sourceCompanyUserId(sourceCompanyUserId)
                .tags(sortedTagNames)
                .createdAt(link.getCreatedAt())
                .updatedAt(link.getUpdatedAt())
                .viewCount(stats == null ? 0 : stats.getViewCount())
                .likeCount(stats == null ? 0 : stats.getLikeCount())
                .saveCount(stats == null ? 0 : stats.getSaveCount())
                .build();
    }
}

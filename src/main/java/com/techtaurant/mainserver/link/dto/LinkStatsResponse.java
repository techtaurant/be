package com.techtaurant.mainserver.link.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "링크 통계 합계 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LinkStatsResponse {
    @Schema(description = "링크 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID linkId;

    @Schema(description = "조회수 합계", requiredMode = Schema.RequiredMode.REQUIRED)
    long viewCount;

    @Schema(description = "좋아요수 합계", requiredMode = Schema.RequiredMode.REQUIRED)
    long likeCount;

    @Schema(description = "저장수 합계", requiredMode = Schema.RequiredMode.REQUIRED)
    long saveCount;
}

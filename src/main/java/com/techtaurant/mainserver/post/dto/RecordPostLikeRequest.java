package com.techtaurant.mainserver.post.dto;

import com.techtaurant.mainserver.common.enums.LikeStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 좋아요 상태 기록 요청 DTO
 * 사용자의 게시글에 대한 평가를 기록합니다.
 */
@Schema(description = "좋아요 상태 기록 요청")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class RecordPostLikeRequest {
    /** 좋아요 상태 (NONE: 취소, LIKE: 좋아요, DISLIKE: 싫어요) */
    @NotNull(message = "좋아요 상태는 필수입니다")
    @Schema(
            description = "좋아요 상태 (NONE: 취소, LIKE: 좋아요, DISLIKE: 싫어요)",
            example = "LIKE",
            required = true,
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    LikeStatus likeStatus;
}

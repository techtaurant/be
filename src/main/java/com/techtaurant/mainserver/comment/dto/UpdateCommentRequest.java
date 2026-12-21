package com.techtaurant.mainserver.comment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 댓글 수정 요청 DTO
 */
@Schema(description = "댓글 수정 요청")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UpdateCommentRequest {
    /** 수정할 댓글 내용 (필수) */
    @NotBlank(message = "댓글 내용은 필수입니다")
    @Schema(description = "수정할 댓글 내용", example = "수정된 댓글 내용입니다.", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String content;
}

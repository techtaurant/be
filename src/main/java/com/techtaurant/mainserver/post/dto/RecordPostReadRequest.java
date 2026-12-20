package com.techtaurant.mainserver.post.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 읽음 상태 변경 요청 DTO
 * 사용자가 게시물을 읽음/안읽음으로 표시할 때 사용합니다.
 */
@Schema(description = "읽음 상태 변경 요청")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class RecordPostReadRequest {
    /** 읽음 상태 (true: 읽음 표시, false: 안읽음 표시) */
    @NotNull(message = "읽음 상태는 필수입니다")
    @Schema(
            description = "읽음 상태 (true: 읽음 표시, false: 안읽음 표시)",
            example = "true",
            required = true,
            requiredMode = Schema.RequiredMode.REQUIRED)
    boolean isRead;
}

package com.techtaurant.mainserver.link.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "링크 읽음 상태 변경 요청")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class RecordLinkReadRequest {
    @NotNull(message = "읽음 상태는 필수입니다")
    @Schema(description = "읽음 상태 (true: 읽음, false: 안읽음)", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean isRead;
}

package com.techtaurant.mainserver.common.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "검증 오류 응답 데이터")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ValidationErrorResponse {
    @Schema(description = "필드별 검증 오류 메시지", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Map<String, String> errors;
}

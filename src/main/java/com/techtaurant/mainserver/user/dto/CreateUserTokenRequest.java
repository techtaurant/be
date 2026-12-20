package com.techtaurant.mainserver.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "사용자 토큰 발급 요청")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CreateUserTokenRequest {
    @NotBlank(message = "토큰 이름은 필수입니다")
    @Size(max = 100, message = "토큰 이름은 최대 100자까지 가능합니다")
    @Schema(description = "관리자가 식별할 토큰 이름", example = "토스 기술블로그 수집 봇", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;
}

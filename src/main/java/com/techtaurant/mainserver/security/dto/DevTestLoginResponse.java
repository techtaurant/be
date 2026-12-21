package com.techtaurant.mainserver.security.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 개발 환경 테스트 로그인 응답 DTO
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class DevTestLoginResponse {
    /** 액세스 토큰 */
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String accessToken;

    /** 리프레시 토큰 */
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String refreshToken;
}

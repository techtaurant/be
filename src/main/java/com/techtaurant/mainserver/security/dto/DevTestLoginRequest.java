package com.techtaurant.mainserver.security.dto;

import com.techtaurant.mainserver.user.enums.UserRole;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 개발 환경 테스트 로그인 요청 DTO
 */
@Schema(description = "개발 환경 테스트 로그인 요청")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class DevTestLoginRequest {
    /** 테스트 사용자 식별자 */
    @NotBlank(message = "식별자는 필수입니다")
    @Schema(description = "테스트 사용자 식별자", example = "dev-test-user", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String identifier;

    /** 개발 환경 고정 비밀번호 (dev-password) */
    @NotBlank(message = "비밀번호는 필수입니다")
    @Schema(description = "개발 환경 비밀번호", example = "dev-password", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String password;

    /** 테스트 사용자 권한, 기본값은 USER */
    @Schema(
            description = "테스트 사용자 권한",
            example = "USER",
            allowableValues = {"USER", "ADMIN"},
            defaultValue = "USER")
    @Builder.Default
    @NonNull
    UserRole role = UserRole.USER;
}

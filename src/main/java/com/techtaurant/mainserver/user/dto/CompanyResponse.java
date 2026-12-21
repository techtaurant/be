package com.techtaurant.mainserver.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "회사 정보 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CompanyResponse {
    @Schema(
            description = "회사 사용자 ID",
            example = "01234567-89ab-cdef-0123-456789abcdef",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    @Schema(description = "회사명", example = "토스", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    @Schema(description = "회사 이메일", example = "contact@toss.im", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String email;

    @Schema(
            description = "회사 프로필 이미지 URL",
            example = "https://static.toss.im/logo.png",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String profileImageUrl;

    public static CompanyResponse from(UserResponse userResponse) {
        return CompanyResponse.builder()
                .id(userResponse.getId())
                .name(userResponse.getName())
                .email(userResponse.getEmail())
                .profileImageUrl(userResponse.getProfileImageUrl())
                .build();
    }
}

package com.techtaurant.mainserver.user.dto;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "사용자 정보 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserResponse {
    @Schema(
            description = "사용자 ID",
            example = "01234567-89ab-cdef-0123-456789abcdef",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    @Schema(description = "이름", example = "홍길동", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    @Schema(description = "이메일", example = "user@example.com", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String email;

    @Schema(
            description = "프로필 이미지 URL",
            example = "https://example.com/profile.jpg",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String profileImageUrl;

    public static UserResponse from(User user, String profileImageUrl) {
        UUID id = user.getId();
        if (id == null) {
            throw new ApiException(UserStatus.ID_NOT_FOUND);
        }
        return UserResponse.builder()
                .id(id)
                .name(user.getName())
                .email(user.getEmail())
                .profileImageUrl(profileImageUrl)
                .build();
    }
}

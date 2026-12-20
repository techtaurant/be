package com.techtaurant.mainserver.user.dto;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.enums.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "사용자 역할 변경 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UpdateUserRoleResponse {
    @Schema(description = "역할이 변경된 사용자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID userId;

    @Schema(
            description = "변경된 사용자 역할",
            example = "ADMIN",
            allowableValues = {"USER", "ADMIN"},
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UserRole role;

    public static UpdateUserRoleResponse from(User user) {
        UUID userId = user.getId();
        if (userId == null) {
            throw new ApiException(UserStatus.ID_NOT_FOUND);
        }
        return UpdateUserRoleResponse.builder()
                .userId(userId)
                .role(user.getRole())
                .build();
    }
}

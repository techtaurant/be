package com.techtaurant.mainserver.user.dto;

import com.techtaurant.mainserver.user.enums.UserRole;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "사용자 역할 변경 요청")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UpdateUserRoleRequest {
    @Schema(
            description = "변경할 사용자 역할",
            example = "ADMIN",
            allowableValues = {"USER", "ADMIN"},
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UserRole role;
}

package com.techtaurant.mainserver.user.dto;

import com.techtaurant.mainserver.user.entity.UserBan;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "사용자 차단 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserBanResponse {
    @Schema(description = "차단 대상 사용자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID userId;

    @Schema(description = "차단 대상 사용자 이름", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    @Schema(description = "차단 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant bannedAt;

    public static UserBanResponse from(UserBan userBan) {
        return UserBanResponse.builder()
                .userId(Objects.requireNonNull(userBan.getBannedUser().getId()))
                .name(userBan.getBannedUser().getName())
                .bannedAt(userBan.getCreatedAt())
                .build();
    }
}

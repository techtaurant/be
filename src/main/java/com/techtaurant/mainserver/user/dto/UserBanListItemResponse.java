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

@Schema(description = "차단한 사용자 목록 아이템 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserBanListItemResponse {
    @Schema(description = "차단 대상 사용자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID userId;

    @Schema(description = "차단 대상 사용자 이름", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    @Schema(description = "차단 대상 사용자 프로필 이미지 URL", nullable = true)
    String profileImageUrl;

    @Schema(description = "차단 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant bannedAt;

    public static UserBanListItemResponse from(UserBan userBan, String profileImageUrl) {
        return UserBanListItemResponse.builder()
                .userId(Objects.requireNonNull(userBan.getBannedUser().getId()))
                .name(userBan.getBannedUser().getName())
                .profileImageUrl(profileImageUrl)
                .bannedAt(userBan.getCreatedAt())
                .build();
    }
}

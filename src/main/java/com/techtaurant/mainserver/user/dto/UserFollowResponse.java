package com.techtaurant.mainserver.user.dto;

import com.techtaurant.mainserver.user.entity.UserFollow;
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

@Schema(description = "사용자 팔로우 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserFollowResponse {
    @Schema(description = "팔로우한 사용자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID userId;

    @Schema(description = "팔로우한 사용자 이름", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    @Schema(description = "팔로우 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant followedAt;

    public static UserFollowResponse from(UserFollow userFollow) {
        return UserFollowResponse.builder()
                .userId(Objects.requireNonNull(userFollow.getFollowing().getId()))
                .name(userFollow.getFollowing().getName())
                .followedAt(userFollow.getCreatedAt())
                .build();
    }
}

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

@Schema(description = "사용자 팔로워/팔로잉 목록 아이템 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserFollowListItemResponse {
    @Schema(description = "사용자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID userId;

    @Schema(description = "사용자 이름", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    @Schema(description = "사용자 프로필 이미지 URL", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String profileImageUrl;

    @Schema(description = "팔로우 생성 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant followedAt;

    public static UserFollowListItemResponse fromFollowing(UserFollow userFollow, String profileImageUrl) {
        return UserFollowListItemResponse.builder()
                .userId(Objects.requireNonNull(userFollow.getFollowing().getId()))
                .name(userFollow.getFollowing().getName())
                .profileImageUrl(profileImageUrl)
                .followedAt(userFollow.getCreatedAt())
                .build();
    }

    public static UserFollowListItemResponse fromFollower(UserFollow userFollow, String profileImageUrl) {
        return UserFollowListItemResponse.builder()
                .userId(Objects.requireNonNull(userFollow.getFollower().getId()))
                .name(userFollow.getFollower().getName())
                .profileImageUrl(profileImageUrl)
                .followedAt(userFollow.getCreatedAt())
                .build();
    }
}

package com.techtaurant.mainserver.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "사용자 팔로워 수/팔로우 수 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserFollowCountResponse {
    @Schema(description = "팔로워 수", example = "12", requiredMode = Schema.RequiredMode.REQUIRED)
    long followerCount;

    @Schema(description = "팔로우 수", example = "7", requiredMode = Schema.RequiredMode.REQUIRED)
    long followingCount;
}

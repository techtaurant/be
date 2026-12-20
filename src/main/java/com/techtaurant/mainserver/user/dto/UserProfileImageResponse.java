package com.techtaurant.mainserver.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "사용자 프로필 이미지 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserProfileImageResponse {
    @Schema(description = "사용자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID userId;

    @Schema(description = "작성자 이름", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String authorName;

    @Schema(description = "프로필 이미지 URL", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String profileImageUrl;
}

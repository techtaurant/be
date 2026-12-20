package com.techtaurant.mainserver.user.dto;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.user.entity.UserToken;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "사용자 토큰 발급 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserTokenResponse {
    @Schema(
            description = "사용자 토큰 ID",
            example = "01234567-89ab-cdef-0123-456789abcdef",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    @Schema(
            description = "토큰이 연결된 사용자 ID",
            example = "01234567-89ab-cdef-0123-456789abcdef",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID userId;

    @Schema(description = "관리자가 식별할 토큰 이름", example = "토스 기술블로그 수집 봇", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    @Schema(description = "발급된 JWT 원문. 이 응답 이후에는 다시 조회할 수 없습니다.", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String token;

    @Schema(description = "영구 토큰 여부", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean permanent;

    @Schema(description = "토큰 생성 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant createdAt;

    public static UserTokenResponse from(UserToken userToken, String token) {
        UUID id = userToken.getId();
        if (id == null) {
            throw new ApiException(DefaultStatus.SERVER_ERROR, "사용자 토큰 ID가 없습니다");
        }
        UUID userId = userToken.getUser().getId();
        if (userId == null) {
            throw new ApiException(DefaultStatus.SERVER_ERROR, "사용자 ID가 없습니다");
        }
        return UserTokenResponse.builder()
                .id(id)
                .userId(userId)
                .name(userToken.getName())
                .token(token)
                .permanent(true)
                .createdAt(userToken.getCreatedAt())
                .build();
    }
}

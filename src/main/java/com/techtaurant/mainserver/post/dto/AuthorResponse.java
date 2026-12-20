package com.techtaurant.mainserver.post.dto;

import com.techtaurant.mainserver.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 작성자 정보 응답 DTO
 */
@Schema(description = "작성자 정보")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class AuthorResponse {
    /** 작성자 ID */
    @Schema(description = "작성자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    /** 작성자 이름 */
    @Schema(description = "작성자 이름", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    /** 프로필 이미지 URL */
    @Schema(description = "프로필 이미지 URL", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String profileImageUrl;

    public static AuthorResponse from(User user, String profileImageUrl) {
        return AuthorResponse.builder()
                .id(Objects.requireNonNull(user.getId()))
                .name(user.getName())
                .profileImageUrl(profileImageUrl)
                .build();
    }
}

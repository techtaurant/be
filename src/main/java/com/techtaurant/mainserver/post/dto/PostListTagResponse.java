package com.techtaurant.mainserver.post.dto;

import com.techtaurant.mainserver.post.entity.Tag;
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
 * 게시물 목록 태그 응답 DTO
 */
@Schema(description = "게시물 목록의 태그 정보")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PostListTagResponse {
    /** 태그 ID */
    @Schema(description = "태그 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    /** 태그 이름 */
    @Schema(description = "태그 이름", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    public static PostListTagResponse from(Tag tag) {
        return PostListTagResponse.builder()
                .id(Objects.requireNonNull(tag.getId()))
                .name(tag.getName())
                .build();
    }
}

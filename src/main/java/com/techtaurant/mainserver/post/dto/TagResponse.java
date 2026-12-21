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
 * 태그 응답 DTO
 */
@Schema(description = "태그 정보")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class TagResponse {
    /** 태그 ID */
    @Schema(description = "태그 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    /** 태그 이름 */
    @Schema(description = "태그 이름", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    @Schema(description = "태그에 속한 게시물 수", requiredMode = Schema.RequiredMode.REQUIRED)
    long postCount;

    public static TagResponse from(Tag tag, long postCount) {
        return TagResponse.builder()
                .id(Objects.requireNonNull(tag.getId()))
                .name(tag.getName())
                .postCount(postCount)
                .build();
    }
}

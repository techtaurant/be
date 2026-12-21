package com.techtaurant.mainserver.post.dto;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.Tag;
import com.techtaurant.mainserver.post.enums.PostStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 게시물 응답 DTO
 */
@Schema(description = "게시물 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PostResponse {
    @Schema(
            description = "게시물 ID",
            example = "01234567-89ab-cdef-0123-456789abcdef",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    @Schema(description = "제목", example = "Spring Boot 시작하기", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String title;

    @Schema(description = "본문", example = "Spring Boot를 사용하면...", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String content;

    @Schema(
            description = "작성자 ID",
            example = "01234567-89ab-cdef-0123-456789abcdef",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID authorId;

    @Schema(description = "작성자 이름", example = "홍길동", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String authorName;

    @Schema(description = "카테고리 경로", example = "java/spring/deepdive")
    String categoryPath;

    @Schema(description = "태그 목록", example = "[\"spring\", \"backend\"]", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    List<String> tags;

    @Schema(description = "생성일시", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant createdAt;

    @Schema(description = "수정일시", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant updatedAt;

    public static PostResponse from(Post post) {
        UUID id = post.getId();
        if (id == null) {
            throw new ApiException(PostStatus.POST_NOT_FOUND);
        }
        UUID authorId = post.getAuthor().getId();
        if (authorId == null) {
            throw new ApiException(PostStatus.POST_NOT_FOUND);
        }
        Category category = post.getCategory();

        return PostResponse.builder()
                .id(id)
                .title(post.getTitle())
                .content(post.getContent())
                .authorId(authorId)
                .authorName(post.getAuthor().getName())
                .categoryPath(category == null ? null : category.getPath())
                .tags(post.getTags().stream().map(Tag::getName).toList())
                .createdAt(post.getCreatedAt())
                .updatedAt(post.getUpdatedAt())
                .build();
    }
}

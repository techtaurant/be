package com.techtaurant.mainserver.post.dto;

import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.infrastructure.out.CategoryWithPostCountProjection;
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
 * 카테고리 응답 DTO
 */
@Schema(description = "카테고리 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CategoryResponse {
    /** 카테고리 고유 ID */
    @Schema(description = "카테고리 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    /** 카테고리 이름 */
    @Schema(description = "카테고리 이름", example = "spring", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    /** 전체 경로 (예: "java/spring/deepdive") */
    @Schema(description = "전체 경로", example = "java/spring/deepdive", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String path;

    /** 현재 depth (1~5) */
    @Schema(description = "depth (1~5)", example = "2", requiredMode = Schema.RequiredMode.REQUIRED)
    int depth;

    /** 부모 카테고리 ID (최상위 카테고리인 경우 null) */
    @Schema(description = "부모 카테고리 ID (최상위인 경우 null)")
    UUID parentId;

    /** 카테고리 자신과 하위 카테고리에 속한 게시물 개수 */
    @Schema(description = "카테고리 자신과 하위 카테고리에 속한 게시물 개수", example = "3", requiredMode = Schema.RequiredMode.REQUIRED)
    long postCount;

    public static CategoryResponse from(Category category, long postCount) {
        Category parent = category.getParent();
        return CategoryResponse.builder()
                .id(Objects.requireNonNull(category.getId()))
                .name(category.getName())
                .path(category.getPath())
                .depth(category.getDepth())
                .parentId(parent == null ? null : parent.getId())
                .postCount(postCount)
                .build();
    }

    public static CategoryResponse from(Category category) {
        return from(category, 0);
    }

    public static CategoryResponse from(CategoryWithPostCountProjection projection) {
        return CategoryResponse.builder()
                .id(projection.getId())
                .name(projection.getName())
                .path(projection.getPath())
                .depth(projection.getDepth())
                .parentId(projection.getParentId())
                .postCount(projection.getPostCount())
                .build();
    }
}

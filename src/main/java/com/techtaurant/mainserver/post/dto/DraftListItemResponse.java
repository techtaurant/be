package com.techtaurant.mainserver.post.dto;

import com.techtaurant.mainserver.post.entity.Post;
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

/**
 * 임시 저장 게시물 목록 아이템 응답 DTO
 *
 * DRAFT 상태의 게시물 목록 조회 시 사용됩니다.
 * 조회수, 좋아요수, 읽음 여부 등의 통계 정보는 포함하지 않습니다.
 */
@Schema(description = "임시 저장 게시물 목록 아이템")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class DraftListItemResponse {
    /** 게시물 ID */
    @Schema(
            description = "게시물 ID",
            example = "550e8400-e29b-41d4-a716-446655440000",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    /** 게시물 제목 */
    @Schema(description = "게시물 제목", example = "새 게시물", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String title;

    /** 게시물 본문 미리보기 (최대 100자) */
    @Schema(description = "게시물 본문 미리보기 (최대 100자)", example = "Empty", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String contentPreview;

    /** 생성일시 */
    @Schema(description = "생성일시", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant createdAt;

    /** 최종 수정일시 */
    @Schema(description = "최종 수정일시", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant updatedAt;

    public static DraftListItemResponse from(Post post) {
        String contentPreview;
        if (post.getContent().length() > 100) {
            contentPreview = post.getContent().substring(0, 100) + "...";
        } else {
            contentPreview = post.getContent();
        }

        return DraftListItemResponse.builder()
                .id(Objects.requireNonNull(post.getId()))
                .title(post.getTitle())
                .contentPreview(contentPreview)
                .createdAt(post.getCreatedAt())
                .updatedAt(post.getUpdatedAt())
                .build();
    }
}

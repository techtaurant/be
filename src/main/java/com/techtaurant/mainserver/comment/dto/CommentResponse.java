package com.techtaurant.mainserver.comment.dto;

import com.techtaurant.mainserver.comment.entity.Comment;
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
 * 댓글 응답 DTO
 */
@Schema(description = "댓글 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CommentResponse {
    @Schema(description = "댓글 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    @Schema(description = "댓글 내용", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String content;

    @Schema(description = "게시물 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID postId;

    @Schema(description = "작성자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID authorId;

    @Schema(description = "작성자 이름", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String authorName;

    @Schema(description = "부모 댓글 ID", nullable = true)
    UUID parentId;

    @Schema(description = "댓글 깊이 (0: 댓글, 1: 대댓글)", requiredMode = Schema.RequiredMode.REQUIRED)
    int depth;

    @Schema(description = "삭제 여부", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean isDeleted;

    @Schema(description = "생성 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant createdAt;

    @Schema(description = "수정 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant updatedAt;

    public static CommentResponse from(Comment comment) {
        Comment parent = comment.getParent();
        return CommentResponse.builder()
                .id(Objects.requireNonNull(comment.getId()))
                .content(comment.getContent())
                .postId(Objects.requireNonNull(comment.getPost().getId()))
                .authorId(Objects.requireNonNull(comment.getAuthor().getId()))
                .authorName(comment.getAuthor().getName())
                .parentId(parent == null ? null : parent.getId())
                .depth(comment.getDepth())
                .isDeleted(comment.getDeletedAt() != null)
                .createdAt(comment.getCreatedAt())
                .updatedAt(comment.getUpdatedAt())
                .build();
    }
}

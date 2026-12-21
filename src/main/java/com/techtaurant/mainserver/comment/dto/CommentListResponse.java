package com.techtaurant.mainserver.comment.dto;

import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.common.enums.LikeStatus;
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
 * 댓글 목록 응답 DTO
 */
@Schema(description = "댓글 목록 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CommentListResponse {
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

    @Schema(description = "작성자 프로필 이미지 URL", nullable = true)
    String authorProfileImageUrl;

    @Schema(description = "부모 댓글 ID", nullable = true)
    UUID parentId;

    @Schema(description = "댓글 깊이 (0: 댓글, 1: 대댓글)", requiredMode = Schema.RequiredMode.REQUIRED)
    int depth;

    @Schema(description = "좋아요 수", requiredMode = Schema.RequiredMode.REQUIRED)
    long likeCount;

    @Schema(description = "대댓글 수", requiredMode = Schema.RequiredMode.REQUIRED)
    long replyCount;

    @Schema(description = "현재 사용자의 좋아요 상태", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    LikeStatus likeStatus;

    @Schema(description = "삭제 여부", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean isDeleted;

    @Schema(description = "현재 사용자가 차단한 작성자의 댓글인지 여부", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean isBanned;

    @Schema(description = "생성 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant createdAt;

    @Schema(description = "수정 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant updatedAt;

    public static CommentListResponse from(Comment comment, LikeStatus likeStatus, String authorProfileImageUrl) {
        Comment parent = comment.getParent();
        return CommentListResponse.builder()
                .id(Objects.requireNonNull(comment.getId()))
                .content(comment.getContent())
                .postId(Objects.requireNonNull(comment.getPost().getId()))
                .authorId(Objects.requireNonNull(comment.getAuthor().getId()))
                .authorName(comment.getAuthor().getName())
                .authorProfileImageUrl(authorProfileImageUrl)
                .parentId(parent == null ? null : parent.getId())
                .depth(comment.getDepth())
                .likeCount(comment.getLikeCount())
                .replyCount(comment.getReplyCount())
                .likeStatus(likeStatus)
                .isDeleted(comment.getDeletedAt() != null)
                .isBanned(false)
                .createdAt(comment.getCreatedAt())
                .updatedAt(comment.getUpdatedAt())
                .build();
    }

    public static CommentListResponse fromMasked(
            Comment comment,
            LikeStatus likeStatus,
            UUID maskedAuthorId,
            String maskedAuthorName,
            String maskedContent) {
        Comment parent = comment.getParent();
        return CommentListResponse.builder()
                .id(Objects.requireNonNull(comment.getId()))
                .content(maskedContent)
                .postId(Objects.requireNonNull(comment.getPost().getId()))
                .authorId(maskedAuthorId)
                .authorName(maskedAuthorName)
                .authorProfileImageUrl(null)
                .parentId(parent == null ? null : parent.getId())
                .depth(comment.getDepth())
                .likeCount(comment.getLikeCount())
                .replyCount(comment.getReplyCount())
                .likeStatus(likeStatus)
                .isDeleted(comment.getDeletedAt() != null)
                .isBanned(true)
                .createdAt(comment.getCreatedAt())
                .updatedAt(comment.getUpdatedAt())
                .build();
    }
}

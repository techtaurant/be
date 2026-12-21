package com.techtaurant.mainserver.post.dto;

import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 게시물 상세 조회 응답 DTO
 */
@Schema(description = "게시물 상세 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PostDetailResponse {
    /** 게시물 ID */
    @Schema(description = "게시물 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    /** 게시물 제목 */
    @Schema(description = "게시물 제목", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String title;

    /** 게시물 본문 */
    @Schema(description = "게시물 본문", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String content;

    /** 작성자 정보 */
    @Schema(description = "작성자 정보", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    AuthorResponse author;

    /** 카테고리 정보 */
    @Schema(description = "카테고리 정보")
    CategoryResponse category;

    /** 태그 목록 */
    @Schema(description = "태그 목록", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    List<PostListTagResponse> tags;

    /** 조회수 */
    @Schema(description = "조회수", requiredMode = Schema.RequiredMode.REQUIRED)
    long viewCount;

    /** 좋아요수 */
    @Schema(description = "좋아요수", requiredMode = Schema.RequiredMode.REQUIRED)
    long likeCount;

    /** 댓글수 */
    @Schema(description = "댓글수", requiredMode = Schema.RequiredMode.REQUIRED)
    long commentCount;

    /** 현재 사용자의 좋아요 상태 */
    @Schema(description = "현재 사용자의 좋아요 상태", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    LikeStatus likeStatus;

    /** 게시물 상태 (DRAFT: 임시저장, PUBLISHED: 발행, PRIVATE: 비공개) */
    @Schema(
            description = "게시물 상태 (DRAFT: 임시저장, PUBLISHED: 발행, PRIVATE: 비공개)",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    PostStatusEnum status;

    /** 현재 사용자가 읽음 표시한 게시물인지 여부 (비회원은 항상 false) */
    @Schema(description = "현재 사용자가 읽음 표시한 게시물인지 여부", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean isRead;

    /** 대표 썸네일로 지정된 첨부 ID */
    @Schema(
            description = "대표 썸네일로 지정된 첨부 ID (지정하지 않았으면 null). "
                    + "확정된 첨부는 attachmentPresignedUrls에서 URL을 찾을 수 있고, "
                    + "임시저장 게시물의 미확정 첨부는 본문 이미지와 동일하게 TMP 미리보기 URL 발급 API를 사용한다",
            example = "550e8400-e29b-41d4-a716-446655440000")
    UUID thumbnailAttachmentId;

    /** attachmentId와 presigned URL 매핑 목록 */
    @Schema(description = "attachmentId와 presigned URL 매핑 목록", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    List<PostDetailAttachmentPresignedUrlResponse> attachmentPresignedUrls;

    /** 작성일 */
    @Schema(description = "작성일", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant createdAt;

    /** 수정일 */
    @Schema(description = "수정일", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant updatedAt;

    /**
     * Post 엔티티를 PostDetailResponse로 변환합니다.
     *
     * @param post 게시물 엔티티
     * @param likeStatus 현재 사용자의 좋아요 상태
     * @param isRead 현재 사용자가 읽음 표시한 게시물인지 여부
     * @param attachmentPresignedUrls attachmentId와 presigned URL 매핑 목록
     * @return 게시물 상세 응답 DTO
     */
    public static PostDetailResponse from(
            Post post,
            LikeStatus likeStatus,
            boolean isRead,
            String authorProfileImageUrl,
            String content,
            List<PostDetailAttachmentPresignedUrlResponse> attachmentPresignedUrls) {
        Category category = post.getCategory();
        return PostDetailResponse.builder()
                .id(Objects.requireNonNull(post.getId()))
                .title(post.getTitle())
                .content(content)
                .author(AuthorResponse.from(post.getAuthor(), authorProfileImageUrl))
                .category(category == null ? null : CategoryResponse.from(category))
                .tags(post.getTags().stream().map(PostListTagResponse::from).toList())
                .viewCount(post.getViewCount())
                .likeCount(post.getLikeCount())
                .commentCount(post.getCommentCount())
                .likeStatus(likeStatus)
                .status(post.getStatus())
                .isRead(isRead)
                .thumbnailAttachmentId(post.getThumbnailImage())
                .attachmentPresignedUrls(attachmentPresignedUrls)
                .createdAt(post.getCreatedAt())
                .updatedAt(post.getUpdatedAt())
                .build();
    }

    public static PostDetailResponse from(
            Post post,
            LikeStatus likeStatus,
            boolean isRead,
            String authorProfileImageUrl,
            List<PostDetailAttachmentPresignedUrlResponse> attachmentPresignedUrls) {
        return from(post, likeStatus, isRead, authorProfileImageUrl, post.getContent(), attachmentPresignedUrls);
    }
}

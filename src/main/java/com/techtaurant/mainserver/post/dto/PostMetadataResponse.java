package com.techtaurant.mainserver.post.dto;

import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "게시물 공개 동적 메타데이터 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PostMetadataResponse {
    @Schema(description = "게시물 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID postId;

    @Schema(description = "조회수", requiredMode = Schema.RequiredMode.REQUIRED)
    long viewCount;

    @Schema(description = "좋아요수", requiredMode = Schema.RequiredMode.REQUIRED)
    long likeCount;

    @Schema(description = "댓글수", requiredMode = Schema.RequiredMode.REQUIRED)
    long commentCount;

    @Schema(description = "게시물 상태", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    PostStatusEnum status;

    @Schema(description = "게시물 썸네일 이미지 URL", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String thumbnailUrl;

    @Schema(description = "게시물 본문 첨부파일 presigned URL 목록", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    List<PostDetailAttachmentPresignedUrlResponse> attachmentPresignedUrls;
}

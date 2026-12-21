package com.techtaurant.mainserver.post.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "게시물 본문 attachment presigned URL 매핑")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PostDetailAttachmentPresignedUrlResponse {
    @Schema(
            description = "첨부파일 ID",
            example = "550e8400-e29b-41d4-a716-446655440000",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID attachmentId;

    @Schema(
            description = "첨부파일 다운로드용 presigned URL",
            example = "https://techtaurant-media.s3.ap-northeast-2.amazonaws.com/post/...",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String presignedUrl;

    public static PostDetailAttachmentPresignedUrlResponse from(UUID attachmentId, String presignedUrl) {
        return PostDetailAttachmentPresignedUrlResponse.builder()
                .attachmentId(attachmentId)
                .presignedUrl(presignedUrl)
                .build();
    }
}

package com.techtaurant.mainserver.attachment.dto;

import com.techtaurant.mainserver.attachment.entity.Attachment;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "임시 첨부파일 미리보기 URL 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class AttachmentPreviewUrlResponse {
    @Schema(
            description = "첨부파일 ID",
            example = "550e8400-e29b-41d4-a716-446655440000",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID attachmentId;

    @Schema(
            description = "S3 오브젝트 키",
            example = "tmp/550e8400-e29b-41d4-a716-446655440000/photo.jpg",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String objectKey;

    @Schema(
            description = "S3 GET Presigned URL",
            example = "https://techtaurant-media.s3.ap-northeast-2.amazonaws.com/tmp/...",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String presignedUrl;

    public static AttachmentPreviewUrlResponse from(Attachment attachment, String presignedUrl) {
        return AttachmentPreviewUrlResponse.builder()
                .attachmentId(Objects.requireNonNull(attachment.getId()))
                .objectKey(attachment.getObjectKey())
                .presignedUrl(presignedUrl)
                .build();
    }
}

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

@Schema(description = "Presigned URL 발급 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PresignedUrlResponse {
    @Schema(
            description = "S3 PUT Presigned URL",
            example = "https://techtaurant-media.s3.ap-northeast-2.amazonaws.com/tmp/...",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String presignedUrl;

    @Schema(
            description = "업로드 대상 S3 오브젝트 키 (확정 시 경로가 바뀌므로 content에 삽입하지 않는다)",
            example = "tmp/550e8400-e29b-41d4-a716-446655440000/photo.jpg",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String objectKey;

    @Schema(
            description = "생성된 Attachment ID (content에 삽입할 값)",
            example = "550e8400-e29b-41d4-a716-446655440000",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID attachmentId;

    public static PresignedUrlResponse from(Attachment attachment, String presignedUrl) {
        return PresignedUrlResponse.builder()
                .presignedUrl(presignedUrl)
                .objectKey(attachment.getObjectKey())
                .attachmentId(Objects.requireNonNull(attachment.getId()))
                .build();
    }
}

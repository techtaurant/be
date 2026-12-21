package com.techtaurant.mainserver.attachment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "임시 첨부파일 미리보기 URL 일괄 발급 요청")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class AttachmentPreviewUrlsRequest {
    @NotEmpty
    @Schema(
            description = "미리보기할 TMP Attachment ID 목록",
            example = "[\"550e8400-e29b-41d4-a716-446655440000\", \"660e8400-e29b-41d4-a716-446655440000\"]",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    List<UUID> attachmentIds;
}

package com.techtaurant.mainserver.user.dto;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "회사 등록 요청")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CreateCompanyRequest {
    @NotBlank(message = "회사 이름은 필수입니다")
    @Size(max = 255, message = "회사 이름은 최대 255자까지 가능합니다")
    @Schema(description = "회사명", example = "토스", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String name;

    @NotBlank(message = "회사 이메일은 필수입니다")
    @Email(message = "올바른 이메일 형식이어야 합니다")
    @Schema(description = "회사 대표 이메일", example = "contact@toss.im", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String email;

    @Schema(description = "회사 프로필 이미지 URL", example = "https://static.toss.im/logo.png", nullable = true)
    String profileImageUrl;

    @Schema(
            description = "서비스에 등록한 회사 프로필 이미지 attachment ID. null이면 외부 URL 또는 빈 값이 사용됩니다.",
            example = "01234567-89ab-cdef-0123-456789abcdef",
            nullable = true)
    String serviceProfileImageAttachmentId;

    public UUID parseServiceProfileImageAttachmentId() {
        if (serviceProfileImageAttachmentId == null) {
            return null;
        }
        try {
            return UUID.fromString(serviceProfileImageAttachmentId);
        } catch (Throwable throwable) {
            throw new ApiException(DefaultStatus.BAD_REQUEST, "serviceProfileImageAttachmentId는 UUID 형식이어야 합니다");
        }
    }
}

package com.techtaurant.mainserver.link.dto;

import com.techtaurant.mainserver.link.application.LinkSnapshot;
import com.techtaurant.mainserver.link.entity.Link;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "실패 잡 링크 직접 등록 요청. URL은 실패 잡에 기록된 아티클 URL을 사용합니다")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class RegisterFailedJobLinkRequest {
    @NotBlank(message = "title은 필수입니다")
    @Size(max = Link.TITLE_MAX_LENGTH, message = "title은 최대 " + Link.TITLE_MAX_LENGTH + "자까지 가능합니다")
    @Schema(description = "링크 제목", example = "수동으로 등록한 아티클", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String title;

    @Schema(description = "링크 요약", example = "크롤러가 수집하지 못해 관리자가 직접 입력한 요약", requiredMode = Schema.RequiredMode.REQUIRED)
    @Builder.Default
    @NonNull
    String summary = "";

    @Schema(description = "링크 발행 시각", example = "2026-09-16T00:00:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant createdAt;

    public LinkSnapshot toLinkSnapshot(String articleUrl) {
        return LinkSnapshot.builder()
                .title(title)
                .url(articleUrl)
                .summary(summary)
                .createdAt(createdAt)
                .build();
    }
}

package com.techtaurant.mainserver.user.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.techtaurant.mainserver.common.exception.ApiException;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class UpdateUserRequestTest {
    @Test
    @DisplayName("서비스 프로필 이미지 attachment ID가 null이면 변경 대상으로 보지 않는다")
    void hasServiceProfileImageAttachmentId_null_returnsFalse() {
        // given
        UpdateUserRequest request = UpdateUserRequest.builder()
                .serviceProfileImageAttachmentId(null)
                .build();

        // when
        boolean hasAttachmentId = request.hasServiceProfileImageAttachmentId();
        UUID parsedAttachmentId = request.parseServiceProfileImageAttachmentId();

        // then
        assertThat(hasAttachmentId).isFalse();
        assertThat(parsedAttachmentId).isNull();
    }

    @Test
    @DisplayName("서비스 프로필 이미지 attachment ID가 UUID 문자열이면 파싱한다")
    void parseServiceProfileImageAttachmentId_validUuid_returnsUuid() {
        // given
        UUID attachmentId = UUID.randomUUID();
        UpdateUserRequest request = UpdateUserRequest.builder()
                .serviceProfileImageAttachmentId(attachmentId.toString())
                .build();

        // when
        UUID parsedAttachmentId = request.parseServiceProfileImageAttachmentId();

        // then
        assertThat(parsedAttachmentId).isEqualTo(attachmentId);
    }

    @Test
    @DisplayName("서비스 프로필 이미지 attachment ID가 UUID 형식이 아니면 예외를 던진다")
    void parseServiceProfileImageAttachmentId_invalidUuid_throwsBadRequest() {
        // given
        UpdateUserRequest request = UpdateUserRequest.builder()
                .serviceProfileImageAttachmentId("invalid-uuid")
                .build();

        // when then
        assertThatThrownBy(() -> request.parseServiceProfileImageAttachmentId())
                .isInstanceOf(ApiException.class)
                .hasMessage("serviceProfileImageAttachmentId는 UUID 형식이어야 합니다");
    }
}

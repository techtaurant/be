package com.techtaurant.mainserver.user.dto

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.status.DefaultStatus
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "사용자 정보 수정 요청")
data class UpdateUserRequest(
    @field:Schema(
        description = "수정할 이름. 앞뒤 공백을 뺀 1~30자. 생략하거나 지금 이름을 그대로 보내면 변경하지 않습니다",
        example = "테크식당",
    )
    val name: String? = null,
    @field:Schema(
        description = "수정할 소개. 앞뒤 공백을 뺀 160자까지. 비어 있거나 공백뿐이면 소개를 지우고, 생략하면 변경하지 않습니다",
        example = "DB와 로그를 봅니다",
        nullable = true,
    )
    val bio: String? = null,
    @field:Schema(
        description =
            "수정할 아이디. 앞뒤 공백을 빼고 소문자로 바꿔 저장합니다. 영문 소문자, 숫자, 점(.), 밑줄(_), 붙임표(-)로 3~30자이고, " +
                "소문자나 숫자로 시작하고 점으로 끝나지 않습니다. 생략하거나 지금 아이디를 그대로 보내면 변경하지 않습니다",
        example = "hana.dev",
        nullable = true,
    )
    val handle: String? = null,
    @field:Schema(
        description = "서비스에 등록한 프로필 이미지 attachment ID. null이거나 생략하면 변경하지 않습니다.",
        example = "01234567-89ab-cdef-0123-456789abcdef",
        nullable = true,
    )
    val serviceProfileImageAttachmentId: String? = null,
) {
    fun hasServiceProfileImageAttachmentId(): Boolean {
        return serviceProfileImageAttachmentId != null
    }

    fun parseServiceProfileImageAttachmentId(): UUID? {
        return serviceProfileImageAttachmentId?.let { rawValue ->
            runCatching { UUID.fromString(rawValue) }
                .getOrElse {
                    throw ApiException(DefaultStatus.BAD_REQUEST, "serviceProfileImageAttachmentId는 UUID 형식이어야 합니다")
                }
        }
    }
}

package com.techtaurant.mainserver.organization.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size
import java.util.UUID
import org.hibernate.validator.constraints.UUID as UuidFormat

@Schema(description = "조직 정보 수정 요청")
data class UpdateOrganizationRequest(
    @field:OrganizationNameLength
    @field:Schema(
        description = "수정할 조직 이름. 앞뒤 공백은 제거하며 공백을 뺀 2~30자. 생략하면 변경하지 않습니다",
        example = "테크식당",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val name: String? = null,
    @field:Size(max = 100, message = "조직 소개는 최대 100자까지 가능합니다")
    @field:Schema(
        description = "수정할 조직 소개. 비어 있거나 공백뿐이면 소개를 지우고, 생략하면 변경하지 않습니다",
        example = "맛있는 기술 이야기를 나눕니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val description: String? = null,
    @field:UuidFormat(
        allowEmpty = true,
        letterCase = UuidFormat.LetterCase.INSENSITIVE,
        version = [1, 2, 3, 4, 5, 6, 7, 8],
        message = "logoAttachmentId는 UUID 형식이거나 빈 문자열이어야 합니다",
    )
    @field:Schema(
        description =
            "조직 로고 attachment ID. UUID면 로고를 교체하고, 빈 문자열이면 로고를 지웁니다. 생략하거나 null이면 변경하지 않습니다. " +
                "없는 첨부는 404, 다른 대상용이거나 다른 조직이 쓰거나 업로드가 끝나지 않은 첨부는 400입니다",
        example = "01234567-89ab-cdef-0123-456789abcdef",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val logoAttachmentId: String? = null,
    @field:Schema(
        description = "비멤버의 가입 요청을 받을지 여부. 생략하면 변경하지 않습니다",
        example = "false",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val isAcceptingJoinRequests: Boolean? = null,
) {
    fun shouldChangeLogo(): Boolean = logoAttachmentId != null

    fun parseLogoAttachmentId(): UUID? {
        // 빈 문자열은 로고를 지우라는 뜻이라 null로 돌려준다.
        if (logoAttachmentId.isNullOrEmpty()) {
            return null
        }

        return UUID.fromString(logoAttachmentId)
    }
}

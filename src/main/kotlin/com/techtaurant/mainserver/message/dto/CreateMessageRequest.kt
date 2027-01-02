package com.techtaurant.mainserver.message.dto

import com.fasterxml.jackson.annotation.JsonIgnore
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Size
import java.util.UUID

private const val MAX_ROOM_COUNT = 10
private const val MAX_CONTENT_LENGTH = 2_000
private const val MAX_CONTINUED_CONTENT_COUNT = 10

@Schema(description = "메시지 작성 요청")
data class CreateMessageRequest(
    @field:Size(min = 1, max = MAX_ROOM_COUNT, message = "방은 1개부터 10개까지 고를 수 있습니다")
    @field:ArraySchema(
        minItems = 1,
        maxItems = MAX_ROOM_COUNT,
        schema = Schema(description = "방(태그) ID", example = "01234567-89ab-cdef-0123-456789abcdef"),
        arraySchema =
            Schema(
                description = "메시지를 올릴 방 ID 목록. 순서를 지키며 같은 방을 두 번 적으면 하나로 봅니다",
                requiredMode = Schema.RequiredMode.REQUIRED,
            ),
    )
    val roomIds: List<UUID>,
    @field:Size(max = MAX_CONTENT_LENGTH, message = "본문은 최대 2,000자까지 가능합니다")
    @field:Schema(
        description = "일반 글자 본문. 앞뒤 공백은 제거하며, 비어 있으면 이어 쓴 문단 가운데 비어 있지 않은 첫 문단이 본문이 됩니다",
        example = "체크포인트 간격을 늘렸더니 쓰기가 고르게 퍼졌어요",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val content: String,
    @field:Size(max = MAX_CONTINUED_CONTENT_COUNT, message = "이어 쓴 문단은 최대 10개까지 가능합니다")
    @field:ArraySchema(
        maxItems = MAX_CONTINUED_CONTENT_COUNT,
        schema = Schema(description = "이어 쓴 문단", example = "두 번째 문단", maxLength = MAX_CONTENT_LENGTH),
        arraySchema =
            Schema(
                description = "이어 쓴 문단 목록. 앞뒤 공백은 제거하고 빈 문단은 저장하지 않습니다",
                requiredMode = Schema.RequiredMode.NOT_REQUIRED,
            ),
    )
    val continuedContents: List<String> = emptyList(),
    @field:Schema(description = "등록된 링크 ID. 링크를 붙이면 본문은 비워도 되며 문단을 이어 쓸 수 없습니다", nullable = true)
    val linkId: UUID? = null,
) {
    // 목록의 원소에 단 @Size는 지금 컴파일 옵션에서 검사되지 않아 문단의 길이를 직접 확인한다.
    @get:JsonIgnore
    @get:AssertTrue(message = "이어 쓴 문단은 문단마다 최대 2,000자까지 가능합니다")
    @get:Schema(hidden = true)
    val isContinuedContentLengthValid: Boolean
        get() = continuedContents.all { it.length <= MAX_CONTENT_LENGTH }
}

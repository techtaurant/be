package com.techtaurant.mainserver.link.dto

import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size
import java.util.UUID

private const val MAX_ROOM_COUNT = 10
private const val MAX_CONTENT_LENGTH = 2_000

@Schema(description = "링크 등록 요청")
data class CreateLinkRequest(
    @field:Schema(description = "등록할 글 주소", example = "https://www.postgresql.org/docs/18/release-18.html")
    val url: String,
    @field:Size(min = 1, max = MAX_ROOM_COUNT, message = "방은 1개부터 10개까지 고를 수 있습니다")
    @field:ArraySchema(
        minItems = 1,
        maxItems = MAX_ROOM_COUNT,
        schema = Schema(description = "방 ID", example = "01234567-89ab-cdef-0123-456789abcdef"),
        arraySchema = Schema(description = "메시지를 올릴 방 목록. 같은 방은 처음 한 번만 사용합니다"),
    )
    @param:JsonSetter(contentNulls = Nulls.FAIL)
    val roomIds: List<UUID>,
    @field:Size(max = MAX_CONTENT_LENGTH, message = "한마디는 최대 2,000자까지 가능합니다")
    @field:Schema(
        description = "새 링크에 덧붙일 한마디. 생략하거나 비워도 되며 앞뒤 공백은 떼고 저장합니다",
        example = "이번 버전에서 달라진 점을 정리한 글입니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val content: String = "",
)

package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.room.dto.RoomResponse
import com.techtaurant.mainserver.room.enums.RoomStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "방", description = "방 API")
interface RoomReadControllerDocs {
    @Operation(
        summary = "방 목록 조회",
        description =
            "참여자, 발행한 글, 링크, 볼 수 있는 메시지 가운데 하나라도 있는 방을 조회합니다. " +
                "지금 방 화면을 연 사람이 많은 순이고, 같으면 참여자가 많은 순, 그것도 같으면 방 ID 순입니다. " +
                "읽을 수 없는 커서를 보내면 빈 페이지를 돌려줍니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "방 목록 조회 성공")
    @ApiErrorResponses(includeValidationError = true)
    fun getRooms(
        @Parameter(description = "방 이름에서 찾을 검색어 (부분 일치, 대소문자와 앞의 #을 가리지 않음)") keyword: String?,
        @Parameter(description = "이전 응답의 nextCursor (첫 페이지는 생략)") cursor: String?,
        @Parameter(description = "페이지 크기 (1-100, 기본값 20)") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<RoomResponse>>

    @Operation(summary = "방 상세 조회", description = "방의 이름, 소개, 참여자 수, 지금 그 방 화면을 연 사람 수를 조회합니다. 목록에 나오지 않는 방도 조회할 수 있습니다.")
    @SwaggerApiResponse(responseCode = "200", description = "방 상세 조회 성공")
    @ApiErrorResponses(rooms = [RoomStatus.ROOM_NOT_FOUND], includeValidationError = true)
    fun getRoom(
        @Parameter(description = "방 ID") roomId: UUID,
    ): ApiResponse<RoomResponse>
}

package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.room.dto.RoomTimelineResponse
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.security.jwt.JwtStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "방", description = "방 API")
interface RoomTimelineControllerDocs {
    @Operation(
        summary = "방 대화 조회",
        description =
            "커서를 생략하면 최근 대화를, previousCursor를 보내면 이전 대화를, nextCursor를 보내면 그 뒤의 대화를 조회합니다. " +
                "참여하지 않은 방과 비로그인 사용자도 조회할 수 있고, 로그인 사용자가 차단한 사람의 대화는 빠집니다. " +
                "읽을 수 없는 커서를 보내면 빈 페이지를 돌려줍니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "방 대화 조회 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        rooms = [RoomStatus.ROOM_NOT_FOUND],
        includeValidationError = true,
    )
    fun getRoomMessages(
        @Parameter(description = "방 ID") roomId: UUID,
        @Parameter(
            description =
                "볼 메시지 종류. 쉼표로 여러 개를 보내고, 생략하면 전체입니다. 답글은 맨 위에 오지 않아 REPLY만 보내면 비어 있습니다. " +
                    "종류를 고르면 답글 알림 칸은 나오지 않습니다",
        )
        kinds: List<MessageKind>?,
        @Parameter(description = "앞 응답의 previousCursor나 nextCursor. 생략하면 가장 최근 대화입니다") cursor: String?,
        @Parameter(
            description =
                "가운데에 두고 열 메시지나 답글의 ID. 답글이면 맨 위 메시지를 가운데에 둡니다. cursor와 함께 보내면 무시합니다. " +
                    "이 방에서 볼 수 없거나 kinds에 맞지 않으면 최근 대화를 돌려줍니다",
        )
        aroundMessageId: UUID?,
        @Parameter(description = "한 번에 읽을 대화의 수 (1-100, 기본값 20)") @Min(1) @Max(100) size: Int,
        @Parameter(hidden = true) viewerId: UUID?,
    ): ApiResponse<RoomTimelineResponse>
}

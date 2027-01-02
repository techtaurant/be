package com.techtaurant.mainserver.realtime.infrastructure.`in`

import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.notification.dto.NotificationUnreadCountResponse
import com.techtaurant.mainserver.realtime.dto.EmptyEventResponse
import com.techtaurant.mainserver.realtime.dto.MessageCreatedPayload
import com.techtaurant.mainserver.realtime.dto.RoomOnlineCountPayload
import com.techtaurant.mainserver.realtime.dto.RoomUnreadCountPayload
import com.techtaurant.mainserver.realtime.enums.RealtimeStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.util.UUID

@Tag(name = "실시간", description = "실시간 연결 API")
interface EventStreamControllerDocs {
    @Operation(
        summary = "실시간 연결 열기",
        description =
            "로그인한 사용자에게 이벤트를 이어 보내는 SSE 연결을 엽니다. 연결을 등록하면 connected 이벤트를 먼저 보내고, 20초마다 heartbeat를 보냅니다. " +
                "안 읽은 알림 수가 바뀌면 notification-unread-count-changed로 지금 수를 보냅니다. " +
                "지금 보는 방, 글, 링크의 대화에 새 메시지나 답글이 생기면 message-created로 ID를 보냅니다. " +
                "참여한 방에 새 메시지가 올라오거나 내가 그 방을 읽으면 room-unread-count-changed로 방의 지금 안 읽은 수를 보냅니다. " +
                "방 화면을 열면 room-online-count-changed로 그 방 화면을 연 로그인 사용자 수를 바로 보내고, 수가 바뀌면 심장 박동 때 다시 보냅니다. " +
                "화면이 바뀌면 같은 connectionId와 새 화면의 ID로 다시 엽니다. " +
                "서버는 30분 안팎이 지나면 연결을 정상 종료하고, 브라우저는 retry로 받은 간격 뒤에 다시 연결합니다.",
    )
    @ApiResponse(
        responseCode = "200",
        description = "연결 성공. 연결이 닫힐 때까지 이벤트를 보냅니다",
        content = [
            Content(
                mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
                schema =
                    Schema(
                        oneOf = [
                            EmptyEventResponse::class,
                            NotificationUnreadCountResponse::class,
                            MessageCreatedPayload::class,
                            RoomUnreadCountPayload::class,
                            RoomOnlineCountPayload::class,
                        ],
                    ),
            ),
        ],
    )
    @ApiErrorResponses(
        defaults = [DefaultStatus.BAD_REQUEST],
        realtimes = [RealtimeStatus.CONNECTION_LIMIT_EXCEEDED],
        includeAuthenticationErrors = true,
    )
    fun openEventStream(
        userId: UUID,
        @Parameter(description = "페이지를 열 때 만든 UUID. 같은 값으로 다시 열면 이전 연결이 닫힙니다") connectionId: UUID,
        @Parameter(description = "지금 보는 방의 ID. 방 화면에서만 보냅니다") roomId: UUID?,
        @Parameter(description = "지금 보는 글의 ID. 글 화면에서만 보냅니다") postId: UUID?,
        @Parameter(description = "지금 보는 링크의 ID. 링크 화면에서만 보냅니다") linkId: UUID?,
        @Parameter(hidden = true) request: HttpServletRequest,
    ): SseEmitter
}

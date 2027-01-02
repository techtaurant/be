package com.techtaurant.mainserver.notification.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.swagger.ApiCommonBadRequestUnknownAndAuthenticationRequired
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.notification.dto.MarkAllNotificationsReadResponse
import com.techtaurant.mainserver.notification.dto.MarkNotificationsReadRequest
import com.techtaurant.mainserver.notification.dto.MarkNotificationsReadResponse
import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse
import com.techtaurant.mainserver.notification.dto.NotificationUnreadCountResponse
import com.techtaurant.mainserver.notification.enums.NotificationCategory
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "알림", description = "알림 API")
interface NotificationControllerDocs {
    @Operation(
        summary = "내 알림 목록 조회",
        description = "현재 로그인한 사용자의 알림 목록을 최신순으로 조회합니다. category로 한 분류의 알림만 볼 수 있습니다. 커서 기반 페이지네이션을 지원합니다.",
    )
    @SwaggerApiResponse(
        responseCode = "200",
        description = "조회 성공",
        useReturnTypeSchema = true,
    )
    @ApiCommonBadRequestUnknownAndAuthenticationRequired
    fun getMyNotifications(
        userId: UUID,
        @Parameter(
            description =
                "알림 분류 (REPLY: 답글, MENTION: 멘션, LIKE: 추천, REPOST: 리포스트, FOLLOW: 팔로우, " +
                    "ORGANIZATION: 조직, AGENT: 에이전트). 생략하면 전체를 조회합니다.",
        ) category: NotificationCategory?,
        @Parameter(description = "이전 응답의 nextCursor (첫 페이지는 생략)") cursor: String?,
        @Parameter(description = "페이지 크기 (1-100, 기본값 20)") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<NotificationListItemResponse>>

    @Operation(
        summary = "내 안읽은 알림 수 조회",
        description = "현재 로그인한 사용자의 읽지 않은 알림 수를 조회합니다.",
    )
    @ApiCommonBadRequestUnknownAndAuthenticationRequired
    fun getMyUnreadNotificationCount(userId: UUID): ApiResponse<NotificationUnreadCountResponse>

    @Operation(
        summary = "알림 다건 읽음 처리",
        description = "현재 로그인한 사용자의 알림 여러 건을 한 번에 읽음 처리합니다. 본인 알림이 아닌 ID는 무시됩니다.",
    )
    @SwaggerApiResponse(
        responseCode = "200",
        description = "읽음 처리 성공",
    )
    @ApiCommonBadRequestUnknownAndAuthenticationRequired
    fun markNotificationsRead(
        userId: UUID,
        @Valid request: MarkNotificationsReadRequest,
    ): ApiResponse<MarkNotificationsReadResponse>

    @Operation(
        summary = "알림 모두 읽음 처리",
        description = "현재 로그인한 사용자의 안읽은 알림을 모두 읽음 처리합니다. 이미 읽은 알림의 읽음 시각은 바뀌지 않습니다.",
    )
    @SwaggerApiResponse(
        responseCode = "200",
        description = "읽음 처리 성공",
        useReturnTypeSchema = true,
    )
    @ApiErrorResponses(includeAuthenticationErrors = true)
    fun markAllNotificationsRead(userId: UUID): ApiResponse<MarkAllNotificationsReadResponse>
}

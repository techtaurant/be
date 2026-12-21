package com.techtaurant.mainserver.notification.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.common.swagger.ApiCommonBadRequestUnknownAndAuthenticationRequired;
import com.techtaurant.mainserver.notification.dto.MarkNotificationsReadRequest;
import com.techtaurant.mainserver.notification.dto.MarkNotificationsReadResponse;
import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse;
import com.techtaurant.mainserver.notification.dto.NotificationUnreadCountResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;

@Tag(name = "알림", description = "알림 API")
public interface NotificationControllerDocs {
    @Operation(summary = "내 알림 목록 조회", description = "현재 로그인한 사용자의 알림 목록을 최신순으로 조회합니다. 커서 기반 페이지네이션을 지원합니다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "조회 성공",
            useReturnTypeSchema = true)
    @ApiCommonBadRequestUnknownAndAuthenticationRequired
    ApiResponse<CursorPageResponse<NotificationListItemResponse>> getMyNotifications(
            UUID userId,
            @Parameter(description = "이전 응답의 nextCursor (첫 페이지는 생략)") String cursor,
            @Parameter(description = "페이지 크기 (1-100, 기본값 20)") @Min(1) @Max(100) int size);

    @Operation(summary = "내 안읽은 알림 수 조회", description = "현재 로그인한 사용자의 읽지 않은 알림 수를 조회합니다.")
    @ApiCommonBadRequestUnknownAndAuthenticationRequired
    ApiResponse<NotificationUnreadCountResponse> getMyUnreadNotificationCount(UUID userId);

    @Operation(summary = "알림 다건 읽음 처리", description = "현재 로그인한 사용자의 알림 여러 건을 한 번에 읽음 처리합니다. 본인 알림이 아닌 ID는 무시됩니다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "읽음 처리 성공")
    @ApiCommonBadRequestUnknownAndAuthenticationRequired
    ApiResponse<MarkNotificationsReadResponse> markNotificationsRead(
            UUID userId, @Valid MarkNotificationsReadRequest request);
}

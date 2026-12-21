package com.techtaurant.mainserver.notification.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.notification.application.NotificationReadService;
import com.techtaurant.mainserver.notification.dto.MarkNotificationsReadRequest;
import com.techtaurant.mainserver.notification.dto.MarkNotificationsReadResponse;
import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse;
import com.techtaurant.mainserver.notification.dto.NotificationUnreadCountResponse;
import com.techtaurant.mainserver.security.SecurityConstants;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(SecurityConstants.API_PREFIX + "/notifications")
@Validated
@RequiredArgsConstructor
public class NotificationController implements NotificationControllerDocs {
    private final NotificationReadService notificationReadService;

    @GetMapping
    @Override
    public ApiResponse<CursorPageResponse<NotificationListItemResponse>> getMyNotifications(
            @AuthenticationPrincipal UUID userId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(notificationReadService.getMyNotifications(userId, cursor, size));
    }

    @GetMapping("/unread-count")
    @Override
    public ApiResponse<NotificationUnreadCountResponse> getMyUnreadNotificationCount(
            @AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(notificationReadService.getMyUnreadNotificationCount(userId));
    }

    @PatchMapping("/read")
    @Override
    public ApiResponse<MarkNotificationsReadResponse> markNotificationsRead(
            @AuthenticationPrincipal UUID userId, @Valid @RequestBody MarkNotificationsReadRequest request) {
        return ApiResponse.ok(MarkNotificationsReadResponse.builder()
                .notifications(notificationReadService.markNotificationsRead(userId, request.getNotificationIds()))
                .build());
    }
}

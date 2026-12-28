package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.springframework.stereotype.Component

@Component
internal class ContentDeletedByAdminNotificationCreateStrategy : NotificationCreateStrategy {
    override val type: NotificationType = NotificationType.CONTENT_DELETED_BY_ADMIN

    // 글과 시리즈는 삭제되면 행이 사라지므로 존재를 확인하지 않고 ID만 남긴다. 삭제 전후 어느 시점에 불러도 같은 알림이 된다.
    override val requiredTargets: List<NotificationTargetKey<*>> = listOf(NotificationTargetKeys.ORGANIZATION)
}

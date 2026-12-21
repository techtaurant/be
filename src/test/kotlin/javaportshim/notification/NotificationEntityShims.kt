package com.techtaurant.mainserver.notification.entity

import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.user.entity.User
import java.time.Instant
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun Notification(
    type: NotificationType,
    arguments: MutableList<NotificationArgument>? = null,
    recipients: MutableList<NotificationRecipient>? = null,
): Notification {
    val builder = Notification.builder().type(type)
    arguments?.let(builder::arguments)
    recipients?.let(builder::recipients)
    return builder.build()
}

fun NotificationArgument(
    notification: Notification,
    targetType: NotificationTargetType,
    targetId: UUID,
): NotificationArgument =
    NotificationArgument.builder()
        .notification(notification)
        .targetType(targetType)
        .targetId(targetId)
        .build()

fun NotificationRecipient(
    notification: Notification,
    recipientUser: User,
    readAt: Instant? = null,
): NotificationRecipient =
    NotificationRecipient.builder()
        .notification(notification)
        .recipientUser(recipientUser)
        .readAt(readAt)
        .build()

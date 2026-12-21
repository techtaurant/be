package com.techtaurant.mainserver.notification.dto

import java.time.Instant
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun NotificationCursor(
    createdAt: Instant,
    id: UUID,
): NotificationCursor = NotificationCursor.builder().createdAt(createdAt).id(id).build()

fun NotificationCursor.copy(
    createdAt: Instant = this.createdAt,
    id: UUID = this.id,
): NotificationCursor = toBuilder().createdAt(createdAt).id(id).build()

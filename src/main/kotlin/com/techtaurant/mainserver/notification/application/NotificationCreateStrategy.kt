package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import java.util.UUID

// 알림 타입마다 생성 전에 존재를 확인할 대상 키를 선언한다. 행위자와 수신자는 모든 알림에 공통이라 NotificationCreator가 먼저 확인하므로 선언하지 않는다.
// 인자로 저장하더라도 이미 삭제됐을 수 있는 대상은 선언하지 않고 id만 남긴다.
interface NotificationCreateStrategy {
    val type: NotificationType

    // 선언한 순서대로 확인하며, 먼저 실패한 대상의 오류가 응답된다.
    val requiredTargets: List<NotificationTargetKey<*>>
}

// 알림 하나를 만드는 요청이다. 행위자는 USER 인자로 맨 앞에 저장되고, argumentSpecs는 그 뒤에 입력 순서대로 저장된다.
data class NotificationCreateCommand(
    val type: NotificationType,
    val actorUserId: UUID,
    val recipientUserIds: List<UUID>,
    val argumentSpecs: List<NotificationArgumentSpec> = emptyList(),
)

data class NotificationArgumentSpec(
    val targetType: NotificationTargetType,
    val targetId: UUID,
)

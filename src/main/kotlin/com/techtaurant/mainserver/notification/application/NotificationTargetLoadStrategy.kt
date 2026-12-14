package com.techtaurant.mainserver.notification.application

import java.util.UUID

// 대상 종류 하나를 id로 한 번에 조회한다. 렌더 전략이 선언한 키마다 이 전략이 정확히 하나 등록돼 있어야 한다.
interface NotificationTargetLoadStrategy<T : Any> {
    val key: NotificationTargetKey<T>

    fun load(targetIds: Collection<UUID>): Map<UUID, T>
}

// 대상 종류별로 조회한 결과를 키로 보관한다. 키와 저장한 값의 타입은 로드 전략이 함께 정하므로, 꺼낼 때의 캐스팅은 여기 한 곳에만 둔다.
class LoadedNotificationTargets(
    private val targetsByKey: Map<NotificationTargetKey<*>, Map<UUID, Any>>,
) {
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> find(
        key: NotificationTargetKey<T>,
        targetId: UUID,
    ): T? = targetsByKey[key]?.get(targetId) as T?
}

package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.common.status.StatusIfs
import java.util.UUID

// 대상 종류 하나를 id로 한 번에 조회한다. 목록 렌더링과 알림 생성이 함께 쓰며, 선언된 키마다 이 전략이 정확히 하나 등록돼 있어야 한다.
interface NotificationTargetLoadStrategy<T : Any> {
    val key: NotificationTargetKey<T>

    // 알림을 만들 때 인자로 받은 대상이 없으면 이 상태로 실패한다.
    val targetNotFoundStatus: StatusIfs

    fun load(targetIds: Collection<UUID>): Map<UUID, T>
}

// 대상 키마다 로드 전략을 하나씩 묶는다. 만들 때 선언된 키의 로드 전략이 빠졌거나 같은 키의 전략이 둘 이상이면 기동을 막는다.
class NotificationTargetLoadStrategies(
    requiredKeys: Collection<NotificationTargetKey<*>>,
    loadStrategies: List<NotificationTargetLoadStrategy<*>>,
) {
    private val loadStrategyByKey: Map<NotificationTargetKey<*>, NotificationTargetLoadStrategy<*>>

    init {
        val loadStrategiesByKey = loadStrategies.groupBy { it.key }
        val duplicatedKeys = loadStrategiesByKey.filterValues { it.size > 1 }.keys
        require(duplicatedKeys.isEmpty()) {
            "알림 대상 로드 전략이 중복 등록되었습니다: ${duplicatedKeys.joinToString()}"
        }

        val missingKeys = requiredKeys.distinct().filterNot { loadStrategiesByKey.containsKey(it) }
        require(missingKeys.isEmpty()) {
            "알림 대상 로드 전략이 누락되었습니다: ${missingKeys.joinToString()}"
        }

        loadStrategyByKey = loadStrategiesByKey.mapValues { (_, strategyGroup) -> strategyGroup.single() }
    }

    // 키가 로드 전략의 결과 타입을 정하므로, 키로 고른 전략을 그 타입으로 돌려주는 캐스팅은 여기 한 곳에만 둔다.
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> select(key: NotificationTargetKey<T>): NotificationTargetLoadStrategy<T> =
        loadStrategyByKey.getValue(key) as NotificationTargetLoadStrategy<T>
}

// 대상 종류별로 조회한 결과를 키로 보관한다. 키와 저장한 값의 타입은 로드 전략이 함께 정하므로, 꺼낼 때의 캐스팅은 이 클래스에만 둔다.
class LoadedNotificationTargets(
    private val targetsByKey: Map<NotificationTargetKey<*>, Map<UUID, Any>>,
) {
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> find(
        key: NotificationTargetKey<T>,
        targetId: UUID,
    ): T? = targetsByKey[key]?.get(targetId) as T?

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> findAll(key: NotificationTargetKey<T>): Collection<T> = targetsByKey[key].orEmpty().values as Collection<T>
}

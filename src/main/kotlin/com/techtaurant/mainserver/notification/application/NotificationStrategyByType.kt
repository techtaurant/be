package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType

// 알림 타입마다 전략이 정확히 하나 등록됐는지 기동 시 확인하고 타입으로 고를 수 있게 묶는다. 목록 렌더 전략과 생성 전략이 함께 쓴다.
internal fun <S : Any> createStrategyByNotificationType(
    strategies: List<S>,
    strategyName: String,
    typeOf: (S) -> NotificationType,
): Map<NotificationType, S> {
    val strategiesByType = strategies.groupBy(typeOf)
    val duplicatedTypes = strategiesByType.filterValues { it.size > 1 }.keys
    require(duplicatedTypes.isEmpty()) {
        "$strategyName 중복 등록되었습니다: ${duplicatedTypes.joinToString()}"
    }

    val missingTypes = NotificationType.entries.filterNot { strategiesByType.containsKey(it) }
    require(missingTypes.isEmpty()) {
        "$strategyName 누락되었습니다: ${missingTypes.joinToString()}"
    }

    return strategiesByType.mapValues { (_, strategyGroup) -> strategyGroup.single() }
}

package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.notification.entity.Notification
import com.techtaurant.mainserver.notification.entity.NotificationArgument
import com.techtaurant.mainserver.notification.entity.NotificationRecipient
import com.techtaurant.mainserver.notification.enums.NotificationStatus
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserStatus
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component
import java.util.UUID

// 알림을 타입별 생성 전략으로 만든다. 행위자와 수신자를 확인한 뒤 생성 전략이 선언한 대상을 키마다 담당 로드 전략으로 확인하고,
// 인자와 수신자를 붙여 저장한다. 대상 조회는 목록 렌더링과 같은 로드 전략을 쓴다.
@Component
class NotificationCreator(
    private val notificationRepository: NotificationRepository,
    notificationCreateStrategies: List<NotificationCreateStrategy>,
    notificationTargetLoadStrategies: List<NotificationTargetLoadStrategy<*>>,
    private val eventPublisher: ApplicationEventPublisher,
) {
    private val notificationCreateStrategyByType =
        createStrategyByNotificationType(notificationCreateStrategies, "알림 생성 전략이") { it.type }
    private val notificationTargetLoadStrategies =
        NotificationTargetLoadStrategies(
            requiredKeys = notificationCreateStrategies.flatMap { it.requiredTargets } + NotificationTargetKeys.USER,
            loadStrategies = notificationTargetLoadStrategies,
        )

    fun create(command: NotificationCreateCommand): UUID {
        val strategy = selectNotificationCreateStrategy(command.type)
        verifyTargetExists(NotificationTargetKeys.USER, command.actorUserId)
        val recipients = getRecipients(command.recipientUserIds)
        verifyRequiredTargets(strategy, command.argumentSpecs)

        val argumentSpecs =
            listOf(NotificationArgumentSpec(NotificationTargetType.USER, command.actorUserId)) + command.argumentSpecs

        return saveNotification(command.type, argumentSpecs, recipients)
    }

    private fun getRecipients(recipientUserIds: List<UUID>): List<User> {
        val distinctRecipientIds = recipientUserIds.distinct()
        if (distinctRecipientIds.isEmpty()) {
            throw ApiException(NotificationStatus.NOTIFICATION_RECIPIENT_REQUIRED)
        }

        val recipientsById = notificationTargetLoadStrategies.select(NotificationTargetKeys.USER).load(distinctRecipientIds)
        if (recipientsById.size != distinctRecipientIds.size) {
            throw ApiException(UserStatus.USER_NOT_FOUND)
        }

        return distinctRecipientIds.map { recipientId -> recipientsById.getValue(recipientId) }
    }

    // 선언한 대상이 인자에 없으면 요청이 잘못된 것이고, 인자에 있지만 조회되지 않으면 그 대상 종류의 없음 오류로 실패한다.
    private fun verifyRequiredTargets(
        strategy: NotificationCreateStrategy,
        argumentSpecs: List<NotificationArgumentSpec>,
    ) {
        strategy.requiredTargets.forEach { key ->
            val targetId =
                argumentSpecs.firstOrNull { it.targetType == key.targetType }?.targetId
                    ?: throw ApiException(NotificationStatus.NOTIFICATION_ARGUMENT_REQUIRED)
            verifyTargetExists(key, targetId)
        }
    }

    private fun verifyTargetExists(
        key: NotificationTargetKey<*>,
        targetId: UUID,
    ) {
        val loadStrategy = notificationTargetLoadStrategies.select(key)
        if (!loadStrategy.load(listOf(targetId)).containsKey(targetId)) {
            throw ApiException(loadStrategy.targetNotFoundStatus)
        }
    }

    private fun saveNotification(
        type: NotificationType,
        argumentSpecs: List<NotificationArgumentSpec>,
        recipients: List<User>,
    ): UUID {
        val notification = Notification(type = type)
        argumentSpecs.distinct().forEach { spec ->
            notification.addArgument(
                NotificationArgument(
                    notification = notification,
                    targetType = spec.targetType,
                    targetId = spec.targetId,
                ),
            )
        }
        recipients.forEach { recipient ->
            notification.addRecipient(
                NotificationRecipient(
                    notification = notification,
                    recipientUser = recipient,
                ),
            )
        }

        val notificationId = notificationRepository.save(notification).id!!
        eventPublisher.publishEvent(NotificationUnreadCountChangedEvent(recipients.map { it.id!! }.toSet()))
        return notificationId
    }

    private fun selectNotificationCreateStrategy(type: NotificationType): NotificationCreateStrategy =
        notificationCreateStrategyByType.getValue(type)
}

package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse
import com.techtaurant.mainserver.notification.entity.NotificationArgument
import com.techtaurant.mainserver.notification.entity.NotificationRecipient
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationArgumentRepository
import org.springframework.stereotype.Component

// 알림 목록을 타입별 렌더 전략으로 렌더링한다. 렌더 전략을 고른 뒤 전략들이 선언한 대상 키를 목록 전체에서 모아
// 키마다 담당 로드 전략으로 한 번씩 조회하고, 렌더 전략이 돌려준 문구 재료로 썸네일 URL 해석과 다국어 문구 조립을 마친다.
// 이 클래스는 특정 대상 종류를 알지 않으며, 대상 종류는 NotificationTargetKey와 로드 전략으로만 추가된다.
@Component
class NotificationListItemRenderer(
    private val notificationArgumentRepository: NotificationArgumentRepository,
    private val notificationImageUrlResolver: NotificationImageUrlResolver,
    private val notificationPayloadService: NotificationPayloadService,
    notificationListItemRenderStrategies: List<NotificationListItemRenderStrategy>,
    notificationTargetLoadStrategies: List<NotificationTargetLoadStrategy<*>>,
) {
    private val notificationListItemRenderStrategyByType =
        createNotificationListItemRenderStrategyByType(notificationListItemRenderStrategies)
    private val notificationTargetLoadStrategyByKey =
        createNotificationTargetLoadStrategyByKey(notificationListItemRenderStrategies, notificationTargetLoadStrategies)

    fun render(recipients: List<NotificationRecipient>): List<NotificationListItemResponse> {
        if (recipients.isEmpty()) {
            return emptyList()
        }

        val renderPlans = createRenderPlans(recipients)
        val loadedTargets = loadRequiredTargets(renderPlans)
        val messages =
            renderPlans.map { plan ->
                plan.strategy.buildMessage(
                    NotificationListItemRenderCommand(
                        arguments = plan.arguments,
                        requiredTargets = plan.strategy.requiredTargets,
                        loadedTargets = loadedTargets,
                    ),
                )
            }
        val thumbnailUrls = resolveThumbnailUrls(messages.map { it.thumbnailSource })

        return renderPlans.mapIndexed { index, plan ->
            val message = messages[index]
            NotificationListItemResponse.from(
                recipient = plan.recipient,
                payloadHtml =
                    notificationPayloadService.buildPayload(
                        messageKey = message.messageKey,
                        messageArguments = message.messageArguments,
                    ),
                thumbnailUrl = thumbnailUrls[index],
                arguments = plan.arguments,
            )
        }
    }

    private fun createRenderPlans(recipients: List<NotificationRecipient>): List<RenderPlan> {
        val notificationIds = recipients.map { it.notification.id!! }
        val argumentsByNotificationId =
            notificationArgumentRepository.findAllByNotificationIdInOrderByCreatedAtAsc(notificationIds)
                .groupBy { it.notification.id!! }

        return recipients.map { recipient ->
            val strategy = selectNotificationListItemRenderStrategy(recipient.notification.type)
            val storedArguments = argumentsByNotificationId[recipient.notification.id!!].orEmpty()
            RenderPlan(
                recipient = recipient,
                strategy = strategy,
                arguments = strategy.normalizeArguments(storedArguments, recipient.recipientUser.id!!),
            )
        }
    }

    // 렌더 전략이 선언한 키의 대상 id만 목록 전체에서 모아, 키마다 담당 로드 전략으로 한 번씩만 조회한다.
    private fun loadRequiredTargets(renderPlans: List<RenderPlan>): LoadedNotificationTargets {
        val requiredTargetIdsByKey =
            renderPlans
                .flatMap { plan ->
                    plan.strategy.requiredTargets.mapNotNull { key ->
                        plan.arguments.findTargetId(key.targetType)?.let { targetId -> key to targetId }
                    }
                }.groupBy({ it.first }, { it.second })
        val targetsByKey =
            requiredTargetIdsByKey.mapValues { (key, targetIds) ->
                notificationTargetLoadStrategyByKey.getValue(key).load(targetIds)
            }

        return LoadedNotificationTargets(targetsByKey)
    }

    // 프로필 이미지가 필요한 행위자와 썸네일이 필요한 게시글을 각각 모아 한 번씩만 해석한다.
    private fun resolveThumbnailUrls(thumbnailSources: List<NotificationThumbnailSource>): List<String> {
        val actorsById =
            thumbnailSources
                .filterIsInstance<NotificationThumbnailSource.ActorProfileImage>()
                .mapNotNull { it.actor }
                .associateBy { it.id!! }
        val actorProfileImageUrlByUserId = notificationImageUrlResolver.resolveActorProfileImageUrlByUserId(actorsById)

        val postsById =
            thumbnailSources
                .filterIsInstance<NotificationThumbnailSource.PostThumbnail>()
                .mapNotNull { it.post }
                .associateBy { it.id!! }
        val postThumbnailUrlByPostId = notificationImageUrlResolver.resolvePostThumbnailUrlByPostId(postsById)

        return thumbnailSources.map { thumbnailSource ->
            when (thumbnailSource) {
                is NotificationThumbnailSource.ActorProfileImage ->
                    notificationImageUrlResolver.resolveActorProfileImageUrl(thumbnailSource.actor, actorProfileImageUrlByUserId)
                is NotificationThumbnailSource.PostThumbnail ->
                    thumbnailSource.post?.id?.let(postThumbnailUrlByPostId::get)
                        ?: notificationImageUrlResolver.defaultPostThumbnailUrl()
            }
        }
    }

    private fun createNotificationListItemRenderStrategyByType(
        strategies: List<NotificationListItemRenderStrategy>,
    ): Map<NotificationType, NotificationListItemRenderStrategy> {
        val strategiesByType = strategies.groupBy { it.type }
        val duplicatedTypes = strategiesByType.filterValues { it.size > 1 }.keys
        require(duplicatedTypes.isEmpty()) {
            "알림 목록 아이템 렌더 전략이 중복 등록되었습니다: ${duplicatedTypes.joinToString()}"
        }

        val missingTypes = NotificationType.entries.filterNot { strategiesByType.containsKey(it) }
        require(missingTypes.isEmpty()) {
            "알림 목록 아이템 렌더 전략이 누락되었습니다: ${missingTypes.joinToString()}"
        }

        return strategiesByType.mapValues { (_, strategyGroup) -> strategyGroup.single() }
    }

    // 렌더 전략이 선언한 키마다 로드 전략이 정확히 하나 있어야 렌더링 중에 대상을 빠뜨리거나 두 번 조회하지 않는다.
    private fun createNotificationTargetLoadStrategyByKey(
        renderStrategies: List<NotificationListItemRenderStrategy>,
        loadStrategies: List<NotificationTargetLoadStrategy<*>>,
    ): Map<NotificationTargetKey<*>, NotificationTargetLoadStrategy<*>> {
        val loadStrategiesByKey = loadStrategies.groupBy { it.key }
        val duplicatedKeys = loadStrategiesByKey.filterValues { it.size > 1 }.keys
        require(duplicatedKeys.isEmpty()) {
            "알림 대상 로드 전략이 중복 등록되었습니다: ${duplicatedKeys.joinToString()}"
        }

        val missingKeys = renderStrategies.flatMap { it.requiredTargets }.distinct().filterNot { loadStrategiesByKey.containsKey(it) }
        require(missingKeys.isEmpty()) {
            "알림 대상 로드 전략이 누락되었습니다: ${missingKeys.joinToString()}"
        }

        return loadStrategiesByKey.mapValues { (_, strategyGroup) -> strategyGroup.single() }
    }

    private fun selectNotificationListItemRenderStrategy(type: NotificationType): NotificationListItemRenderStrategy =
        notificationListItemRenderStrategyByType.getValue(type)

    private data class RenderPlan(
        val recipient: NotificationRecipient,
        val strategy: NotificationListItemRenderStrategy,
        val arguments: List<NotificationArgument>,
    )
}

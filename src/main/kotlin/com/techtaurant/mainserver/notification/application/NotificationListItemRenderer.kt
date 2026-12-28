package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse
import com.techtaurant.mainserver.notification.entity.NotificationArgument
import com.techtaurant.mainserver.notification.entity.NotificationRecipient
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationArgumentRepository
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import org.springframework.stereotype.Component
import java.util.UUID

// 알림 목록을 타입별 렌더 전략으로 렌더링한다. 렌더 전략을 고른 뒤 전략들이 선언한 대상 키를 목록 전체에서 모아
// 키마다 담당 로드 전략으로 한 번씩 조회하고, 렌더 전략이 돌려준 문구 재료로 썸네일 URL 해석과 다국어 문구 조립을 마친다.
// 대상 종류는 NotificationTargetKey와 로드 전략으로만 추가된다. 이 클래스가 따로 다루는 종류는 글을 먼저 읽어야 id를 아는 조직뿐이다.
@Component
class NotificationListItemRenderer(
    private val notificationArgumentRepository: NotificationArgumentRepository,
    private val notificationImageUrlResolver: NotificationImageUrlResolver,
    private val notificationPayloadService: NotificationPayloadService,
    private val notificationPlaceTextResolver: NotificationPlaceTextResolver,
    private val userSummaryReadService: UserSummaryReadService,
    notificationListItemRenderStrategies: List<NotificationListItemRenderStrategy>,
    notificationTargetLoadStrategies: List<NotificationTargetLoadStrategy<*>>,
) {
    private val notificationListItemRenderStrategyByType =
        createStrategyByNotificationType(notificationListItemRenderStrategies, "알림 목록 아이템 렌더 전략이") { it.type }
    private val notificationTargetLoadStrategies =
        NotificationTargetLoadStrategies(
            requiredKeys = notificationListItemRenderStrategies.flatMap { it.requiredTargets },
            loadStrategies = notificationTargetLoadStrategies,
        )

    fun render(recipients: List<NotificationRecipient>): List<NotificationListItemResponse> {
        if (recipients.isEmpty()) {
            return emptyList()
        }

        val renderPlans = createRenderPlans(recipients)
        val loadedTargets = loadRequiredTargets(renderPlans)
        val commands =
            renderPlans.map { plan ->
                NotificationListItemRenderCommand(
                    arguments = plan.arguments,
                    recipientUserId = plan.recipient.recipientUser.id!!,
                    requiredTargets = plan.strategy.requiredTargets,
                    loadedTargets = loadedTargets,
                )
            }
        val messages = renderPlans.zip(commands) { plan, command -> plan.strategy.buildMessage(command) }
        val thumbnailUrls = resolveThumbnailUrls(messages.map { it.thumbnailSource })
        val actorSummaryByUserId = userSummaryReadService.getUserSummaries(renderPlans.mapNotNull { it.actorUserId })

        return renderPlans.mapIndexed { index, plan ->
            val message = messages[index]
            NotificationListItemResponse.from(
                recipient = plan.recipient,
                actor = plan.actorUserId?.let(actorSummaryByUserId::get),
                actionText = notificationPayloadService.buildPlainText(message.actionMessageKey, message.actionMessageArguments),
                contentPreview = message.contentPreview?.let(::buildContentPreview),
                placeText = notificationPlaceTextResolver.resolve(commands[index]),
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
    // 조직은 조회한 글들의 조직 id까지 모은 뒤 마지막에 한 번 조회한다.
    private fun loadRequiredTargets(renderPlans: List<RenderPlan>): LoadedNotificationTargets {
        val requiredTargetIdsByKey =
            renderPlans
                .flatMap { plan ->
                    plan.strategy.requiredTargets.mapNotNull { key ->
                        plan.arguments.findTargetId(key.targetType)?.let { targetId -> key to targetId }
                    }
                }.groupBy({ it.first }, { it.second })
        val targetsByKey =
            (requiredTargetIdsByKey - NotificationTargetKeys.ORGANIZATION).mapValues { (key, targetIds) ->
                notificationTargetLoadStrategies.select(key).load(targetIds)
            }
        val loadedTargets = LoadedNotificationTargets(targetsByKey)

        val postOrganizationIds = loadedTargets.findAll(NotificationTargetKeys.POST).mapNotNull { it.organizationId }
        val organizationIds = requiredTargetIdsByKey[NotificationTargetKeys.ORGANIZATION].orEmpty() + postOrganizationIds
        if (organizationIds.isEmpty()) {
            return loadedTargets
        }

        val organizationsById = notificationTargetLoadStrategies.select(NotificationTargetKeys.ORGANIZATION).load(organizationIds)
        return LoadedNotificationTargets(targetsByKey + (NotificationTargetKeys.ORGANIZATION to organizationsById))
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

    private fun buildContentPreview(contentPreview: NotificationContentPreview): String =
        when (contentPreview) {
            is NotificationContentPreview.Text -> truncateText(contentPreview.text)
            is NotificationContentPreview.LocalizedMessage -> notificationPayloadService.buildPlainText(contentPreview.messageKey)
        }

    private fun truncateText(text: String): String =
        if (text.length > MAX_CONTENT_PREVIEW_LENGTH) text.take(MAX_CONTENT_PREVIEW_LENGTH) + "..." else text

    private fun selectNotificationListItemRenderStrategy(type: NotificationType): NotificationListItemRenderStrategy =
        notificationListItemRenderStrategyByType.getValue(type)

    private data class RenderPlan(
        val recipient: NotificationRecipient,
        val strategy: NotificationListItemRenderStrategy,
        val arguments: List<NotificationArgument>,
    ) {
        val actorUserId: UUID? = arguments.findTargetId(NotificationTargetType.USER)
    }

    private companion object {
        const val MAX_CONTENT_PREVIEW_LENGTH = 100
    }
}

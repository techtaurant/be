package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse
import com.techtaurant.mainserver.notification.entity.NotificationArgument
import com.techtaurant.mainserver.notification.entity.NotificationRecipient
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationArgumentRepository
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.user.entity.User
import org.springframework.stereotype.Component
import java.util.UUID

// 알림 목록을 타입별 전략으로 렌더링한다. 전략을 고른 뒤 전략들이 선언한 대상을 목록 전체에서 종류별로 한 번씩 조회하고,
// 전략이 돌려준 문구 재료로 썸네일 URL 해석과 다국어 문구 조립을 마친다.
@Component
class NotificationListItemRenderer(
    private val notificationArgumentRepository: NotificationArgumentRepository,
    private val notificationTargetLoader: NotificationTargetLoader,
    private val notificationImageUrlResolver: NotificationImageUrlResolver,
    private val notificationPayloadService: NotificationPayloadService,
    notificationListItemRenderStrategies: List<NotificationListItemRenderStrategy>,
) {
    private val notificationListItemRenderStrategyByType =
        createNotificationListItemRenderStrategyByType(notificationListItemRenderStrategies)

    fun render(recipients: List<NotificationRecipient>): List<NotificationListItemResponse> {
        if (recipients.isEmpty()) {
            return emptyList()
        }

        val renderPlans = createRenderPlans(recipients)
        val loadedTargets = loadRequiredTargets(renderPlans)
        val messages = renderPlans.map { plan -> plan.strategy.buildMessage(loadedTargets.toCommand(plan)) }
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

    // 전략이 선언한 대상 id만 목록 전체에서 모아, 사용자·게시글·조직을 종류마다 한 번씩만 조회한다.
    private fun loadRequiredTargets(renderPlans: List<RenderPlan>): LoadedTargets {
        val requiredTargetIdsByType =
            renderPlans
                .flatMap { plan ->
                    plan.strategy.requiredTargets.mapNotNull { targetType ->
                        plan.arguments.findTargetId(targetType)?.let { targetId -> targetType to targetId }
                    }
                }.groupBy({ it.first }, { it.second })

        return LoadedTargets(
            usersById = notificationTargetLoader.findUsersById(requiredTargetIdsByType[NotificationTargetType.USER].orEmpty()),
            postsById = notificationTargetLoader.findPostsById(requiredTargetIdsByType[NotificationTargetType.POST].orEmpty()),
            organizationsById =
                notificationTargetLoader.findOrganizationsById(
                    requiredTargetIdsByType[NotificationTargetType.ORGANIZATION].orEmpty(),
                ),
        )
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

        val unloadableTargetTypes = strategies.flatMap { it.requiredTargets } - LOADABLE_TARGET_TYPES
        require(unloadableTargetTypes.isEmpty()) {
            "알림 목록 아이템 렌더 전략이 조회할 수 없는 대상을 요구합니다: ${unloadableTargetTypes.joinToString()}"
        }

        return strategiesByType.mapValues { (_, strategyGroup) -> strategyGroup.single() }
    }

    private fun selectNotificationListItemRenderStrategy(type: NotificationType): NotificationListItemRenderStrategy =
        notificationListItemRenderStrategyByType.getValue(type)

    private data class RenderPlan(
        val recipient: NotificationRecipient,
        val strategy: NotificationListItemRenderStrategy,
        val arguments: List<NotificationArgument>,
    )

    private data class LoadedTargets(
        val usersById: Map<UUID, User>,
        val postsById: Map<UUID, Post>,
        val organizationsById: Map<UUID, Organization>,
    ) {
        // 전략이 선언하지 않은 대상은 다른 타입이 같은 id를 조회했더라도 넘기지 않는다.
        fun toCommand(plan: RenderPlan): NotificationListItemRenderCommand =
            NotificationListItemRenderCommand(
                arguments = plan.arguments,
                actor = findRequiredTarget(plan, NotificationTargetType.USER, usersById),
                post = findRequiredTarget(plan, NotificationTargetType.POST, postsById),
                organization = findRequiredTarget(plan, NotificationTargetType.ORGANIZATION, organizationsById),
            )

        private fun <T> findRequiredTarget(
            plan: RenderPlan,
            targetType: NotificationTargetType,
            targetsById: Map<UUID, T>,
        ): T? {
            if (targetType !in plan.strategy.requiredTargets) {
                return null
            }

            return plan.arguments.findTargetId(targetType)?.let(targetsById::get)
        }
    }

    private companion object {
        val LOADABLE_TARGET_TYPES =
            setOf(NotificationTargetType.USER, NotificationTargetType.POST, NotificationTargetType.ORGANIZATION)
    }
}

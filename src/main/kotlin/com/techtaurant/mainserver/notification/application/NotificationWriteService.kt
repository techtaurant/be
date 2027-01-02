package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.entity.Notification
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRecipientRepository
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

// 도메인 서비스가 부르는 알림 생성·삭제 진입점이다. 생성은 타입별 인자만 정해 NotificationCreator에 맡긴다.
@Service
class NotificationWriteService(
    private val notificationRepository: NotificationRepository,
    private val notificationCreator: NotificationCreator,
    private val notificationRecipientRepository: NotificationRecipientRepository,
    private val eventPublisher: ApplicationEventPublisher,
) {
    @Transactional
    fun createPostCommentNotification(
        actorUserId: UUID,
        recipientUserId: UUID,
        postId: UUID,
        commentId: UUID,
    ): UUID =
        notificationCreator.create(
            NotificationCreateCommand(
                type = NotificationType.POST_COMMENT,
                actorUserId = actorUserId,
                recipientUserIds = listOf(recipientUserId),
                argumentSpecs = postCommentArgumentSpecs(postId, commentId),
            ),
        )

    @Transactional
    fun createCommentReplyNotification(
        actorUserId: UUID,
        recipientUserId: UUID,
        postId: UUID,
        commentId: UUID,
    ): UUID =
        notificationCreator.create(
            NotificationCreateCommand(
                type = NotificationType.COMMENT_REPLY,
                actorUserId = actorUserId,
                recipientUserIds = listOf(recipientUserId),
                argumentSpecs = postCommentArgumentSpecs(postId, commentId),
            ),
        )

    @Transactional
    fun createFollowerPostNotification(
        actorUserId: UUID,
        recipientUserIds: List<UUID>,
        postId: UUID,
    ): UUID =
        notificationCreator.create(
            NotificationCreateCommand(
                type = NotificationType.FOLLOWER_POST,
                actorUserId = actorUserId,
                recipientUserIds = recipientUserIds,
                argumentSpecs = listOf(NotificationArgumentSpec(NotificationTargetType.POST, postId)),
            ),
        )

    @Transactional
    fun createFollowNotification(
        actorUserId: UUID,
        recipientUserId: UUID,
    ): UUID =
        notificationCreator.create(
            NotificationCreateCommand(
                type = NotificationType.FOLLOW,
                actorUserId = actorUserId,
                recipientUserIds = listOf(recipientUserId),
            ),
        )

    @Transactional
    fun createPostLikeNotification(
        actorUserId: UUID,
        recipientUserId: UUID,
        postId: UUID,
    ): UUID =
        notificationCreator.create(
            NotificationCreateCommand(
                type = NotificationType.POST_LIKE,
                actorUserId = actorUserId,
                recipientUserIds = listOf(recipientUserId),
                argumentSpecs = listOf(NotificationArgumentSpec(NotificationTargetType.POST, postId)),
            ),
        )

    @Transactional
    fun createCommentLikeNotification(
        actorUserId: UUID,
        recipientUserId: UUID,
        postId: UUID,
        commentId: UUID,
    ): UUID =
        notificationCreator.create(
            NotificationCreateCommand(
                type = NotificationType.COMMENT_LIKE,
                actorUserId = actorUserId,
                recipientUserIds = listOf(recipientUserId),
                argumentSpecs = postCommentArgumentSpecs(postId, commentId),
            ),
        )

    @Transactional
    fun createOrganizationInviteNotification(
        actorUserId: UUID,
        recipientUserIds: List<UUID>,
        organizationId: UUID,
    ): UUID = createActorOrganizationNotification(NotificationType.ORGANIZATION_INVITE, actorUserId, recipientUserIds, organizationId)

    @Transactional
    fun createOrganizationJoinRequestedNotification(
        actorUserId: UUID,
        recipientUserIds: List<UUID>,
        organizationId: UUID,
    ): UUID =
        createActorOrganizationNotification(NotificationType.ORGANIZATION_JOIN_REQUESTED, actorUserId, recipientUserIds, organizationId)

    @Transactional
    fun createOrganizationJoinApprovedNotification(
        actorUserId: UUID,
        recipientUserId: UUID,
        organizationId: UUID,
    ): UUID =
        createActorOrganizationNotification(
            NotificationType.ORGANIZATION_JOIN_APPROVED,
            actorUserId,
            listOf(recipientUserId),
            organizationId,
        )

    @Transactional
    fun createPostDeletedByAdminNotification(
        actorUserId: UUID,
        recipientUserId: UUID,
        organizationId: UUID,
        postId: UUID,
    ): UUID =
        createContentDeletedByAdminNotification(
            actorUserId = actorUserId,
            recipientUserId = recipientUserId,
            organizationId = organizationId,
            contentArgumentSpec = NotificationArgumentSpec(NotificationTargetType.POST, postId),
        )

    @Transactional
    fun createSeriesDeletedByAdminNotification(
        actorUserId: UUID,
        recipientUserId: UUID,
        organizationId: UUID,
        seriesId: UUID,
    ): UUID =
        createContentDeletedByAdminNotification(
            actorUserId = actorUserId,
            recipientUserId = recipientUserId,
            organizationId = organizationId,
            contentArgumentSpec = NotificationArgumentSpec(NotificationTargetType.SERIES, seriesId),
        )

    @Transactional
    fun deleteNotificationsByTargets(
        targetType: NotificationTargetType,
        targetIds: Collection<UUID>,
    ) {
        if (targetIds.isEmpty()) return

        val recipientUserIds = notificationRecipientRepository.findUnreadRecipientUserIdsByTargetsForUpdate(targetType, targetIds)
        notificationRepository.deleteByTargets(targetType, targetIds)
        if (recipientUserIds.isNotEmpty()) {
            eventPublisher.publishEvent(NotificationUnreadCountChangedEvent(recipientUserIds))
        }
    }

    @Transactional
    fun deletePostLikeNotification(
        actorUserId: UUID,
        postId: UUID,
    ) {
        deleteLikeNotification(NotificationType.POST_LIKE, actorUserId, NotificationTargetType.POST, postId)
    }

    @Transactional
    fun deleteCommentLikeNotification(
        actorUserId: UUID,
        commentId: UUID,
    ) {
        deleteLikeNotification(NotificationType.COMMENT_LIKE, actorUserId, NotificationTargetType.COMMENT, commentId)
    }

    private fun deleteLikeNotification(
        type: NotificationType,
        actorUserId: UUID,
        targetType: NotificationTargetType,
        targetId: UUID,
    ) {
        val notifications =
            notificationRepository.findAllByTypeAndActorAndTarget(type, actorUserId, targetType, targetId)
        if (notifications.isNotEmpty()) {
            val recipientUserIds = getRecipientUserIds(notifications)
            notificationRepository.deleteAll(notifications)
            eventPublisher.publishEvent(NotificationUnreadCountChangedEvent(recipientUserIds))
        }
    }

    private fun getRecipientUserIds(notifications: List<Notification>): Set<UUID> =
        notifications
            .flatMap { notificationRecipientRepository.findAllByNotificationIdOrderByCreatedAtAsc(it.id!!) }
            .map { it.recipientUser.id!! }
            .toSet()

    private fun createActorOrganizationNotification(
        type: NotificationType,
        actorUserId: UUID,
        recipientUserIds: List<UUID>,
        organizationId: UUID,
    ): UUID =
        notificationCreator.create(
            NotificationCreateCommand(
                type = type,
                actorUserId = actorUserId,
                recipientUserIds = recipientUserIds,
                argumentSpecs = listOf(NotificationArgumentSpec(NotificationTargetType.ORGANIZATION, organizationId)),
            ),
        )

    private fun createContentDeletedByAdminNotification(
        actorUserId: UUID,
        recipientUserId: UUID,
        organizationId: UUID,
        contentArgumentSpec: NotificationArgumentSpec,
    ): UUID =
        notificationCreator.create(
            NotificationCreateCommand(
                type = NotificationType.CONTENT_DELETED_BY_ADMIN,
                actorUserId = actorUserId,
                recipientUserIds = listOf(recipientUserId),
                argumentSpecs =
                    listOf(
                        NotificationArgumentSpec(NotificationTargetType.ORGANIZATION, organizationId),
                        contentArgumentSpec,
                    ),
            ),
        )

    private fun postCommentArgumentSpecs(
        postId: UUID,
        commentId: UUID,
    ): List<NotificationArgumentSpec> =
        listOf(
            NotificationArgumentSpec(NotificationTargetType.POST, postId),
            NotificationArgumentSpec(NotificationTargetType.COMMENT, commentId),
        )
}

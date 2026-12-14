package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.config.MessageSourceConfig
import com.techtaurant.mainserver.notification.entity.Notification
import com.techtaurant.mainserver.notification.entity.NotificationArgument
import com.techtaurant.mainserver.notification.entity.NotificationRecipient
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationArgumentRepository
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.context.i18n.LocaleContextHolder
import java.util.Locale
import java.util.UUID

class NotificationListItemRendererTest {
    private val notificationArgumentRepository = mockk<NotificationArgumentRepository>()
    private val notificationTargetLoader = mockk<NotificationTargetLoader>()
    private val notificationImageUrlResolver = mockk<NotificationImageUrlResolver>()

    private val notificationListItemRenderer =
        NotificationListItemRenderer(
            notificationArgumentRepository = notificationArgumentRepository,
            notificationTargetLoader = notificationTargetLoader,
            notificationImageUrlResolver = notificationImageUrlResolver,
            notificationPayloadService = NotificationPayloadService(MessageSourceConfig().messageSource()),
            notificationListItemRenderStrategies =
                listOf(
                    PostCommentNotificationListItemRenderStrategy(),
                    CommentReplyNotificationListItemRenderStrategy(),
                    FollowerPostNotificationListItemRenderStrategy(),
                    FollowNotificationListItemRenderStrategy(),
                    PostLikeNotificationListItemRenderStrategy(),
                    CommentLikeNotificationListItemRenderStrategy(),
                    OrganizationInviteNotificationListItemRenderStrategy(),
                    ContentDeletedByAdminNotificationListItemRenderStrategy(),
                    OrganizationJoinRequestedNotificationListItemRenderStrategy(),
                    OrganizationJoinApprovedNotificationListItemRenderStrategy(),
                ),
        )

    @Test
    @DisplayName("여러 타입이 섞인 목록도 대상과 이미지 URL을 종류마다 한 번씩만 조회한다")
    fun render_mixedTypes_loadsEachTargetTypeOnce() {
        LocaleContextHolder.setLocale(Locale.KOREAN)
        val recipientUser = createUser("recipient")
        val postLikeActor = createUser("post-like-actor")
        val followActor = createUser("follow-actor")
        val adminActor = createUser("admin-actor")
        val likedPost = createPost("좋아요 받은 글")
        val publishedPost = createPost("새로 발행한 글")
        val organization = createOrganization("테크토랑")
        val deletedSeriesId = UUID.randomUUID()

        val postLikeRecipient =
            createRecipient(
                recipientUser,
                NotificationType.POST_LIKE,
                NotificationTargetType.USER to postLikeActor.id!!,
                NotificationTargetType.POST to likedPost.id!!,
            )
        val followRecipient =
            createRecipient(
                recipientUser,
                NotificationType.FOLLOW,
                NotificationTargetType.USER to followActor.id!!,
                NotificationTargetType.USER to recipientUser.id!!,
            )
        val organizationInviteRecipient =
            createRecipient(
                recipientUser,
                NotificationType.ORGANIZATION_INVITE,
                NotificationTargetType.USER to postLikeActor.id!!,
                NotificationTargetType.ORGANIZATION to organization.id!!,
            )
        val followerPostRecipient =
            createRecipient(
                recipientUser,
                NotificationType.FOLLOWER_POST,
                NotificationTargetType.USER to followActor.id!!,
                NotificationTargetType.POST to publishedPost.id!!,
            )
        val contentDeletedRecipient =
            createRecipient(
                recipientUser,
                NotificationType.CONTENT_DELETED_BY_ADMIN,
                NotificationTargetType.USER to adminActor.id!!,
                NotificationTargetType.ORGANIZATION to organization.id!!,
                NotificationTargetType.SERIES to deletedSeriesId,
            )
        val recipients =
            listOf(postLikeRecipient, followRecipient, organizationInviteRecipient, followerPostRecipient, contentDeletedRecipient)

        every { notificationArgumentRepository.findAllByNotificationIdInOrderByCreatedAtAsc(any()) } returns
            recipients.flatMap { it.notification.arguments }
        val requestedUserIds = slot<Collection<UUID>>()
        every { notificationTargetLoader.findUsersById(capture(requestedUserIds)) } returns
            listOf(postLikeActor, followActor, adminActor).associateBy { it.id!! }
        every { notificationTargetLoader.findPostsById(any()) } returns listOf(likedPost, publishedPost).associateBy { it.id!! }
        every { notificationTargetLoader.findOrganizationsById(any()) } returns mapOf(organization.id!! to organization)
        every { notificationImageUrlResolver.resolveActorProfileImageUrlByUserId(any()) } returns emptyMap()
        every { notificationImageUrlResolver.resolveActorProfileImageUrl(any(), any()) } returns "https://cdn.example.com/profile.png"
        every { notificationImageUrlResolver.resolvePostThumbnailUrlByPostId(any()) } returns
            mapOf(publishedPost.id!! to "https://cdn.example.com/thumbnail.png")

        val listItems = notificationListItemRenderer.render(recipients)

        verify(exactly = 1) { notificationTargetLoader.findUsersById(any()) }
        verify(exactly = 1) { notificationTargetLoader.findPostsById(any()) }
        verify(exactly = 1) { notificationTargetLoader.findOrganizationsById(any()) }
        verify(exactly = 1) { notificationImageUrlResolver.resolveActorProfileImageUrlByUserId(any()) }
        verify(exactly = 1) { notificationImageUrlResolver.resolvePostThumbnailUrlByPostId(any()) }
        assertThat(requestedUserIds.captured.toList())
            .doesNotContain(recipientUser.id!!)
            .contains(postLikeActor.id!!, followActor.id!!, adminActor.id!!)

        assertThat(listItems.map { it.id }).containsExactlyElementsOf(recipients.map { it.notification.id })
        assertThat(listItems[0].payloadHtml).contains(postLikeActor.name, likedPost.title)
        assertThat(listItems[1].arguments.map { it.targetId }).containsExactly(followActor.id)
        assertThat(listItems[3].thumbnailUrl).isEqualTo("https://cdn.example.com/thumbnail.png")
        assertThat(listItems[4].payloadHtml).contains("시리즈를 삭제했습니다")
    }

    private fun createRecipient(
        recipientUser: User,
        type: NotificationType,
        vararg targets: Pair<NotificationTargetType, UUID>,
    ): NotificationRecipient {
        val notification = Notification(type = type).apply { id = UUID.randomUUID() }
        targets.forEach { (targetType, targetId) ->
            notification.addArgument(
                NotificationArgument(notification = notification, targetType = targetType, targetId = targetId)
                    .apply { id = UUID.randomUUID() },
            )
        }

        return NotificationRecipient(notification = notification, recipientUser = recipientUser)
            .apply { id = UUID.randomUUID() }
    }

    private fun createUser(name: String): User =
        User(
            name = name,
            email = "$name@example.com",
            provider = OAuthProvider.GOOGLE,
            identifier = "$name-identifier",
            role = UserRole.USER,
            profileImageUrl = "https://example.com/$name.png",
        ).apply { id = UUID.randomUUID() }

    private fun createPost(title: String): Post =
        Post(title = title, content = "<p>본문</p>", author = createUser("author")).apply { id = UUID.randomUUID() }

    private fun createOrganization(name: String): Organization =
        Organization(name = name, description = null, logoAttachmentId = null).apply { id = UUID.randomUUID() }
}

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
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.context.i18n.LocaleContextHolder
import java.util.Locale
import java.util.UUID

class NotificationListItemRendererTest {
    private val notificationArgumentRepository = mockk<NotificationArgumentRepository>()
    private val notificationImageUrlResolver = mockk<NotificationImageUrlResolver>()
    private val userLoadStrategy = mockLoadStrategy(NotificationTargetKeys.USER)
    private val postLoadStrategy = mockLoadStrategy(NotificationTargetKeys.POST)
    private val organizationLoadStrategy = mockLoadStrategy(NotificationTargetKeys.ORGANIZATION)

    private val recipientUser = createUser("recipient")

    @BeforeEach
    fun setUp() {
        LocaleContextHolder.setLocale(Locale.KOREAN)
        every { notificationImageUrlResolver.resolveActorProfileImageUrlByUserId(any()) } returns emptyMap()
        every { notificationImageUrlResolver.resolveActorProfileImageUrl(any(), any()) } returns "https://cdn.example.com/profile.png"
        every { notificationImageUrlResolver.resolvePostThumbnailUrlByPostId(any()) } returns emptyMap()
        every { notificationImageUrlResolver.defaultPostThumbnailUrl() } returns "https://cdn.example.com/default-post.png"
    }

    @Test
    @DisplayName("여러 타입이 섞인 목록도 대상 키마다 로드 전략을 한 번씩만 호출하고 이미지 URL도 한 번씩만 해석한다")
    fun render_mixedTypes_loadsEachTargetKeyOnce() {
        val postLikeActor = createUser("post-like-actor")
        val followActor = createUser("follow-actor")
        val adminActor = createUser("admin-actor")
        val likedPost = createPost("좋아요 받은 글")
        val publishedPost = createPost("새로 발행한 글")
        val organization = createOrganization("테크토랑")

        val recipients =
            listOf(
                createRecipient(
                    NotificationType.POST_LIKE,
                    NotificationTargetType.USER to postLikeActor.id!!,
                    NotificationTargetType.POST to likedPost.id!!,
                ),
                createRecipient(
                    NotificationType.FOLLOW,
                    NotificationTargetType.USER to followActor.id!!,
                    NotificationTargetType.USER to recipientUser.id!!,
                ),
                createRecipient(
                    NotificationType.ORGANIZATION_INVITE,
                    NotificationTargetType.USER to postLikeActor.id!!,
                    NotificationTargetType.ORGANIZATION to organization.id!!,
                ),
                createRecipient(
                    NotificationType.FOLLOWER_POST,
                    NotificationTargetType.USER to followActor.id!!,
                    NotificationTargetType.POST to publishedPost.id!!,
                ),
                createRecipient(
                    NotificationType.CONTENT_DELETED_BY_ADMIN,
                    NotificationTargetType.USER to adminActor.id!!,
                    NotificationTargetType.ORGANIZATION to organization.id!!,
                    NotificationTargetType.SERIES to UUID.randomUUID(),
                ),
            )
        stubArguments(recipients)
        val requestedUserIds = slot<Collection<UUID>>()
        every {
            userLoadStrategy.load(
                capture(requestedUserIds),
            )
        } returns listOf(postLikeActor, followActor, adminActor).associateBy { it.id!! }
        every { postLoadStrategy.load(any()) } returns listOf(likedPost, publishedPost).associateBy { it.id!! }
        every { organizationLoadStrategy.load(any()) } returns mapOf(organization.id!! to organization)
        every { notificationImageUrlResolver.resolvePostThumbnailUrlByPostId(any()) } returns
            mapOf(publishedPost.id!! to "https://cdn.example.com/thumbnail.png")

        val listItems = createRenderer().render(recipients)

        verify(exactly = 1) { userLoadStrategy.load(any()) }
        verify(exactly = 1) { postLoadStrategy.load(any()) }
        verify(exactly = 1) { organizationLoadStrategy.load(any()) }
        verify(exactly = 1) { notificationImageUrlResolver.resolveActorProfileImageUrlByUserId(any()) }
        verify(exactly = 1) { notificationImageUrlResolver.resolvePostThumbnailUrlByPostId(any()) }
        assertThat(requestedUserIds.captured.toList())
            .doesNotContain(recipientUser.id!!)
            .contains(postLikeActor.id!!, followActor.id!!, adminActor.id!!)

        assertThat(listItems.map { it.id }).containsExactlyElementsOf(recipients.map { it.notification.id })
        assertThat(listItems[0].payloadHtml).contains(postLikeActor.name, likedPost.title)
        assertThat(listItems[1].arguments.map { it.targetId }).containsExactly(followActor.id)
        assertThat(listItems[2].payloadHtml).contains(organization.name)
        assertThat(listItems[3].thumbnailUrl).isEqualTo("https://cdn.example.com/thumbnail.png")
        assertThat(listItems[4].payloadHtml).contains("시리즈를 삭제했습니다")
    }

    @Test
    @DisplayName("렌더 전략이 선언하지 않은 대상 키는 인자에 있어도 조회하지 않는다")
    fun render_undeclaredTargetKey_isNotLoaded() {
        val actor = createUser("actor")
        val recipients =
            listOf(
                createRecipient(
                    NotificationType.COMMENT_LIKE,
                    NotificationTargetType.USER to actor.id!!,
                    NotificationTargetType.POST to UUID.randomUUID(),
                ),
                createRecipient(
                    NotificationType.CONTENT_DELETED_BY_ADMIN,
                    NotificationTargetType.USER to actor.id!!,
                    NotificationTargetType.POST to UUID.randomUUID(),
                ),
            )
        stubArguments(recipients)
        every { userLoadStrategy.load(any()) } returns mapOf(actor.id!! to actor)

        val listItems = createRenderer().render(recipients)

        verify(exactly = 1) { userLoadStrategy.load(any()) }
        verify(exactly = 0) { postLoadStrategy.load(any()) }
        verify(exactly = 0) { organizationLoadStrategy.load(any()) }
        assertThat(listItems[1].payloadHtml).contains("글을 삭제했습니다")
    }

    @Test
    @DisplayName("렌더 전략이 선언한 대상 키의 로드 전략이 없으면 생성에 실패한다")
    fun create_missingLoadStrategy_fails() {
        assertThatThrownBy { createRenderer(listOf(userLoadStrategy, postLoadStrategy)) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("누락")
            .hasMessageContaining("ORGANIZATION")
    }

    @Test
    @DisplayName("같은 대상 키의 로드 전략이 둘 이상이면 생성에 실패한다")
    fun create_duplicatedLoadStrategy_fails() {
        val anotherUserLoadStrategy = mockLoadStrategy(NotificationTargetKeys.USER)

        assertThatThrownBy {
            createRenderer(listOf(userLoadStrategy, anotherUserLoadStrategy, postLoadStrategy, organizationLoadStrategy))
        }.isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("중복")
            .hasMessageContaining("USER")
    }

    private fun createRenderer(
        loadStrategies: List<NotificationTargetLoadStrategy<*>> = listOf(userLoadStrategy, postLoadStrategy, organizationLoadStrategy),
    ): NotificationListItemRenderer =
        NotificationListItemRenderer(
            notificationArgumentRepository = notificationArgumentRepository,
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
            notificationTargetLoadStrategies = loadStrategies,
        )

    private fun <T : Any> mockLoadStrategy(key: NotificationTargetKey<T>): NotificationTargetLoadStrategy<T> =
        mockk<NotificationTargetLoadStrategy<T>>().also { every { it.key } returns key }

    private fun stubArguments(recipients: List<NotificationRecipient>) {
        every { notificationArgumentRepository.findAllByNotificationIdInOrderByCreatedAtAsc(any()) } returns
            recipients.flatMap { it.notification.arguments }
    }

    private fun createRecipient(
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

package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.comment.enums.CommentStatus
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.notification.entity.Notification
import com.techtaurant.mainserver.notification.enums.NotificationStatus
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRepository
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.enums.UserStatus
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.UUID

class NotificationCreatorTest {
    private val notificationRepository = mockk<NotificationRepository>()
    private val userLoadStrategy = mockLoadStrategy(NotificationTargetKeys.USER, UserStatus.ID_NOT_FOUND)
    private val postLoadStrategy = mockLoadStrategy(NotificationTargetKeys.POST, PostStatus.POST_NOT_FOUND)
    private val commentLoadStrategy = mockLoadStrategy(NotificationTargetKeys.COMMENT, CommentStatus.COMMENT_NOT_FOUND)
    private val organizationLoadStrategy = mockLoadStrategy(NotificationTargetKeys.ORGANIZATION, OrganizationStatus.ORGANIZATION_NOT_FOUND)

    private val actor = createUser("actor")
    private val firstRecipient = createUser("first-recipient")
    private val secondRecipient = createUser("second-recipient")
    private val postId = UUID.randomUUID()
    private val commentId = UUID.randomUUID()
    private val organizationId = UUID.randomUUID()

    @Test
    @DisplayName("생성 전략이 선언한 대상을 로드 전략으로 확인한 뒤 행위자 인자를 맨 앞에 두고 수신자는 중복 없이 입력 순서대로 저장한다")
    fun create_verifiesTargetsThroughLoadStrategiesAndSavesNotification() {
        stubUsers(actor, firstRecipient, secondRecipient)
        every { postLoadStrategy.load(listOf(postId)) } returns mapOf(postId to mockk())
        every { commentLoadStrategy.load(listOf(commentId)) } returns mapOf(commentId to mockk())
        val savedNotification = stubSave()

        createNotificationCreator().create(
            NotificationCreateCommand(
                type = NotificationType.POST_COMMENT,
                actorUserId = actor.id!!,
                recipientUserIds = listOf(secondRecipient.id!!, firstRecipient.id!!, secondRecipient.id!!),
                argumentSpecs =
                    listOf(
                        NotificationArgumentSpec(NotificationTargetType.POST, postId),
                        NotificationArgumentSpec(NotificationTargetType.COMMENT, commentId),
                        NotificationArgumentSpec(NotificationTargetType.POST, postId),
                    ),
            ),
        )

        verify(exactly = 1) { postLoadStrategy.load(listOf(postId)) }
        verify(exactly = 1) { commentLoadStrategy.load(listOf(commentId)) }
        verify(exactly = 0) { organizationLoadStrategy.load(any()) }
        assertThat(savedNotification.captured.arguments.map { it.targetType to it.targetId })
            .containsExactly(
                NotificationTargetType.USER to actor.id!!,
                NotificationTargetType.POST to postId,
                NotificationTargetType.COMMENT to commentId,
            )
        assertThat(savedNotification.captured.recipients.map { it.recipientUser.id })
            .containsExactly(secondRecipient.id, firstRecipient.id)
    }

    @Test
    @DisplayName("관리자 삭제 알림은 이미 삭제됐을 수 있는 글·시리즈를 확인하지 않고 ID만 저장한다")
    fun create_contentDeletedByAdmin_doesNotVerifyDeletedContent() {
        stubUsers(actor, firstRecipient)
        every { organizationLoadStrategy.load(listOf(organizationId)) } returns mapOf(organizationId to mockk())
        val savedNotification = stubSave()
        val deletedSeriesId = UUID.randomUUID()

        createNotificationCreator().create(
            NotificationCreateCommand(
                type = NotificationType.CONTENT_DELETED_BY_ADMIN,
                actorUserId = actor.id!!,
                recipientUserIds = listOf(firstRecipient.id!!),
                argumentSpecs =
                    listOf(
                        NotificationArgumentSpec(NotificationTargetType.ORGANIZATION, organizationId),
                        NotificationArgumentSpec(NotificationTargetType.SERIES, deletedSeriesId),
                    ),
            ),
        )

        verify(exactly = 0) { postLoadStrategy.load(any()) }
        assertThat(savedNotification.captured.arguments.map { it.targetType to it.targetId })
            .containsExactly(
                NotificationTargetType.USER to actor.id!!,
                NotificationTargetType.ORGANIZATION to organizationId,
                NotificationTargetType.SERIES to deletedSeriesId,
            )
    }

    @Test
    @DisplayName("선언한 대상이 조회되지 않으면 그 대상 종류의 없음 오류로 실패하고 뒤의 대상은 확인하지 않는다")
    fun create_missingDeclaredTarget_failsWithTargetNotFoundStatus() {
        stubUsers(actor, firstRecipient)
        every { postLoadStrategy.load(listOf(postId)) } returns emptyMap()

        assertStatus(PostStatus.POST_NOT_FOUND) {
            createNotificationCreator().create(postCommentCommand(recipientUserIds = listOf(firstRecipient.id!!)))
        }
        verify(exactly = 0) { commentLoadStrategy.load(any()) }
        verify(exactly = 0) { notificationRepository.save(any()) }
    }

    @Test
    @DisplayName("행위자가 없으면 ID_NOT_FOUND, 수신자가 비면 NOTIFICATION_RECIPIENT_REQUIRED, 수신자가 없으면 USER_NOT_FOUND로 실패한다")
    fun create_invalidActorOrRecipients_failsWithExistingStatuses() {
        stubUsers(firstRecipient)
        assertStatus(UserStatus.ID_NOT_FOUND) {
            createNotificationCreator().create(postCommentCommand(recipientUserIds = listOf(firstRecipient.id!!)))
        }

        stubUsers(actor)
        assertStatus(NotificationStatus.NOTIFICATION_RECIPIENT_REQUIRED) {
            createNotificationCreator().create(postCommentCommand(recipientUserIds = emptyList()))
        }
        assertStatus(UserStatus.USER_NOT_FOUND) {
            createNotificationCreator().create(postCommentCommand(recipientUserIds = listOf(UUID.randomUUID())))
        }
    }

    @Test
    @DisplayName("생성 전략이 선언한 대상이 인자에 없으면 NOTIFICATION_ARGUMENT_REQUIRED로 실패한다")
    fun create_missingDeclaredArgument_failsWithArgumentRequired() {
        stubUsers(actor, firstRecipient)

        assertStatus(NotificationStatus.NOTIFICATION_ARGUMENT_REQUIRED) {
            createNotificationCreator().create(
                NotificationCreateCommand(
                    type = NotificationType.POST_LIKE,
                    actorUserId = actor.id!!,
                    recipientUserIds = listOf(firstRecipient.id!!),
                ),
            )
        }
    }

    @Test
    @DisplayName("생성 전략이 없는 알림 타입이 있으면 생성에 실패한다")
    fun construct_missingCreateStrategy_fails() {
        val createStrategiesWithoutFollow = createStrategies().filterNot { it.type == NotificationType.FOLLOW }

        assertThatThrownBy { createNotificationCreator(createStrategies = createStrategiesWithoutFollow) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("알림 생성 전략이 누락")
            .hasMessageContaining("FOLLOW")
    }

    @Test
    @DisplayName("생성 전략이 선언한 대상 키의 로드 전략이 없으면 생성에 실패한다")
    fun construct_missingLoadStrategy_fails() {
        assertThatThrownBy {
            createNotificationCreator(loadStrategies = listOf(userLoadStrategy, postLoadStrategy, organizationLoadStrategy))
        }.isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("누락")
            .hasMessageContaining("COMMENT")
    }

    @Test
    @DisplayName("같은 대상 키의 로드 전략이 둘 이상이면 생성에 실패한다")
    fun construct_duplicatedLoadStrategy_fails() {
        val anotherPostLoadStrategy = mockLoadStrategy(NotificationTargetKeys.POST, PostStatus.POST_NOT_FOUND)

        assertThatThrownBy {
            createNotificationCreator(
                loadStrategies =
                    listOf(
                        userLoadStrategy,
                        postLoadStrategy,
                        anotherPostLoadStrategy,
                        commentLoadStrategy,
                        organizationLoadStrategy,
                    ),
            )
        }.isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("중복")
            .hasMessageContaining("POST")
    }

    private fun createNotificationCreator(
        createStrategies: List<NotificationCreateStrategy> = createStrategies(),
        loadStrategies: List<NotificationTargetLoadStrategy<*>> =
            listOf(userLoadStrategy, postLoadStrategy, commentLoadStrategy, organizationLoadStrategy),
    ): NotificationCreator =
        NotificationCreator(
            notificationRepository = notificationRepository,
            notificationCreateStrategies = createStrategies,
            notificationTargetLoadStrategies = loadStrategies,
            eventPublisher = mockk(relaxed = true),
        )

    private fun createStrategies(): List<NotificationCreateStrategy> =
        listOf(
            PostCommentNotificationCreateStrategy(),
            CommentReplyNotificationCreateStrategy(),
            FollowerPostNotificationCreateStrategy(),
            FollowNotificationCreateStrategy(),
            PostLikeNotificationCreateStrategy(),
            CommentLikeNotificationCreateStrategy(),
            OrganizationInviteNotificationCreateStrategy(),
            ContentDeletedByAdminNotificationCreateStrategy(),
            OrganizationJoinRequestedNotificationCreateStrategy(),
            OrganizationJoinApprovedNotificationCreateStrategy(),
        )

    private fun postCommentCommand(recipientUserIds: List<UUID>): NotificationCreateCommand =
        NotificationCreateCommand(
            type = NotificationType.POST_COMMENT,
            actorUserId = actor.id!!,
            recipientUserIds = recipientUserIds,
            argumentSpecs =
                listOf(
                    NotificationArgumentSpec(NotificationTargetType.POST, postId),
                    NotificationArgumentSpec(NotificationTargetType.COMMENT, commentId),
                ),
        )

    // 요청한 id 가운데 주어진 사용자만 조회되도록 사용자 로드 전략을 흉내 낸다.
    private fun stubUsers(vararg existingUsers: User) {
        val existingUsersById = existingUsers.associateBy { it.id!! }
        every { userLoadStrategy.load(any()) } answers {
            firstArg<Collection<UUID>>().distinct().mapNotNull(existingUsersById::get).associateBy { it.id!! }
        }
    }

    private fun stubSave() =
        slot<Notification>().also { savedNotification ->
            every { notificationRepository.save(capture(savedNotification)) } answers {
                savedNotification.captured.apply { id = UUID.randomUUID() }
            }
        }

    private fun assertStatus(
        expectedStatus: StatusIfs,
        action: () -> Unit,
    ) {
        assertThatThrownBy(action)
            .isInstanceOfSatisfying(ApiException::class.java) { assertThat(it.status).isEqualTo(expectedStatus) }
    }

    private fun <T : Any> mockLoadStrategy(
        key: NotificationTargetKey<T>,
        targetNotFoundStatus: StatusIfs,
    ): NotificationTargetLoadStrategy<T> =
        mockk<NotificationTargetLoadStrategy<T>>().also {
            every { it.key } returns key
            every { it.targetNotFoundStatus } returns targetNotFoundStatus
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
}

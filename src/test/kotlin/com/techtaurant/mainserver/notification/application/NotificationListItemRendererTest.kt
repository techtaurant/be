package com.techtaurant.mainserver.notification.application

import com.fasterxml.jackson.module.kotlin.convertValue
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.comment.entity.Comment
import com.techtaurant.mainserver.config.MessageSourceConfig
import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse
import com.techtaurant.mainserver.notification.entity.Notification
import com.techtaurant.mainserver.notification.entity.NotificationArgument
import com.techtaurant.mainserver.notification.entity.NotificationRecipient
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationArgumentRepository
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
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
    private val userSummaryReadService = mockk<UserSummaryReadService>()
    private val userLoadStrategy = mockLoadStrategy(NotificationTargetKeys.USER)
    private val postLoadStrategy = mockLoadStrategy(NotificationTargetKeys.POST)
    private val commentLoadStrategy = mockLoadStrategy(NotificationTargetKeys.COMMENT)
    private val organizationLoadStrategy = mockLoadStrategy(NotificationTargetKeys.ORGANIZATION)

    private val recipientUser = createUser("recipient")

    @BeforeEach
    fun setUp() {
        LocaleContextHolder.setLocale(Locale.KOREAN)
        every { notificationImageUrlResolver.resolveActorProfileImageUrlByUserId(any()) } returns emptyMap()
        every { notificationImageUrlResolver.resolveActorProfileImageUrl(any(), any()) } returns "https://cdn.example.com/profile.png"
        every { notificationImageUrlResolver.resolvePostThumbnailUrlByPostId(any()) } returns emptyMap()
        every { notificationImageUrlResolver.defaultPostThumbnailUrl() } returns "https://cdn.example.com/default-post.png"
        every { userSummaryReadService.getUserSummaries(any()) } returns emptyMap()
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
    @DisplayName("종류가 다른 알림 20개를 그려도 사람, 글, 댓글, 조직을 한 번씩만 조회해 행동한 사람과 문구와 본문 일부를 채운다")
    fun render_twentyNotificationsOfEveryType_fillsActorAndTextsWithSingleLoads() {
        // Given
        val actors = List(20) { createUser("actor-$it") }
        val posts = List(20) { createPost("글-$it") }
        val comments = List(20) { createComment("댓글-$it", posts[it]) }
        val organizations = List(20) { createOrganization("조직-$it") }
        val types = List(20) { NotificationType.entries[it % NotificationType.entries.size] }
        val recipients =
            types.mapIndexed { index, type ->
                createRecipient(
                    type,
                    *listOfNotNull(
                        (NotificationTargetType.USER to recipientUser.id!!).takeIf { type == NotificationType.FOLLOW },
                        NotificationTargetType.USER to actors[index].id!!,
                        NotificationTargetType.POST to posts[index].id!!,
                        NotificationTargetType.COMMENT to comments[index].id!!,
                        NotificationTargetType.ORGANIZATION to organizations[index].id!!,
                        (NotificationTargetType.SERIES to UUID.randomUUID()).takeIf { isSeriesDeletion(index) },
                    ).toTypedArray(),
                )
            }
        stubArguments(recipients)
        every { userLoadStrategy.load(any()) } returns actors.associateBy { it.id!! }
        every { postLoadStrategy.load(any()) } returns posts.associateBy { it.id!! }
        every { commentLoadStrategy.load(any()) } returns comments.associateBy { it.id!! }
        every { organizationLoadStrategy.load(any()) } returns organizations.associateBy { it.id!! }
        every { userSummaryReadService.getUserSummaries(any()) } returns (actors + recipientUser).associate { it.id!! to summaryOf(it) }

        // When
        val listItems = createRenderer().render(recipients)

        // Then
        verify(exactly = 1) { userSummaryReadService.getUserSummaries(any()) }
        verify(exactly = 1) { userLoadStrategy.load(any()) }
        verify(exactly = 1) { postLoadStrategy.load(any()) }
        verify(exactly = 1) { commentLoadStrategy.load(any()) }
        verify(exactly = 1) { organizationLoadStrategy.load(any()) }
        assertThat(listItems.map { it.actor }).isEqualTo(actors.map(::summaryOf))
        assertThat(listItems.map { it.actionText to it.contentPreview })
            .isEqualTo(types.mapIndexed { index, type -> expectedTextsOf(type, index) })
    }

    @Test
    @DisplayName("조직이 서로 다른 글의 알림 10개와 조직 초대 알림을 함께 그려도 조직을 한 번에 모아 조회해 알림마다 자기 조직의 이름을 보여 준다")
    fun render_postsOfTenOrganizationsWithInvite_loadsOrganizationsOnce() {
        // Given
        val organizations = List(11) { createOrganization("조직-$it") }
        val posts = organizations.take(10).map { createPost("글", organizationId = it.id) }
        val recipients =
            posts.map { createRecipient(NotificationType.POST_LIKE, NotificationTargetType.POST to it.id!!) } +
                createRecipient(NotificationType.ORGANIZATION_INVITE, NotificationTargetType.ORGANIZATION to organizations.last().id!!)
        stubArguments(recipients)
        val requestedOrganizationIds = slot<Collection<UUID>>()
        every { postLoadStrategy.load(any()) } returns posts.associateBy { it.id!! }
        every { organizationLoadStrategy.load(capture(requestedOrganizationIds)) } returns organizations.associateBy { it.id!! }

        // When
        val listItems = createRenderer().render(recipients)

        // Then
        verify(exactly = 1) { organizationLoadStrategy.load(any()) }
        assertThat(requestedOrganizationIds.captured).containsExactlyInAnyOrderElementsOf(organizations.map { it.id })
        assertThat(listItems.map { responseBodyOf(it)["placeText"] }).isEqualTo(organizations.map { it.name })
    }

    @Test
    @DisplayName("조직 글의 조직을 찾지 못하면 글쓴이 블로그로 바꿔 보여 주지 않고 장소를 null로 준다")
    fun render_organizationOfPostMissing_returnsNullPlaceText() {
        // Given
        val post = createPost("글", organizationId = UUID.randomUUID())
        val recipients = listOf(createRecipient(NotificationType.POST_LIKE, NotificationTargetType.POST to post.id!!))
        stubArguments(recipients)
        every { postLoadStrategy.load(any()) } returns mapOf(post.id!! to post)
        every { organizationLoadStrategy.load(any()) } returns emptyMap()

        // When
        val listItems = createRenderer().render(recipients)

        // Then
        assertThat(responseBodyOf(listItems.single())).containsEntry("placeText", null)
    }

    @Test
    @DisplayName("행동한 사람의 계정이 없으면 그 알림의 actor만 null이고 나머지 알림은 행동한 사람과 함께 온다")
    fun render_actorAccountMissing_returnsNullActorOnlyForThatNotification() {
        // Given
        val actor = createUser("actor")
        val recipients =
            listOf(
                createRecipient(NotificationType.FOLLOW, NotificationTargetType.USER to UUID.randomUUID()),
                createRecipient(NotificationType.FOLLOW, NotificationTargetType.USER to actor.id!!),
            )
        stubArguments(recipients)
        every { userLoadStrategy.load(any()) } returns mapOf(actor.id!! to actor)
        every { userSummaryReadService.getUserSummaries(any()) } returns mapOf(actor.id!! to summaryOf(actor))

        // When
        val listItems = createRenderer().render(recipients)

        // Then
        assertThat(listItems.map { it.actor }).containsExactly(null, summaryOf(actor))
    }

    @Test
    @DisplayName("렌더 전략이 선언하지 않은 대상 키는 인자에 있어도 조회하지 않는다")
    fun render_undeclaredTargetKey_isNotLoaded() {
        val actor = createUser("actor")
        val recipients =
            listOf(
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
        assertThat(listItems.single().payloadHtml).contains("글을 삭제했습니다")
    }

    @Test
    @DisplayName("렌더 전략이 선언한 대상 키의 로드 전략이 없으면 생성에 실패한다")
    fun create_missingLoadStrategy_fails() {
        assertThatThrownBy { createRenderer(listOf(userLoadStrategy, postLoadStrategy, commentLoadStrategy)) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("누락")
            .hasMessageContaining("ORGANIZATION")
    }

    @Test
    @DisplayName("같은 대상 키의 로드 전략이 둘 이상이면 생성에 실패한다")
    fun create_duplicatedLoadStrategy_fails() {
        val anotherUserLoadStrategy = mockLoadStrategy(NotificationTargetKeys.USER)

        assertThatThrownBy {
            createRenderer(
                listOf(userLoadStrategy, anotherUserLoadStrategy, postLoadStrategy, commentLoadStrategy, organizationLoadStrategy),
            )
        }.isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("중복")
            .hasMessageContaining("USER")
    }

    private fun createRenderer(
        loadStrategies: List<NotificationTargetLoadStrategy<*>> =
            listOf(userLoadStrategy, postLoadStrategy, commentLoadStrategy, organizationLoadStrategy),
    ): NotificationListItemRenderer {
        val notificationPayloadService = NotificationPayloadService(MessageSourceConfig().messageSource())
        return NotificationListItemRenderer(
            notificationArgumentRepository = notificationArgumentRepository,
            notificationImageUrlResolver = notificationImageUrlResolver,
            notificationPayloadService = notificationPayloadService,
            notificationPlaceTextResolver = NotificationPlaceTextResolver(notificationPayloadService),
            userSummaryReadService = userSummaryReadService,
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
    }

    private fun expectedTextsOf(
        type: NotificationType,
        index: Int,
    ): Pair<String, String?> =
        when (type) {
            NotificationType.POST_COMMENT -> "내 글에 댓글을 남겼어요" to "댓글-$index"
            NotificationType.COMMENT_REPLY -> "내 댓글에 답글을 달았어요" to "댓글-$index"
            NotificationType.POST_LIKE -> "내 글을 추천했어요" to "글-$index"
            NotificationType.COMMENT_LIKE -> "내 댓글을 추천했어요" to "댓글-$index"
            NotificationType.FOLLOW -> "나를 팔로우하기 시작했어요" to null
            NotificationType.FOLLOWER_POST -> "새 글을 올렸어요" to "글-$index"
            NotificationType.ORGANIZATION_INVITE -> "조직-$index 조직에 초대했어요" to "수락하면 멤버로 글을 쓸 수 있어요."
            NotificationType.ORGANIZATION_JOIN_REQUESTED -> "조직-${index}에 가입을 요청했어요" to null
            NotificationType.ORGANIZATION_JOIN_APPROVED -> "조직-$index 가입 요청을 승인했어요" to null
            NotificationType.CONTENT_DELETED_BY_ADMIN -> "조직-$index 관리자로 내 ${if (isSeriesDeletion(index)) "시리즈를" else "글을"} 삭제했어요" to null
        }

    // 알림 20개 가운데 뒤쪽 10개의 관리자 삭제 알림만 시리즈 삭제로 만들어 두 문구를 모두 확인한다.
    private fun isSeriesDeletion(index: Int): Boolean = index >= NotificationType.entries.size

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

    private fun responseBodyOf(listItem: NotificationListItemResponse): Map<String, Any?> =
        jacksonObjectMapper().findAndRegisterModules().convertValue(listItem)

    private fun summaryOf(user: User): UserSummaryResponse =
        UserSummaryResponse(id = user.id!!, name = user.name, handle = "${user.name}-handle", profileImageUrl = null, isAgent = false)

    private fun createPost(
        title: String,
        organizationId: UUID? = null,
    ): Post =
        Post(title = title, content = "<p>본문</p>", author = createUser("author"), organizationId = organizationId)
            .apply { id = UUID.randomUUID() }

    private fun createComment(
        content: String,
        post: Post,
    ): Comment = Comment(content = content, post = post, author = createUser("commenter")).apply { id = UUID.randomUUID() }

    private fun createOrganization(name: String): Organization =
        Organization(name = name, description = null, logoAttachmentId = null).apply { id = UUID.randomUUID() }
}

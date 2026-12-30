package com.techtaurant.mainserver.notification.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.base.awaitRequestWaitingForThisTransaction
import com.techtaurant.mainserver.base.awaitRequestsWaitingForLock
import com.techtaurant.mainserver.comment.application.CommentWriteService
import com.techtaurant.mainserver.comment.dto.CreateCommentRequest
import com.techtaurant.mainserver.notification.application.NotificationReadService
import com.techtaurant.mainserver.notification.application.NotificationUnreadCountChangedEvent
import com.techtaurant.mainserver.notification.application.NotificationWriteService
import com.techtaurant.mainserver.notification.entity.Notification
import com.techtaurant.mainserver.notification.entity.NotificationArgument
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRepository
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.event.ApplicationEvents
import org.springframework.test.context.event.RecordApplicationEvents
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RecordApplicationEvents
@DisplayName("글과 댓글을 지울 때 받은 알림 정리 통합 테스트")
class NotificationDeleteIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var commentWriteService: CommentWriteService

    @Autowired
    private lateinit var notificationWriteService: NotificationWriteService

    @Autowired
    private lateinit var notificationReadService: NotificationReadService

    @Autowired
    private lateinit var notificationRepository: NotificationRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    private lateinit var author: User
    private lateinit var follower: User

    @BeforeEach
    fun saveUsers() {
        author = userRepository.saveTestUser()
        follower = userRepository.saveTestUser()
    }

    @Test
    @DisplayName("작성자가 글을 지우면 작성자의 댓글·추천 알림과 팔로워의 새 글 알림이 목록과 안 읽은 수에서 빠진다")
    fun deletePost_byAuthor_removesNotificationsAndDecreasesUnreadCounts() {
        // Given
        val postId = savePost().id!!
        createComment(postId)
        notificationWriteService.createPostLikeNotification(follower.id!!, author.id!!, postId)
        notificationWriteService.createFollowerPostNotification(author.id!!, listOf(follower.id!!), postId)
        assertThat(
            getNotifications(author).map { it.type },
        ).containsExactlyInAnyOrder(NotificationType.POST_COMMENT, NotificationType.POST_LIKE)
        assertThat(getNotifications(follower).single().type).isEqualTo(NotificationType.FOLLOWER_POST)
        assertThat(unreadCount(author)).isEqualTo(2L)
        assertThat(unreadCount(follower)).isOne()

        // When
        jwtTokenProvider.requestAs(author).delete("/api/posts/$postId").then().statusCode(204)

        // Then
        assertThat(getNotifications(author)).isEmpty()
        assertThat(getNotifications(follower)).isEmpty()
        assertThat(unreadCount(author)).isZero()
        assertThat(unreadCount(follower)).isZero()
        assertThat(notificationRepository.findAll()).isEmpty()
    }

    @Test
    @DisplayName("조직 관리자가 멤버의 글을 지우면 작성자에게 관리자 삭제 알림 하나만 남는다")
    fun deletePost_byOrganizationAdmin_keepsOnlyAdminDeletionNotification(
        @Autowired organizationMemberRepository: OrganizationMemberRepository,
    ) {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, admin, OrganizationRole.ADMIN)
        organizationMemberRepository.saveTestMember(organization, author, OrganizationRole.MEMBER)
        val postId = savePost(organizationId = organization.id).id!!
        createComment(postId)
        assertThat(getNotifications(author).single().type).isEqualTo(NotificationType.POST_COMMENT)

        // When
        jwtTokenProvider.requestAs(admin).delete("/api/posts/$postId").then().statusCode(204)

        // Then
        assertThat(getNotifications(author).map { it.type }).containsExactly(NotificationType.CONTENT_DELETED_BY_ADMIN)
    }

    @Test
    @DisplayName("서비스 관리자가 회사를 지우면 팔로워에게 다른 작성자의 새 글 알림만 남는다")
    fun deleteCompany_withMultiplePosts_removesOnlyCompanyPostNotifications() {
        // Given
        val admin = userRepository.save(userRepository.saveTestUser().apply { role = UserRole.ADMIN })
        val company = userRepository.save(userRepository.saveTestUser().apply { role = UserRole.COMPANY })
        val recipients = listOf(follower.id!!)
        repeat(2) {
            notificationWriteService.createFollowerPostNotification(company.id!!, recipients, savePost(company).id!!)
        }
        val other = notificationWriteService.createFollowerPostNotification(author.id!!, recipients, savePost().id!!)
        assertThat(getNotifications(follower)).hasSize(3)

        // When
        jwtTokenProvider.requestAs(admin).delete("/admin/companies/${company.id}").then().statusCode(204)

        // Then
        assertThat(getNotifications(follower).map { it.id }).containsExactly(other)
        assertThat(notificationRepository.findAll().map { it.id }).containsExactly(other)
    }

    @Test
    @DisplayName("댓글을 지우면 해당 댓글과 추천 알림이 사라지고 답글과 같은 글의 다른 댓글 알림은 남는다")
    fun deleteComment_withReplyAndLike_keepsReplyAndOtherCommentNotifications() {
        // Given
        val postId = savePost().id!!
        val commentId = createComment(postId)
        notificationWriteService.createCommentLikeNotification(author.id!!, follower.id!!, postId, commentId)
        val replyId = commentWriteService.createComment(author.id!!, CreateCommentRequest("답글", postId, commentId)).id
        val otherId = createComment(postId)
        assertThat(getNotifications(author)).hasSize(2)
        assertThat(
            getNotifications(follower).map {
                it.type
            },
        ).containsExactlyInAnyOrder(NotificationType.COMMENT_REPLY, NotificationType.COMMENT_LIKE)

        // When
        jwtTokenProvider.requestAs(follower).delete("/api/comments/$commentId").then().statusCode(204)

        // Then
        assertThat(commentNotifications(author)).containsExactly(NotificationType.POST_COMMENT to otherId)
        assertThat(commentNotifications(follower)).containsExactly(NotificationType.COMMENT_REPLY to replyId)
    }

    @Test
    @DisplayName("여러 글의 알림을 한꺼번에 지우면 안 읽은 수가 줄어든 사람들만 한 번에 알린다")
    fun deleteNotificationsByTargets_withReadAndUnreadRecipients_publishesOnlyAffectedUsers(
        @Autowired events: ApplicationEvents,
        @Autowired sqlStatementCounter: SqlStatementCounter,
    ) {
        // Given
        val readerId = userRepository.saveTestUser().id!!
        val first = savePost().id!!
        val second = savePost().id!!
        notificationWriteService.createFollowerPostNotification(author.id!!, listOf(follower.id!!, readerId), first)
        notificationWriteService.createFollowerPostNotification(author.id!!, listOf(follower.id!!), second)
        notificationWriteService.createPostLikeNotification(follower.id!!, author.id!!, second)
        notificationReadService.markAllNotificationsRead(readerId)
        assertThat(notificationReadService.getMyUnreadNotificationCount(readerId).unreadCount).isZero()
        val other = notificationWriteService.createFollowerPostNotification(author.id!!, listOf(readerId), savePost().id!!)
        events.clear()

        // When
        val statements =
            sqlStatementCounter.collectStatements {
                notificationWriteService.deleteNotificationsByTargets(NotificationTargetType.POST, listOf(first, second))
            }

        // Then
        assertThat(events.stream(NotificationUnreadCountChangedEvent::class.java).toList())
            .containsExactly(NotificationUnreadCountChangedEvent(setOf(author.id!!, follower.id!!)))
        assertThat(notificationRepository.findAll().map { it.id }).containsExactly(other)
        assertThat(statements).hasSize(2)
    }

    @Test
    @DisplayName("정리 SQL은 없는 글과 삭제 표시된 댓글의 알림만 지우고 관리자 삭제, 살아 있는 글·댓글, 다른 대상의 알림은 남긴다")
    fun migrate_withDeletedContents_deletesOnlyOrphanNotifications() {
        // Given
        val deletedPost = savePost()
        val postId = savePost().id!!
        createComment(postId)
        val liveComment = getNotifications(author).single().id
        val deletedCommentId = createComment(postId)
        val livePost = notificationWriteService.createPostLikeNotification(follower.id!!, author.id!!, postId)
        notificationWriteService.createPostLikeNotification(follower.id!!, author.id!!, deletedPost.id!!)
        postRepository.delete(deletedPost)
        jdbcTemplate.update("UPDATE comments SET deleted_at_utc = now() WHERE id = ?", deletedCommentId)
        val organizationId = organizationRepository.saveTestOrganization().id!!
        val adminDeletion =
            notificationWriteService.createPostDeletedByAdminNotification(
                follower.id!!,
                author.id!!,
                organizationId,
                deletedPost.id!!,
            )
        val invite = notificationWriteService.createOrganizationInviteNotification(follower.id!!, listOf(author.id!!), organizationId)
        val follow = notificationWriteService.createFollowNotification(follower.id!!, author.id!!)
        assertThat(notificationRepository.findAll()).hasSize(7)

        // When
        val pattern = "classpath*:db/migration/V*__delete_notifications_of_deleted_contents.sql"
        val migrations = PathMatchingResourcePatternResolver().getResources(pattern)
        assertThat(migrations).describedAs(pattern).hasSize(1)
        jdbcTemplate.execute(migrations.single().getContentAsString(Charsets.UTF_8))

        // Then
        assertThat(notificationRepository.findAll().map { it.id })
            .containsExactlyInAnyOrder(adminDeletion, livePost, liveComment, invite, follow)
    }

    @Test
    @DisplayName("여러 알림을 선택해 읽는 동안 같은 글의 알림을 지워도 두 작업이 모두 성공한다")
    fun deleteNotificationsByTargets_whileMarkingSelectedRead_completesBoth() {
        assertConcurrentDeletionAndRead { ids -> notificationReadService.markNotificationsRead(author.id!!, ids) }
    }

    @Test
    @DisplayName("모든 알림을 읽는 동안 같은 글의 알림을 지워도 두 작업이 모두 성공한다")
    fun deleteNotificationsByTargets_whileMarkingAllRead_completesBoth() {
        assertConcurrentDeletionAndRead { notificationReadService.markAllNotificationsRead(author.id!!) }
    }

    private fun assertConcurrentDeletionAndRead(markRead: (List<UUID>) -> Unit) {
        // Given
        val postId = savePost().id!!
        val ids = listOf(UUID(0, 1), UUID(0, 2))
        val actors = listOf(follower.id!!, userRepository.saveTestUser().id!!)
        // 외래 키 연쇄 삭제 순서는 보장되지 않으므로 같은 알림 두 개에 대해 수신자 저장 순서와 읽기 순서를 모두 뒤집어 본다.
        for (readOrder in listOf(ids, ids.reversed())) {
            ids.zip(actors).forEach { (id, actorId) ->
                val notification = Notification(NotificationType.POST_LIKE).apply { this.id = id }
                notification.addArgument(NotificationArgument(notification, NotificationTargetType.USER, actorId))
                notification.addArgument(NotificationArgument(notification, NotificationTargetType.POST, postId))
                notificationRepository.save(notification)
            }
            readOrder.forEachIndexed { index, id ->
                jdbcTemplate.update(
                    "INSERT INTO notification_recipients (id, notification_id, user_id) VALUES (?, ?, ?)",
                    UUID(1, index.toLong()),
                    id,
                    author.id!!,
                )
            }
            val remaining = notificationWriteService.createFollowNotification(follower.id!!, author.id!!)
            assertThat(unreadCount(author)).isEqualTo(3L)

            // When
            deleteWhileReading(postId, readOrder.first()) { markRead(readOrder + remaining) }

            // Then
            assertThat(getNotifications(author).filter { it.isRead }.map { it.id }).contains(remaining)
            assertThat(notificationRepository.findAll().map { it.id }).doesNotContainAnyElementsOf(ids)
        }
    }

    private fun deleteWhileReading(
        postId: UUID,
        firstReadId: UUID,
        markRead: () -> Unit,
    ) {
        val executor = Executors.newFixedThreadPool(2)
        try {
            val requests =
                transactionTemplate.execute {
                    // 인자 행을 잠그면 읽음을 막지 않고 해당 알림의 수신자 행이 연쇄 삭제되기 전에 멈출 수 있다.
                    jdbcTemplate.queryForList("SELECT id FROM notification_arguments WHERE notification_id = ? FOR UPDATE", firstReadId)
                    val deletion =
                        CompletableFuture.runAsync({
                            notificationWriteService.deleteNotificationsByTargets(NotificationTargetType.POST, listOf(postId))
                        }, executor)
                    jdbcTemplate.awaitRequestWaitingForThisTransaction(deletion)
                    val reading = CompletableFuture.runAsync(markRead, executor)
                    jdbcTemplate.awaitRequestsWaitingForLock(listOf(deletion, reading))
                    CompletableFuture.allOf(deletion, reading)
                }
            requireNotNull(requests).get(30, TimeUnit.SECONDS)
        } finally {
            executor.shutdown()
            check(executor.awaitTermination(30, TimeUnit.SECONDS))
        }
    }

    private fun savePost(
        author: User = this.author,
        organizationId: UUID? = null,
    ): Post = postRepository.save(Post(title = "글", content = "본문", author = author, organizationId = organizationId))

    private fun createComment(postId: UUID): UUID = commentWriteService.createComment(follower.id!!, CreateCommentRequest("댓글", postId)).id

    private fun getNotifications(user: User) = notificationReadService.getMyNotifications(user.id!!, null, null, 20).content

    private fun unreadCount(user: User): Long = notificationReadService.getMyUnreadNotificationCount(user.id!!).unreadCount

    private fun commentNotifications(user: User) =
        getNotifications(user).map { notification ->
            notification.type to notification.arguments.single { it.targetType == NotificationTargetType.COMMENT }.targetId
        }
}

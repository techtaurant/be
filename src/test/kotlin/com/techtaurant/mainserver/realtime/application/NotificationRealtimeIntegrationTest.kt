package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.common.enums.LikeStatus
import com.techtaurant.mainserver.config.REALTIME_AFTER_COMMIT_TASK_EXECUTOR
import com.techtaurant.mainserver.notification.application.NotificationReadService
import com.techtaurant.mainserver.notification.application.NotificationWriteService
import com.techtaurant.mainserver.organization.accessTokenOf
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.application.PostLikeLogService
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.realtime.RealtimeIntegrationTest
import com.techtaurant.mainserver.realtime.TestEventStream
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.TimeUnit

@DisplayName("안 읽은 알림 수 실시간 통합 테스트")
class NotificationRealtimeIntegrationTest : RealtimeIntegrationTest() {
    @Autowired
    private lateinit var testUserRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var postLikeLogService: PostLikeLogService

    @Autowired
    private lateinit var notificationWriteService: NotificationWriteService

    @Autowired
    private lateinit var notificationReadService: NotificationReadService

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    @Qualifier(REALTIME_AFTER_COMMIT_TASK_EXECUTOR)
    private lateinit var afterCommitTaskExecutor: ThreadPoolTaskExecutor

    private lateinit var actor: User

    @BeforeEach
    fun prepareActor() {
        actor = testUserRepository.saveTestUser()
    }

    @Test
    @DisplayName("다른 사람이 내 글에 댓글을 쓰면 내 연결만 조회한 값과 같은 안 읽은 수를 받는다")
    fun createComment_onMyPost_sendsUnreadCountOnlyToMe() {
        // Given
        val post = saveMyPost()
        val myStream = openConnected()
        val actorStream = client.open(jwtTokenProvider.accessTokenOf(actor))
        assertThat(actorStream.nextEvent().name).isEqualTo("connected")

        // When
        jwtTokenProvider.requestAs(actor).contentType(ContentType.JSON)
            .body(mapOf("postId" to post.id, "content" to "댓글"))
            .post("/api/comments").then().statusCode(201)

        // Then
        assertNextUnreadCount(myStream, 1)
        val fetchedCount =
            jwtTokenProvider.requestAs(user).get("/api/notifications/unread-count")
                .then().statusCode(200).extract().jsonPath().getInt("data.unreadCount")
        assertThat(fetchedCount).isEqualTo(1)
        sendHeartbeatsAfterPendingTasks()
        assertThat(actorStream.nextEvent().name).isEqualTo("heartbeat")
    }

    @Test
    @DisplayName("같은 사용자가 연 연결 둘이 모두 안 읽은 수를 받는다")
    fun createNotification_twoConnections_sendsUnreadCountToBoth() {
        // Given
        val streams = listOf(openConnected(), openConnected())

        // When
        createFollowNotification()

        // Then
        streams.forEach { assertNextUnreadCount(it, 1) }
    }

    @Test
    @DisplayName("안 읽은 알림을 모두 읽으면 0을 받는다")
    fun markNotificationsRead_allUnread_sendsZero() {
        // Given
        val notificationIds = List(2) { createFollowNotification() }
        val stream = openConnected()

        // When
        notificationReadService.markNotificationsRead(user.id!!, notificationIds)

        // Then
        assertNextUnreadCount(stream, 0)
    }

    @Test
    @DisplayName("안 읽은 알림이 없을 때 모두 읽음을 요청하면 읽은 시각은 응답으로 받지만 이벤트는 오지 않는다")
    fun markAllNotificationsRead_withoutUnread_returnsReadAtWithoutEvent() {
        // Given
        val stream = openConnected()

        // When
        val response = jwtTokenProvider.requestAs(user).patch("/api/notifications/read-all")

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.jsonPath().getString("data.readAt")).isNotNull()
        sendHeartbeatsAfterPendingTasks()
        assertThat(stream.nextEvent().name).isEqualTo("heartbeat")
    }

    @Test
    @DisplayName("추천을 취소해 알림이 지워지면 줄어든 수를 받는다")
    fun recordLike_canceled_sendsDecreasedUnreadCount() {
        // Given
        val post = saveMyPost()
        createFollowNotification()
        postLikeLogService.recordLike(post.id!!, actor.id!!, LikeStatus.LIKE)
        val stream = openConnected()

        // When
        postLikeLogService.recordLike(post.id!!, actor.id!!, LikeStatus.NONE)

        // Then
        assertNextUnreadCount(stream, 1)
    }

    @Test
    @DisplayName("알림을 저장한 트랜잭션이 되돌려지면 아무것도 오지 않고, 그 뒤 커밋한 알림의 수가 처음 온다")
    fun createNotification_rolledBack_sendsNothing() {
        // Given
        val stream = openConnected()

        // When
        transactionTemplate.executeWithoutResult { transaction ->
            createFollowNotification()
            transaction.setRollbackOnly()
        }
        sendHeartbeatsAfterPendingTasks()
        createFollowNotification()

        // Then
        assertThat(stream.nextEvent().name).isEqualTo("heartbeat")
        assertNextUnreadCount(stream, 1)
    }

    private fun assertNextUnreadCount(
        stream: TestEventStream,
        expectedCount: Int,
    ) {
        // 20초마다 도는 심장 박동이 사이에 끼어들 수 있다.
        val event = generateSequence { stream.nextEvent() }.first { it.name != "heartbeat" }
        assertThat(event.name).isEqualTo("notification-unread-count-changed")
        assertThat(event.data).isEqualTo("""{"unreadCount":$expectedCount}""")
    }

    // 작업 스레드가 하나라 빈 작업이 끝나면 앞서 넘긴 작업도 모두 끝나 있다.
    private fun sendHeartbeatsAfterPendingTasks() {
        afterCommitTaskExecutor.submit {}.get(5, TimeUnit.SECONDS)
        connectionRegistry.sendHeartbeats()
    }

    private fun createFollowNotification(): UUID =
        notificationWriteService.createFollowNotification(actorUserId = actor.id!!, recipientUserId = user.id!!)

    private fun saveMyPost(): Post = postRepository.save(Post(title = "글", content = "내용", author = user))
}

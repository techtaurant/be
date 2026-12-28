package com.techtaurant.mainserver.realtime.application

import com.techtaurant.mainserver.notification.application.NotificationWriteService
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.realtime.RealtimeIntegrationTest
import com.techtaurant.mainserver.realtime.TestEventStream
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("모두 읽음과 차단이 반영된 안 읽은 알림 수 실시간 통합 테스트")
class NotificationUnreadCountRealtimeIntegrationTest : RealtimeIntegrationTest() {
    @Autowired
    private lateinit var testUserRepository: UserRepository

    @Autowired
    private lateinit var notificationWriteService: NotificationWriteService

    private lateinit var actor: User

    @BeforeEach
    fun prepareActor() {
        actor = testUserRepository.saveTestUser()
    }

    @Test
    @DisplayName("안 읽은 알림이 있을 때 모두 읽음을 요청하면 열린 연결이 0을 받는다")
    fun markAllNotificationsRead_withUnread_sendsZero() {
        // Given
        repeat(2) { createFollowNotification(actor) }
        val stream = openConnected()

        // When
        jwtTokenProvider.requestAs(user).patch("/api/notifications/read-all").then().statusCode(200)

        // Then
        assertNextUnreadCount(stream, 0)
    }

    @Test
    @DisplayName("내가 차단한 사람이 만든 알림은 실시간으로 받는 안 읽은 수에서 빠지고, 조회한 값과 같다")
    fun createNotification_withBannedActorNotification_sendsUnreadCountWithoutBannedActor() {
        // Given
        val bannedActor = testUserRepository.saveTestUser()
        createFollowNotification(bannedActor)
        jwtTokenProvider.requestAs(user).post("/api/users/${bannedActor.id}/ban").then().statusCode(201)
        val stream = openConnected()

        // When
        createFollowNotification(actor)

        // Then
        assertNextUnreadCount(stream, 1)
        val fetchedCount =
            jwtTokenProvider.requestAs(user).get("/api/notifications/unread-count")
                .then().statusCode(200).extract().jsonPath().getInt("data.unreadCount")
        assertThat(fetchedCount).isEqualTo(1)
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

    private fun createFollowNotification(actor: User) {
        notificationWriteService.createFollowNotification(actorUserId = actor.id!!, recipientUserId = user.id!!)
    }
}

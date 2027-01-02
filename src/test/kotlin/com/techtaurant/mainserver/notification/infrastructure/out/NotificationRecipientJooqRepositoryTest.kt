package com.techtaurant.mainserver.notification.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.notification.entity.Notification
import com.techtaurant.mainserver.notification.entity.NotificationRecipient
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.util.UUID

@DisplayName("알림 수신자 저장 통합 테스트")
class NotificationRecipientJooqRepositoryTest : IntegrationTest() {
    @Autowired
    private lateinit var notificationRepository: NotificationRepository

    @Autowired
    private lateinit var notificationRecipientRepository: NotificationRecipientRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Test
    @DisplayName("읽음 상태 저장 후 반환 엔티티와 DB의 updatedAt이 일치한다")
    fun saveSynchronizesUpdatedAtWithDatabase() {
        // Given
        val user =
            userRepository.save(
                User(
                    name = "알림 사용자",
                    email = "notification-${UUID.randomUUID()}@example.com",
                    provider = OAuthProvider.SYSTEM,
                    identifier = "notification-${UUID.randomUUID()}",
                    role = UserRole.USER,
                    profileImageUrl = "",
                ),
            )
        val recipient = NotificationRecipient(Notification(NotificationType.POST_COMMENT), user)
        notificationRepository.save(recipient.notification.apply { addRecipient(recipient) })
        val readAt = Instant.parse("2026-08-01T00:00:00Z")
        recipient.readAt = readAt
        recipient.updatedAt = Instant.EPOCH

        // When
        val savedRecipient = notificationRecipientRepository.save(recipient)

        // Then
        val reloadedRecipient = notificationRecipientRepository.findById(savedRecipient.id!!).orElseThrow()
        assertThat(reloadedRecipient.readAt).isEqualTo(readAt)
        assertThat(savedRecipient.updatedAt).isEqualTo(reloadedRecipient.updatedAt)
    }

    @Test
    @DisplayName("여러 사람의 안 읽은 알림 수를 한 번에 세도 사람마다 자기 수를 받고, 알림이 없는 사람은 0이다")
    fun countUnreadByUserIds_severalUsers_returnsOwnCountForEachUser() {
        // Given
        val (firstUser, secondUser, userWithoutNotification, notRequestedUser) = List(4) { userRepository.saveTestUser() }
        listOf(firstUser, firstUser, firstUser, secondUser, notRequestedUser).forEach { saveNotification(it, readAt = null) }
        saveNotification(secondUser, readAt = Instant.parse("2026-08-01T00:00:00Z"))
        val userIds = listOf(firstUser, secondUser, userWithoutNotification).map { it.id!! }

        // When
        val unreadCounts = notificationRecipientRepository.countUnreadByUserIds(userIds)

        // Then
        assertThat(unreadCounts).isEqualTo(userIds.zip(listOf(3L, 1L, 0L)).toMap())
    }

    private fun saveNotification(
        recipientUser: User,
        readAt: Instant?,
    ) {
        val notification = Notification(NotificationType.FOLLOW)
        notificationRepository.save(notification.apply { addRecipient(NotificationRecipient(this, recipientUser, readAt)) })
    }
}

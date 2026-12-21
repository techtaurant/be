package com.techtaurant.mainserver.notification.infrastructure.out;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.notification.entity.Notification;
import com.techtaurant.mainserver.notification.entity.NotificationRecipient;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("알림 수신자 저장 통합 테스트")
class NotificationRecipientRepositoryCustomImplTest extends IntegrationTest {
    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private NotificationRecipientRepository notificationRecipientRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    @DisplayName("읽음 상태 저장 후 반환 엔티티와 DB의 updatedAt이 일치한다")
    void saveSynchronizesUpdatedAtWithDatabase() {
        // Given
        User user = userRepository.save(User.builder()
                .name("알림 사용자")
                .email("notification-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.SYSTEM)
                .identifier("notification-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("")
                .build());
        NotificationRecipient recipient = NotificationRecipient.builder()
                .notification(Notification.builder()
                        .type(NotificationType.POST_COMMENT)
                        .build())
                .recipientUser(user)
                .build();
        Notification recipientNotification = recipient.getNotification();
        recipientNotification.addRecipient(recipient);
        notificationRepository.save(recipientNotification);
        Instant readAt = Instant.parse("2026-08-01T00:00:00Z");
        recipient.setReadAt(readAt);
        recipient.setUpdatedAt(Instant.EPOCH);

        // When
        NotificationRecipient savedRecipient = notificationRecipientRepository.save(recipient);

        // Then
        NotificationRecipient reloadedRecipient = notificationRecipientRepository
                .findById(Objects.requireNonNull(savedRecipient.getId()))
                .orElseThrow();
        assertThat(reloadedRecipient.getReadAt()).isEqualTo(readAt);
        assertThat(savedRecipient.getUpdatedAt()).isEqualTo(reloadedRecipient.getUpdatedAt());
    }
}
